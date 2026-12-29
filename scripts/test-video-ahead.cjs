// Runs video_ahead.js against a simulated player and server: what is read ahead, and when it is not.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { asset } = require('./injected-asset.cjs');
const script = asset('video_ahead.js');
const settle = () => new Promise((ok) => setTimeout(ok, 160));
const MB = 1e6;
const playlist = (count, tail = '#EXT-X-ENDLIST\n') => '#EXTM3U\n' + Array.from({ length: count }, (_, i) => `#EXTINF:4,\nseg${i}.ts?t=1\n`).join('') + tail;

function browser({ size = 3 * MB, status = 200, headers = { 'cache-control': 'max-age=600' }, hang = false, length = true, memory = 2 } = {}) {
    const document = Object.assign(new EventTarget(), { baseURI: 'https://site.example/embed', hidden: false });
    const ahead = [];
    class XMLHttpRequest extends EventTarget {
        responseType = ''; withCredentials = false; status = 0; responseText = '';
        open(method, url) { this.responseURL = new URL(url, 'https://site.example/embed').href; }
        setRequestHeader() {}
        getResponseHeader(name) { return this.headers[name] || null; } // No content-length: some servers do not say it.
        begin() { this.dispatchEvent(new Event('loadstart')); return this; }
        finish(text = '', answer = headers) { this.status = 200; this.responseText = text; this.headers = answer; this.dispatchEvent(new Event('loadend')); }
    }
    const fetch = async (url, options) => {
        ahead.push({ url: url.replace(/^.*\/|\?.*$/g, ''), options, read: 0 });
        if (hang) await new Promise((_, bad) => options.signal.addEventListener('abort', () => bad(new Error('aborted'))));
        const entry = ahead.at(-1);
        const read = async () => entry.read >= size ? { done: true } : (entry.read += MB / 2, { done: false, value: { length: MB / 2 } });
        return { status, headers: new Headers(length ? { 'content-length': size } : {}), body: { getReader: () => ({ read }) } };
    };
    const context = vm.createContext({ XMLHttpRequest, EventTarget, AbortController, ReadableStream, fetch, performance, URL, setTimeout, document, navigator: { deviceMemory: memory } });
    context.window = context;
    const native = String(XMLHttpRequest.prototype.open);
    vm.runInContext(script, context);
    vm.runInContext(script, context); // A second injection changes nothing.
    assert.equal(vm.runInContext('Function.prototype.toString.call(XMLHttpRequest.prototype.open)', context), native, 'Wrapped functions print as the original');
    const get = (url, setup = () => {}) => { const xhr = new context.XMLHttpRequest(); xhr.open('GET', url); setup(xhr); return xhr.begin(); };
    return { ahead, document, context, names: () => ahead.map((a) => a.url), get, list: (text) => get('https://cdn.example/v/720.m3u8').finish(text), segment: (i, setup) => get(`https://cdn.example/v/seg${i}.ts?t=1`, setup) };
}

