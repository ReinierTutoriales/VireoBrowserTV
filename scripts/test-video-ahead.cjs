// Runs video_ahead.js against a simulated player and server: what is read ahead, and when it is not.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { asset, shared } = require('./injected-asset.cjs');
const text = asset('video_ahead.js');
const settle = () => new Promise((ok) => setTimeout(ok, 160));
const MB = 1e6;
const playlist = (count, tail = '#EXT-X-ENDLIST\n') => '#EXTM3U\n' + Array.from({ length: count }, (_, i) => `#EXTINF:4,\nseg${i}.ts?t=1\n`).join('') + tail;

function browser({ size = 3 * MB, status = 200, headers = { 'cache-control': 'max-age=600' }, hang = false, length = true, small = false, answer = headers } = {}) {
    const document = Object.assign(new EventTarget(), { baseURI: 'https://site.example/embed', hidden: false, videos: [], querySelectorAll() { return this.videos; } });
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
        return { status, headers: new Headers({ ...answer, ...(length && { 'content-length': size }) }), body: { getReader: () => ({ read }) } };
    };
    const context = vm.createContext({ XMLHttpRequest, EventTarget, AbortController, ReadableStream, fetch, performance, URL, setTimeout: (run, ms) => setTimeout(run, ms === 60000 ? 300 : ms), clearTimeout, document });
    context.window = context;
    const native = String(XMLHttpRequest.prototype.open);
    const script = text.replace('__VIREO_SMALL_DEVICE__', String(small));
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

    b = browser({ small: true });
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts', 'seg2.ts'], 'half on a small device');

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
    const long = (name) => playlist(4500).replaceAll('seg', name);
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
    b.get('https://cdn.example/w/list.m3u8').finish(playlist(20).replaceAll('seg', 'next'));
    b.get('https://cdn.example/w/next0.ts?t=1').finish();
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts', 'next1.ts'], 'for that video, not for the next one of the page');

    b = browser({ answer: { 'cache-control': 'no-store' } });
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    b.segment(1).finish();
    await settle();
    assert.deepEqual([b.names(), b.ahead[0].read, b.ahead[0].options.signal.aborted], [['seg1.ts'], 0, true], 'an answer that cannot be stored is not read');

    b = browser();
    b.list(playlist(20));
    const late = b.segment(0);
    b.document.dispatchEvent(new Event('emptied'));
    late.finish();
    await settle();
    assert.deepEqual(b.names(), [], 'a segment that arrives after its player was closed starts nothing');
    b.segment(1).finish();
    await settle();
    assert.ok(b.ahead.length, 'the next video does');

    // The same segments under other addresses of the list, as with a new token each time.
    b = browser();
    let made = 0;
    b.context.URL = class extends URL { constructor(...a) { super(...a); made++; } };
    for (let i = 0; i < 3; i++) b.get(`https://cdn.example/v/one.m3u8?token=${i}`).finish(playlist(4500).replace('seg0', `only${i}`));
    for (const [i, kept] of [[0, false], [2, true]]) {
        const before = b.ahead.length;
        b.get(`https://cdn.example/v/only${i}.ts?t=1`).finish();
        await settle();
        assert.equal(b.ahead.length > before, kept, 'lists that share their segments count whole');
    }
    made = 0;
    b.get('https://cdn.example/v/endless.m3u8').finish(playlist(15000));
    assert.ok(made <= 6010, `a list that is too long is left halfway: ${made}`);

    // The same list again: what cannot be stored stays so. Another address, even by its parameters, is another video.
    for (const [options, expected] of [[{ answer: { 'cache-control': 'no-store' } }, 1], [{ status: 403 }, 2]]) {
        b = browser(options);
        for (const token of [1, 2]) {
            b.get(`https://cdn.example/v/720.m3u8${options.status ? '?token=' + token : ''}`).finish(playlist(20));
            b.segment(0).finish();
            await settle();
        }
        assert.equal(b.ahead.length, expected, JSON.stringify(options));
    }

    b = browser({ answer: { 'cache-control': 'no-store' } });
    for (const id of [100, 200]) {
        b.get(`https://cdn.example/v/video.m3u8?id=${id}`).finish(playlist(20).replaceAll('seg', `v${id}-`));
        b.get(`https://cdn.example/v/v${id}-0.ts?t=1`).finish();
        await settle();
    }
    assert.deepEqual(b.names(), ['v100-1.ts', 'v200-1.ts']);

    // The same object for one request after another, some of them unfinished.
    b = browser();
    b.list(playlist(20));
    const again = b.segment(5);
    again.open('GET', 'https://cdn.example/v/seg0.ts?t=1');
    again.begin().finish();
    await settle();
    assert.equal(b.names()[0], 'seg1.ts', 'a request replaced by another does not count as loading for ever');
    again.open('POST', 'https://cdn.example/log');
    again.begin().finish();
    again.open('GET', 'https://cdn.example/v/seg4.ts?t=1');
    again.begin().finish();
    await settle();
    assert.ok(b.names().includes('seg8.ts'), 'nor does one after another method');
    const cancelled = b.segment(5);
    cancelled.status = 0; cancelled.dispatchEvent(new Event('loadend'));
    b.segment(6).finish();
    await settle();
    assert.ok(b.names().includes('seg10.ts'), 'nor a cancelled one');

    // Two players: the film goes on when a preview beside it ends or closes.
    for (const type of ['ended', 'emptied']) {
        b = browser({ hang: true });
        b.document.videos = [{ paused: false }];
        b.list(playlist(20));
        b.segment(0).finish();
        await settle();
        b.document.dispatchEvent(new Event(type));
        assert.equal(b.ahead[0].options.signal.aborted, false, `${type} of another video`);
        b.document.videos = [{ paused: true }];
        b.document.dispatchEvent(new Event(type));
        assert.equal(b.ahead[0].options.signal.aborted, true, `${type} of the only one`);
    }

    // The film is the video that lasts as its list: 20 segments of 4 s.
    const film = { paused: false, duration: 80.02 }, preview = { paused: false, duration: 15 };
    const event = (type, target) => Object.defineProperty(new Event(type), 'target', { value: target });
    for (const [type, target, aborted] of [['ended', film, true], ['emptied', film, true], ['ended', preview, false], ['emptied', preview, false]]) {
        b = browser({ hang: true });
        b.document.videos = [preview, film];
        b.list(playlist(20));
        b.segment(0).finish();
        await settle();
        b.document.dispatchEvent(event(type, target));
        assert.equal(b.ahead[0].options.signal.aborted, aborted, `${type} of the ${target === film ? 'film' : 'preview'} while both play`);
    }
    b = browser({ hang: true });
    b.document.videos = [preview, { ...film, paused: true }];
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    b.document.dispatchEvent(event('pause', b.document.videos[1]));
    await new Promise((ok) => setTimeout(ok, 350));
    assert.equal(b.ahead[0].options.signal.aborted, true, 'a preview does not hide the long pause of the film');

    // Rules can also look at how a request is made.
    for (const [credentials, expected] of [[true, []], [false, ['seg1.ts', 'seg2.ts', 'seg3.ts', 'seg4.ts']]]) {
        b = browser();
        shared(b.context).prevented = [(d) => d.mode === 'cors' && d.credentials === 'include' && d.redirect === 'error'];
        b.list(playlist(20));
        b.segment(0, (xhr) => { xhr.withCredentials = credentials; }).finish();
        await settle();
        assert.deepEqual(b.names(), expected, `credentials: ${credentials}`);
    }

    // The filters of the page answer for some addresses: neither is that read ahead, nor does it end the rest.
    b = browser();
    shared(b.context).prevented = [({ url }) => /seg3\.ts/.test(url)];
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    assert.deepEqual(b.names(), ['seg1.ts', 'seg2.ts', 'seg4.ts', 'seg5.ts'], 'an address that the filters answer is not asked for');
    b.segment(3).finish('', {});
    b.segment(4).finish();
    await settle();
    assert.ok(b.names().includes('seg8.ts'), 'and their answer to the player says nothing about the server');

    b = browser();
    b.list(playlist(15000));
    b.segment(0).finish();
    await settle();
    assert.deepEqual(b.names(), [], 'a list without a reasonable end is not kept');

    b = browser();
    b.list(playlist(20));
    b.segment(0).finish();
    await settle();
    assert.equal(b.ahead[0].options.redirect, 'follow');
    b.segment(1, (xhr) => xhr.setRequestHeader('X-Key', 'k')).finish();
    await settle();
    assert.equal(b.ahead.at(-1).options.redirect, 'error', 'a key does not follow a redirection');

    b = browser();
    const fire = (type) => b.document.dispatchEvent(new Event(type)), wait = () => new Promise((ok) => setTimeout(ok, 350));
    b.list(playlist(20));
    b.document.videos = [{ paused: true }];
    fire('pause');
    b.segment(0).finish();
    await settle();
    assert.equal(b.ahead.length, 4, 'a short pause goes on filling');
    await wait();
    b.segment(1).finish();
    await settle();
    assert.equal(b.ahead.length, 4, 'a long one does not');
    b.document.videos[0].paused = false;
    fire('playing');
    await settle();
    assert.equal(b.ahead.length, 5, 'until it is played again');
    b.document.videos.push({ paused: true });
    fire('pause');
    await wait();
    b.segment(2).finish();
    await settle();
    assert.equal(b.ahead.length, 6, 'another video on pause does not count');
    fire('ended');
    fire('playing');
    await settle();
    assert.equal(b.ahead.length, 6, 'nothing is read after the end');
    console.log('Video ahead passed: order and 12 MB limit, player first, same headers, live, byte ranges, uncacheable answers, refusals, other servers, background, closed player, old lists, redirections, pauses, late answers, reused requests, other players, filters');
    process.exit(0);
})().catch((error) => { console.error(error); process.exit(1); });
