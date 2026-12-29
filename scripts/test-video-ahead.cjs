// Runs video_ahead.js against a simulated player and server: what is read ahead, and when it is not.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { asset } = require('./injected-asset.cjs');
const script = asset('video_ahead.js');
const settle = () => new Promise((ok) => setTimeout(ok, 160));
const MB = 1e6;
const playlist = (count, tail = '#EXT-X-ENDLIST\n') => '#EXTM3U\n' + Array.from({ length: count }, (_, i) => `#EXTINF:4,\nseg${i}.ts?t=1\n`).join('') + tail;

function browser({ size = 3 * MB, status = 200, headers = { 'cache-control': 'max-age=600' }, hang = false } = {}) {
    const ahead = [];
    class XMLHttpRequest extends EventTarget {
        responseType = ''; withCredentials = false; status = 0; responseText = '';
        open(method, url) { this.responseURL = new URL(url, 'https://site.example/embed').href; }
        setRequestHeader() {}
        getResponseHeader(name) { return this.headers[name] || null; }
        begin() { this.dispatchEvent(new Event('loadstart')); return this; }
        finish(text = '', answer = headers) { this.status = 200; this.responseText = text; this.headers = answer; this.dispatchEvent(new Event('loadend')); }
    }
    const fetch = async (url, options) => {
        ahead.push({ url: url.replace(/^.*\/|\?.*$/g, ''), options });
        if (hang) await new Promise((_, bad) => options.signal.addEventListener('abort', () => bad(new Error('aborted'))));
        let sent = false;
        return { status, body: { getReader: () => ({ read: async () => sent ? { done: true } : (sent = true, { done: false, value: { length: size } }) }) } };
    };
    const context = vm.createContext({ XMLHttpRequest, EventTarget, AbortController, ReadableStream, fetch, performance, URL, setTimeout, document: { baseURI: 'https://site.example/embed' } });
    context.window = context;
    const native = String(XMLHttpRequest.prototype.open);
    vm.runInContext(script, context);
    vm.runInContext(script, context); // A second injection changes nothing.
    assert.equal(vm.runInContext('Function.prototype.toString.call(XMLHttpRequest.prototype.open)', context), native, 'Wrapped functions print as the original');
    const get = (url, setup = () => {}) => { const xhr = new context.XMLHttpRequest(); xhr.open('GET', url); setup(xhr); return xhr.begin(); };
    return { ahead, names: () => ahead.map((a) => a.url), get, list: (text) => get('https://cdn.example/v/720.m3u8').finish(text), segment: (i, setup) => get(`https://cdn.example/v/seg${i}.ts?t=1`, setup) };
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
    console.log('Video ahead passed: order and 12 MB limit, player first, same headers, live, byte ranges, uncacheable answers, refusals');
    process.exit(0);
})().catch((error) => { console.error(error); process.exit(1); });