(async () => {
    let b = browser();
    b.list(playlist(20));
    await settle();
    assert.deepEqual(b.names(), [], 'nothing is read before the video is played');
    b.segment(0, (xhr) => { xhr.withCredentials = true; xhr.setRequestHeader('X-Key', 'k'); }).finish();
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts', 'seg2.ts', 'seg3.ts', 'seg4.ts'], 'the next 12 MB, in order');
    assert.equal(b.ahead[0].options.headers['X-Key'], 'k', 'the same headers as the player');
    assert.equal(b.ahead[0].options.credentials, 'include');
    b.segment(1).finish();
    await settle();
    assert.deepEqual(b.names().slice(4), ['seg5.ts'], 'it only adds what is missing');

    b = browser({ memory: 1 });
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts', 'seg2.ts'], 'half with 1 GB of memory');

    // Segments spread over two servers.
    const spread = playlist(20).replace(/seg(\d*[13579])\.ts/g, 'https://other.example/seg$1.ts');
    for (const [what, setup, expected] of [
        ['a key', (xhr) => xhr.setRequestHeader('Authorization', 'k'), []],
        ['cookies', (xhr) => { xhr.withCredentials = true; }, []],
        ['nothing of its own', () => {}, ['seg1.ts', 'seg2.ts', 'seg3.ts', 'seg4.ts']]
    ]) {
        b = browser();
        b.list(spread);
        b.segment(0, setup).finish();
        await settle();
        assert.deepEqual(b.names(), expected, `${what} sent to one server and the next segment is on another`);
    }

    for (const length of [true, false]) {
        b = browser({ size: 5 * MB, length });
        b.list(playlist(20));
        b.segment(0).finish();
        await settle();
        b.segment(1).finish();
        await settle();
        const total = b.ahead.reduce((sum, one) => sum + one.read, 0);
        assert.ok(total <= 17.5 * MB, `two windows of at most 12 MB, one segment apart: ${total}`);
        assert.deepEqual(b.names(), ['seg1.ts', 'seg2.ts', 'seg3.ts'], 'what does not fit is not started');
        b = browser({ size: 30 * MB, length });
        b.list(playlist(20));
        b.segment(0).finish();
        await settle();
        assert.ok(b.ahead[0].read <= 12.5 * MB && b.ahead[0].options.signal.aborted, 'a segment larger than the limit is cut');
    }

    b = browser({ hang: true });
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    b.document.hidden = true;
    b.document.dispatchEvent(new Event('visibilitychange'));
    assert.equal(b.ahead[0].options.signal.aborted, true, 'a page sent to the background stops reading');
    b.segment(1).finish();
    await settle();
    assert.equal(b.ahead.length, 1, 'and does not start again there');
    b.document.hidden = false;
    b.document.dispatchEvent(new Event('visibilitychange'));
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts', 'seg2.ts'], 'it goes on where the player is when it comes back');
    b.document.dispatchEvent(new Event('emptied'));
    assert.equal(b.ahead[1].options.signal.aborted, true, 'a closed player stops it too');
    await settle();
    assert.equal(b.ahead.length, 2);

    b = browser();
    const long = (name) => playlist(3000).replaceAll('seg', name);
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    for (const name of ['b', 'c', 'd', 'e']) b.get(`https://cdn.example/v/${name}.m3u8`).finish(long(name));
    b.segment(1).finish();
    await settle();
    assert.ok(b.names().includes('seg5.ts'), 'the list being played is kept whatever else is opened');
    b.document.dispatchEvent(new Event('emptied'));
    const count = b.ahead.length;
    b.get('https://cdn.example/v/b0.ts?t=1').finish();
    await settle();
    assert.equal(b.ahead.length, count, 'the oldest list is dropped');
    b.get('https://cdn.example/v/e0.ts?t=1').finish();
    await settle();
    assert.ok(b.ahead.length > count, 'and the newest is not');

    b = browser({ hang: true });
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    b.segment(1);
    assert.equal(b.ahead[0].options.signal.aborted, false, 'the segment on its way is shared with the player');
    b.segment(9);
    assert.equal(b.ahead[0].options.signal.aborted, true, 'any other request of the player goes first');
    await settle();
    assert.equal(b.ahead.length, 1, 'nothing is read while the player is loading');

    for (const [reason, options, text] of [
        ['live video', {}, playlist(20, '')],
        ['parts of one file', {}, playlist(20).replace('#EXTINF:4,', '#EXTINF:4,\n#EXT-X-BYTERANGE:10@0')],
        ['answers that cannot be stored', { headers: { 'cache-control': 'no-store' } }, playlist(20)],
        ['answers that expire at once', { headers: { 'cache-control': 'max-age=0' } }, playlist(20)],
        ['answers without any date', { headers: {} }, playlist(20)]
    ]) {
        b = browser(options);
        b.list(text);
        b.segment(0).finish();
        await settle();
        assert.deepEqual(b.names(), [], reason);
    }
    b = browser({ status: 403 });
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    b.segment(1).finish();
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts'], 'a refusal ends it');
    console.log('Video ahead passed: order and 12 MB limit, player first, same headers, live, byte ranges, uncacheable answers, refusals, other servers, background, closed player, old lists');
    process.exit(0);
})().catch((error) => { console.error(error); process.exit(1); });
