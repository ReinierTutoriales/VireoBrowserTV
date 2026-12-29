const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const { asset, shared } = require('./injected-asset.cjs');
const source = asset('adblock/page_filters.js');
new Function(asset('window_open_decoy.js'));

/** Output format of adblock-rust's injected_script for our template resources. */
function call(name, ...args) {
    const padded = args.concat(Array.from({ length: 9 - args.length }, (_, i) => `{{${args.length + i + 1}}}`));
    return 'try {\n/*@VIREO@*/' + JSON.stringify([name, padded]) + '/*@END@*/\n} catch ( e ) { }\n';
}

function page(filters, host = 'stream.example', setup = '') {
    const timers = [];
    const context = vm.createContext({ assert, console, hostURL: URL, hostTextEncoder: TextEncoder, atob: (s) => Buffer.from(s, 'base64').toString('binary') });
    context.setTimeout = (fn) => { timers.push(fn); return timers.length; };
    context.setInterval = (fn, delay) => { context.lastInterval = { fn, delay }; return 1; };
    context.pendingTimers = () => timers.length;
    context.flush = () => { while (timers.length) timers.shift()(); };
    vm.runInContext(`
        window = globalThis;
        var observers = [];
        class MutationObserver { constructor(fn) { this.fn = fn; observers.push(this); } observe() {} disconnect() {} }
        class CSSStyleSheet { replaceSync(css) { this.css = css; } }
        class Element { getAttribute(name) { return name === 'id' ? this.id : this.classList.join(' '); } }
        var listeners = [];
        function EventTarget() {}
        EventTarget.prototype.addEventListener = function (type, fn) { listeners.push(type); };
        var cookieJar = [];
        document = { readyState: 'loading', adoptedStyleSheets: [], currentScript: null,
            addEventListener(type, fn) { if (type === 'DOMContentLoaded') window.__ready = fn; },
            querySelectorAll() { return []; },
            get cookie() { return cookieJar.join('; '); }, set cookie(v) { cookieJar.push(v.split(';')[0]); } };
        location = { href: 'https://${host}/watch', hostname: '${host}', pathname: '/watch' };
        localStorage = { items: {}, setItem(k, v) { this.items[k] = v; }, removeItem(k) { delete this.items[k]; } };
        window.addEventListener = function () {};
        window.open = function (url) { return null; };
        window.fetch = function () { return Promise.resolve('network'); };
        class Response { constructor(body, init) { this.body = body; this.status = init.status; } json() { return Promise.resolve(JSON.parse(this.body || 'null')); } }
        window.eval = function (code) { return 'evaluated'; };
        VireoBrowserTVApp = { pageFilters(url) { assert.equal(url, location.href); return ${JSON.stringify(JSON.stringify(filters))}; } };
        ${setup}
    `, context);
    vm.runInContext(source, context);
    return context;
}

(async () => {
    // A cold engine must not permanently mark a frame as filtered before rules arrive.
    let delayed = page({}, 'stream.example', `
        var filterReads = 0;
        VireoBrowserTVApp.pageFilters = function () {
            filterReads++;
            return JSON.stringify(filterReads === 1 ? { pending: true } : { hide: ['.late-ad'], script: '' });
        };
    `);
    assert.equal(shared(delayed).pageFilters, 'waiting');
    vm.runInContext(source, delayed); // Reinjection while waiting must not create another timer.
    delayed.flush();
    vm.runInContext(`
        assert.equal(filterReads, 2);
        assert.equal('VireoBrowserTVApp' in window, false);
        assert.match(document.adoptedStyleSheets[0].css, /late-ad/);
    `, delayed);
    let waiting = page({}, 'stream.example', `
        var filterReads = 0;
        VireoBrowserTVApp.pageFilters = function () { filterReads++; return '{"pending":true}'; };
    `);
    waiting.flush();
    vm.runInContext(`assert.equal(filterReads, 13);`, waiting);
    assert.notEqual(shared(waiting).pageFilters, 'ready');
    let empty = page({}, 'stream.example', `var filterReads = 0; VireoBrowserTVApp.pageFilters = function () { filterReads++; return '{}'; };`);
    empty.flush();
    vm.runInContext(`assert.equal(filterReads, 1);`, empty);

    // Element hiding through a constructed stylesheet (not blocked by page CSP).
    let c = page({ hide: ['.ad-box', '#banner'], script: '' });
    vm.runInContext(`
        assert.equal(document.adoptedStyleSheets.length, 1);
        assert.match(document.adoptedStyleSheets[0].css, /\\.ad-box\\{display:none!important\\}\\n#banner\\{display:none!important\\}/);
    `, c);

    // Procedural/action filters: pure CSS ones become stylesheet rules; uBO-only pseudo-classes
    // never reach the stylesheet; DOM ones run on DOMContentLoaded.
    c = page({ hide: ['.ad', 'div:has-text(Sponsored)'], script: '', procedural: [
        JSON.stringify({ selector: [{ type: 'css-selector', arg: '.player' }], action: { type: 'style', arg: 'visibility: visible !important' } }),
        JSON.stringify({ selector: [{ type: 'css-selector', arg: '.overlay' }] }),
        JSON.stringify({ selector: [{ type: 'css-selector', arg: '.box' }, { type: 'has-text', arg: 'adblock' }], action: { type: 'remove' } })
    ] }, 'stream.example', `
        var removed = [];
        var box = { textContent: 'Please disable adblock', parentNode: { removeChild(n) { removed.push(n); } } };
        var keep = { textContent: 'Video', parentNode: { removeChild(n) { removed.push(n); } } };
        document.documentElement = {};
        document.querySelectorAll = function (q) { return q === '.box' ? [box, keep] : []; };
    `);
    vm.runInContext(`
        var css = document.adoptedStyleSheets[0].css;
        assert.match(css, /\.ad\{display:none!important\}/);
        assert.doesNotMatch(css, /has-text/);
        assert.match(css, /\.player\{visibility: visible !important\}/);
        assert.match(css, /\.overlay\{display:none!important\}/);
        window.__ready();
        assert.deepEqual(removed, [box]);
    `, c);

    // Media playback is reported once per frame, so popups cannot replace a playing player.
    c = page({ script: '' }, 'stream.example', `
        var played = 0, playingListener = null;
        VireoBrowserTVApp.mediaStarted = function () { played++; };
        document.addEventListener = function (type, fn) { if (type === 'DOMContentLoaded') window.__ready = fn; if (type === 'playing') playingListener = fn; };
        document.removeEventListener = function (type, fn) { if (type === 'playing' && fn === playingListener) playingListener = null; };
    `);
    vm.runInContext(`
        assert.equal(typeof playingListener, 'function');
        playingListener({ target: { paused: false, muted: true, volume: 1, duration: 600 } });
        playingListener({ target: { paused: false, muted: false, volume: 1, duration: 15 } });
        assert.equal(played, 0, 'muted autoplay and short clips are not the user watching');
        playingListener({ target: { paused: false, muted: false, volume: 1, duration: Infinity } });
        assert.equal(played, 1);
        assert.equal(playingListener, null);
    `, c);

    // Trusted values, storage, argument replacement, frame callbacks, window close.
    c = page({ script: call('trusted-set-constant', 'cfg.ads', 'json:{"on":false}') + call('set-session-storage-item', 'seen', 'true') +
        call('set-session-storage-item', 'evil', '<x>') + call('trusted-set-local-storage-item', 'ts', '$now$') +
        call('trusted-replace-argument', 'decide', '0', 'false', 'condition', 'adblock') +
        call('no-requestAnimationFrame-if', 'detect') + call('window-close-if', '/watch') + call('alert-buster') },
        'stream.example', `
        sessionStorage = { items: {}, setItem(k, v) { this.items[k] = v; }, removeItem(k) { delete this.items[k]; } };
        window.decide = function (v) { return v; };
        var frames = [];
        window.requestAnimationFrame = function (fn) { frames.push(fn); return 1; };
        var closed = 0; window.close = function () { closed++; };
        window.alert = function () { throw new Error('alert'); };
    `);
    vm.runInContext(`
        window.cfg = {};
        assert.equal(JSON.stringify(cfg.ads), '{"on":false}');
        assert.equal(sessionStorage.items.seen, 'true');
        assert.equal(sessionStorage.items.evil, undefined);
        assert.match(localStorage.items.ts, /^\\d{13}$/);
        assert.equal(decide('adblock on'), false);
        assert.equal(decide('normal'), 'normal');
        requestAnimationFrame(function detectAdblock() { throw new Error('ran'); });
        frames[0]();
        assert.equal(closed, 1);
        alert('x');
    `, c);

    // set-constant on existing and later-created chains; type mismatch leaves the property alone.
    c = page({ script: call('set-constant', 'adblock.detected', 'false') + call('set-constant', 'canRunAds', 'true') +
        call('set-constant', 'emptyConfig', '{}') + call('set-constant', 'emptyList', '[]') + call('set-constant', 'title', '0') },
        'stream.example', 'window.title = "keep";');
    vm.runInContext(`
        assert.equal(canRunAds, true);
        canRunAds = false; assert.equal(canRunAds, true);
        window.adblock = { detected: true };
        assert.equal(adblock.detected, false);
        assert.deepEqual(emptyConfig, {});
        assert.deepEqual(emptyList, []);
        assert.equal(title, 'keep');
    `, c);

    // abort-on-property-read / abort-current-script / abort-on-property-write.
    c = page({ script: call('abort-on-property-read', 'popunder.init') + call('abort-current-script', 'detector', 'adblock') + call('abort-on-property-write', 'ads') });
    vm.runInContext(`
        window.popunder = {};
        assert.throws(() => popunder.init, ReferenceError);
        window.detector = 1;
        document.currentScript = { tagName: 'SCRIPT', textContent: 'if (adblock) detector()', src: '' };
        assert.throws(() => detector, ReferenceError);
        document.currentScript = { tagName: 'SCRIPT', textContent: 'harmless()', src: '' };
        assert.equal(detector, 1);
        assert.throws(() => { window.ads = 1; }, ReferenceError);
    `, c);

    // Timers, listeners, window.open, eval.
    c = page({ script: call('no-setTimeout-if', 'adblock') + call('nano-setInterval-booster', 'countdown', '*', '0.02') +
        call('addEventListener-defuser', 'click', 'popMagic') + call('no-window-open-if') + call('noeval-if', 'antiAdblock') });
    vm.runInContext(`
        var fired = 0;
        setTimeout(function () { /* adblock check */ fired++; }, 10);
        setTimeout(function () { fired += 10; }, 10);
        flush();
        assert.equal(fired, 10);
        setInterval(function countdown() {}, 1000);
        assert.equal(lastInterval.delay, 20);
        var target = new EventTarget();
        target.addEventListener('click', function () { popMagic.go(); });
        target.addEventListener('click', function () { play(); });
        assert.deepEqual(listeners, ['click']);
        assert.equal(Object.prototype.hasOwnProperty.call(target, 'addEventListener'), false);
        var w = window.open('https://ads.example/pop');
        assert.notEqual(w, null); w.close(); assert.equal(w.closed, true);
        assert.equal(eval('antiAdblock()'), undefined);
        assert.equal(eval('player()'), 'evaluated');
    `, c);

    // no-window-open-if matches joined arguments (such as target '_blank') and auto-closes after delay.
    c = page({ script: call('no-window-open-if', '_blank', '1') });
    vm.runInContext(`
        var w = window.open('https://dynamic.example/path', '_blank', 'width=400');
        assert.notEqual(w, null);
        assert.equal(w.closed, false);
        w.document.body.appendChild(w.document.createElement('div'));
        w.location = 'https://popunder.example/';
        assert.equal(w.location.href, 'https://popunder.example/');
        flush();
        assert.equal(w.closed, true);
        assert.equal(window.open('https://allowed.example/path', '_self'), null);
    `, c);

    // Trusted Types (YouTube): a script's text is only accepted from a policy.
    c = page({ script: call('replace-node-text', 'script', 'showAds', 'skipAds') }, 'www.youtube.com', `
        class TrustedScript { constructor(text) { this.text = text; } }
        window.trustedTypes = { getPropertyType() { return 'TrustedScript'; },
            createPolicy(name, rules) { return { createScript(text) { return new TrustedScript(rules.createScript(text)); } }; } };
    `);
    vm.runInContext(`
        var written = 'showAds()';
        var strict = { nodeName: 'SCRIPT', get textContent() { return written; }, set textContent(v) {
            if (!(v instanceof TrustedScript)) throw new TypeError('requires TrustedScript'); written = v.text; } };
        observers[0].fn([{ addedNodes: [strict] }]);
        assert.equal(written, 'skipAds()');
    `, c);

    // Network stubs and JSON pruning.
    c = page({ script: call('no-fetch-if', 'url:/ads/ method:POST mode:no-cors', 'length:10') +
        call('no-fetch-if', 'url:/vast/', 'war:noop-vast3.xml') +
        call('no-fetch-if', 'url:/ima3\\.js/', 'war:google-ima.js') +
        call('trusted-prevent-fetch', 'url:/custom-stub/', '["4117"]') +
        call('json-prune', 'playerAds adPlacements', '') });
    const blocked = await vm.runInContext(`fetch('https://x.example/ads/track', { method: 'POST', mode: 'no-cors' })`, c);
    assert.equal(blocked.body.length, 10);
    const vastStub = await vm.runInContext(`fetch('https://x.example/vast/ad.xml')`, c);
    assert.match(vastStub.body, /<VAST version="3\.0"><\/VAST>/);
    const customStub = await vm.runInContext(`fetch('https://x.example/custom-stub/check')`, c);
    assert.equal(customStub.body, '["4117"]');
    assert.equal(await vm.runInContext(`fetch('https://x.example/ima3.js')`, c), 'network');
    assert.equal(await vm.runInContext(`fetch('https://x.example/video.m3u8')`, c), 'network');
    vm.runInContext(`
        var parsed = JSON.parse('{"playerAds":[1],"adPlacements":[2],"video":{"id":"x"}}');
        assert.equal(parsed.playerAds, undefined);
        assert.equal(parsed.video.id, 'x');
    `, c);

    // A stubbed answer has what the real one would have, and no property of its own that gives it away.
    c = page({ script: call('no-fetch-if', '/stub') + call('no-fetch-if', '/typed', '', '{"type":"cors","ok":false}') +
        call('no-fetch-if') + call('no-xhr-if', '/stub', 'emptyObj') + call('no-xhr-if', '/long', 'length:300-300') }, 'stream.example', `
        window.URL = hostURL; window.TextEncoder = hostTextEncoder;
        location.origin = 'https://stream.example';
        Response = class Response {
            constructor(body, init) { this._ = { body: body, init: init || {} }; }
            get url() { return ''; } get type() { return 'default'; } get redirected() { return false; }
            get status() { return this._.init.status; } get ok() { return true; } get statusText() { return 'OK'; }
            clone() { return new Response(this._.body, this._.init); }
        };
        window.Event = class Event { constructor(type) { this.type = type; } };
        window.ProgressEvent = class ProgressEvent extends Event { constructor(type, init) { super(type); this.loaded = init.loaded; } };
        class XMLHttpRequest {
            constructor() { this._ = { state: 0 }; this.log = []; this.responseType = ''; }
            open(method, url) { this._ = { state: 1, url: url }; }
            send() { this._.state = 4; this._.sent = true; }
            abort() { this._.state = 0; }
            dispatchEvent(event) { this.log.push(event.type + this.readyState); }
            getResponseHeader() { return null; }
            getAllResponseHeaders() { return ''; }
            get readyState() { return this._.state; }
            get status() { return this._.sent ? 204 : 0; }
            get statusText() { return ''; }
            get responseURL() { return this._.url; }
            get response() { return 'network'; }
            get responseText() { if (this.responseType) throw new Error('InvalidStateError'); return 'network'; }
        }
        window.XMLHttpRequest = XMLHttpRequest;
    `);
    const answer = async (code) => vm.runInContext(`fetch(${code}).then((r) => JSON.stringify([r.url, r.type, r.status, r.ok, r.statusText, r.clone().url, (r._.init.headers || {})['content-type'] || '', Object.keys(r).join()]))`, c);
    assert.equal(await answer(`'/stub.js?a=1#top'`), JSON.stringify(['https://stream.example/stub.js?a=1', 'basic', 200, true, 'OK', 'https://stream.example/stub.js?a=1', 'text/javascript;charset=UTF-8', '_']));
    assert.equal(await answer(`'https://ads.example/stub'`), JSON.stringify(['https://ads.example/stub', 'cors', 200, true, 'OK', 'https://ads.example/stub', 'text/plain;charset=UTF-8', '_']));
    assert.equal(await answer(`'https://ads.example/stub', { mode: 'no-cors' }`), JSON.stringify(['', 'opaque', 0, false, '', '', '', '_']));
    assert.equal(JSON.parse(await answer(`'/typed'`))[3], false);
    assert.equal(await vm.runInContext(`fetch('/page')`, c), 'network'); // A rule without arguments only logs.
    vm.runInContext(`
        var own = Object.getOwnPropertyNames(new XMLHttpRequest()).join(), xhr = new XMLHttpRequest();
        xhr.open('GET', '/stub.json'); xhr.responseType = 'json'; xhr.send();
        assert.equal(xhr.readyState, 1);
        assert.equal(xhr.status, 0);
        flush();
        assert.equal(xhr.log.join(), 'loadstart1,readystatechange2,readystatechange3,readystatechange4,load4,loadend4');
        assert.equal(JSON.stringify(xhr.response), '{}');
        assert.equal(xhr.response, xhr.response);
        assert.throws(() => xhr.responseText);
        assert.equal(xhr.responseURL, 'https://stream.example/stub.json');
        assert.equal(xhr.getResponseHeader('Content-Type'), 'application/json');
        assert.equal(Object.getOwnPropertyNames(xhr).join(), own);
        // The page uses the same object for a real request: nothing of the stub may remain.
        xhr.responseType = ''; xhr.open('GET', '/real'); xhr.send();
        assert.equal(xhr.responseText, 'network');
        assert.equal(xhr.status, 204);
        var bytes = new XMLHttpRequest(); bytes.open('GET', '/stub'); bytes.responseType = 'arraybuffer'; bytes.send(); flush();
        assert.equal(bytes.response.byteLength, 2);
        var aborted = new XMLHttpRequest(); aborted.open('GET', '/stub'); aborted.send(); aborted.abort(); flush();
        assert.equal(aborted.log.join(), 'loadstart1');
        var long = new XMLHttpRequest(); long.open('GET', '/long'); long.send(); flush();
        assert.equal(long.responseText.length, 300);
        assert.ok(new Set(long.responseText).size > 10, 'a repeated letter identifies the filler');
    `, c);

    // video_ahead.js asks here before reading a segment that the page did not ask for.
    const answered = (url) => shared(c).prevented.some((matches) => matches({ url, method: 'GET' }));
    assert.deepEqual(['/stub', '/typed', '/long', '/film1.ts'].map((path) => answered('https://stream.example' + path)), [true, true, true, false]);

    // Accessors read as the browser's own, and stay enumerable: a copied object keeps the constant.
    c = page({ script: call('set-constant', 'canRunAds', 'true') + call('set-constant', 'player.ads', 'false') +
        call('abort-on-property-read', 'evil') + call('abort-on-property-write', 'locked') + call('abort-current-script', 'wall', 'zzz') +
        call('abort-on-stack-trace', 'traced', 'zzz') + call('trusted-set-constant', 'level', '7') },
        'stream.example', `window.player = { ads: true, id: 1 };`);
    vm.runInContext(`
        for (const name of ['canRunAds', 'evil', 'locked', 'wall', 'traced', 'level']) {
            const pair = Object.getOwnPropertyDescriptor(window, name);
            for (const side of ['get', 'set']) {
                assert.equal(String(pair[side]), 'function ' + side + ' ' + name + '() { [native code] }');
                assert.equal(pair[side].name, side + ' ' + name);
                assert.equal('prototype' in pair[side], false);
            }
        }
        assert.equal(JSON.stringify({ ...player }), '{"ads":false,"id":1}');
        assert.throws(() => evil, ReferenceError);
        assert.throws(() => { locked = 1; }, ReferenceError);
    `, c);
    c = page({ script: call('abort-on-stack-trace', 'traced', '/page_filters|get traced/') });
    vm.runInContext(`assert.equal(traced, undefined);`, c); // This script's own calls are not the page's.

    // Beacons: only the page side knows them. A blocked one looks queued and is never sent.
    c = page({ hide: [], script: '' }, 'stream.example', `
        window.URL = hostURL; document.baseURI = location.href;
        var sent = [], asked = [];
        Navigator = class Navigator { sendBeacon(url) { sent.push(url); return true; } };
        navigator = new Navigator();
        var beaconText = String(Navigator.prototype.sendBeacon);
        VireoBrowserTVApp.blocksBeacon = function (page, url) { asked.push(page + ' ' + url); return url.indexOf('tracker') !== -1; };
    `);
    vm.runInContext(`
        assert.equal(navigator.sendBeacon('https://tracker.example/t', 'x'), true);
        assert.equal(navigator.sendBeacon('/own', 'x'), true);
        assert.equal(navigator.sendBeacon('data:,x'), true);
        assert.equal(sent.join(), '/own,data:,x');
        assert.equal(asked.join(), 'https://stream.example/watch https://tracker.example/t,https://stream.example/watch https://stream.example/own');
        assert.equal(String(navigator.sendBeacon), beaconText);
    `, c);

    // Computed styles of a spoofed element keep the browser's methods.
    c = page({ script: call('spoof-css', '.ad', 'display', 'block') }, 'stream.example', `
        class Style { getPropertyValue(name) { if (!(this instanceof Style)) throw new TypeError('Illegal invocation'); return 'none'; } }
        var plain = new Style();
        window.getComputedStyle = function () { return plain; };
    `);
    vm.runInContext(`
        var style = getComputedStyle({ matches: () => true });
        assert.equal(style.getPropertyValue('display'), 'block');
        assert.equal(style.getPropertyValue('height'), 'none');
        assert.equal(style.display, 'block');
        assert.equal(style.getPropertyValue, style.getPropertyValue);
        assert.equal(String(style.getPropertyValue), String(plain.getPropertyValue));
    `, c);

    // uBO "[-]" drops whole array items and "{-}" whole properties; other items stay.
    c = page({ script: call('json-prune', 'entries.[-].command.ad.isAd') + call('json-prune', 'units.{-}.promo.id') +
        call('json-prune', 'title', 'guard.[-].flag') });
    vm.runInContext(`
        var feed = JSON.parse('{"entries":[{"command":{"ad":{"isAd":true}}},{"command":{"id":1}},null,{"command":{"ad":{"isAd":true}}},{"command":{"id":2}}]}');
        assert.equal(JSON.stringify(feed), '{"entries":[{"command":{"id":1}},null,{"command":{"id":2}}]}');
        var units = JSON.parse('{"units":{"a":{"promo":{"id":7}},"b":{"story":1}}}');
        assert.equal(JSON.stringify(units), '{"units":{"b":{"story":1}}}');
        assert.equal(JSON.stringify(JSON.parse('{"units":[{"promo":{"id":7}}]}')), '{"units":[{"promo":{"id":7}}]}');
        // A required path only tests; it never removes what it matched.
        assert.equal(JSON.stringify(JSON.parse('{"title":"x","guard":[{"flag":1}]}')), '{"guard":[{"flag":1}]}');
        assert.equal(JSON.stringify(JSON.parse('{"title":"x","guard":[{}]}')), '{"title":"x","guard":[{}]}');
    `, c);

    // json-prune wraps JSON.parse; the response text must still lose the ads (other readers get it raw).
    // The rules may also arrive on a retry, after another script wrapped JSON.parse.
    for (const cold of [false, true]) {
        c = page({ script: call('json-prune', 'adSlots') +
            call('json-prune-fetch-response', 'adSlots', '', 'propsToMatch', '/player') }, 'stream.example', `
            Response = class { constructor(body) { this.body = body; this.headers = { get() { return null; } }; }
                clone() { return this; } text() { return Promise.resolve(this.body); } json() { return this.text().then(JSON.parse); } };
            window.fetch = function () { return Promise.resolve(new Response('{"adSlots":[1],"video":1}')); };
            if (${cold}) {
                var rules = VireoBrowserTVApp.pageFilters, reads = 0;
                VireoBrowserTVApp.pageFilters = function (url) { return reads++ ? rules(url) : '{"pending":true}'; };
            }
        `);
        if (cold) {
            vm.runInContext(`var native = JSON.parse; JSON.parse = function (t) { var v = native(t); if (v) delete v.adSlots; return v; };`, c);
            c.flush();
        }
        assert.equal(await vm.runInContext(`fetch('https://x.example/player').then(function (r) { return r.text(); })`, c), '{"video":1}');
    }

    // remove-node-text acts on scripts added later and honours excludes; addEventListener-defuser honours elements.
    c = page({ script: call('remove-node-text', 'script', 'adsbygoogle', 'excludes', 'self.__next') +
        call('addEventListener-defuser', 'click', '', 'elements', '#get-link-button') +
        call('set-cookie', 'consent', 'accept') +
        call('set-cookie', 'evil', '<script>') + call('set-local-storage-item', 'adblock_seen', 'true') },
        'stream.example', 'delete window.addEventListener; Object.setPrototypeOf(window, EventTarget.prototype);');
    vm.runInContext(`
        var node = { nodeName: 'SCRIPT', textContent: '(adsbygoogle = window.adsbygoogle || []).push({})' };
        var excluded = { nodeName: 'SCRIPT', textContent: 'self.__next_f.push([1,"adsbygoogle"])' };
        var other = { nodeName: 'SCRIPT', textContent: 'player.load()' };
        observers[0].fn([{ addedNodes: [node, excluded, other] }]);
        assert.equal(node.textContent, '');
        assert.equal(excluded.textContent, 'self.__next_f.push([1,"adsbygoogle"])');
        assert.equal(other.textContent, 'player.load()');
        var blockedBtn = new EventTarget();
        blockedBtn.matches = function (sel) { return sel === '#get-link-button'; };
        var allowedBtn = new EventTarget();
        allowedBtn.matches = function () { return false; };
        blockedBtn.addEventListener('click', function () {});
        allowedBtn.addEventListener('click', function () {});
        assert.deepEqual(listeners, ['click']);
        assert.equal(Object.prototype.hasOwnProperty.call(window, 'addEventListener'), false);
        assert.match(document.cookie, /consent=accept/);
        assert.doesNotMatch(document.cookie, /evil/);
        assert.equal(localStorage.items.adblock_seen, 'true');
    `, c);

    // YouTube runs the list scriptlets too, but not the generic class and id survey.
    c = page({ hide: ['ytd-ad-slot-renderer'], script: call('trusted-replace-xhr-response', 'a', 'b') + call('set-constant', 'ytAds', 'false') }, 'www.youtube.com',
        'var surveyed = 0; VireoBrowserTVApp.hiddenSelectors = function () { surveyed++; return "[]"; };');
    vm.runInContext(`
        assert.equal(document.adoptedStyleSheets.length, 1);
        assert.equal(window.ytAds, false);
        assert.equal(surveyed, 0);
        assert.equal(typeof window.__ready, 'undefined');
    `, c);

    // A mutation burst must scan a queued subtree once, including nested attribute changes.
    let batched = page({hide: [], script: ''}, 'stream.example', `
        var scans = 0, leafScans = 0, lookups = [];
        var root = {nodeType: 1, id: '', classList: [], querySelectorAll() { return []; }};
        var child = {nodeType: 1, id: 'panel', classList: ['ad-box'], parentElement: root,
            querySelectorAll() { scans++; return [leaf]; }};
        var leaf = {nodeType: 1, id: 'sponsor', classList: ['sponsored'], parentElement: child,
            querySelectorAll() { leafScans++; return []; }};
        document.documentElement = root;
        document.readyState = 'complete';
        VireoBrowserTVApp.hiddenSelectors = function (url, classes, ids) { lookups.push({classes, ids}); return '[]'; };
    `);
    batched.flush();
    vm.runInContext(`
        for (var i = 0; i < 100; i++) observers[0].fn([
            {type: 'attributes', target: child}, {type: 'childList', addedNodes: [child, leaf]}
        ]);
    `, batched);
    batched.flush();
    vm.runInContext(`
        assert.equal(scans, 1);
        assert.equal(leafScans, 0);
        assert.equal(lookups.length, 1);
        assert.match(lookups[0].ids, /panel/);
        assert.match(lookups[0].ids, /sponsor/);
        child.classList.push('new-ad');
        observers[0].fn([{type: 'attributes', target: child}]);
    `, batched);
    batched.flush();
    vm.runInContext(`assert.equal(lookups.length, 2); assert.equal(lookups[1].classes, 'new-ad');`, batched);

    // A long class list must not make the bridge reject the whole batch, including ordinary names.
    const dense = page({}, 'news.example', `
        var queries = [];
        var names = Array.from({length: 800}, (_, i) => 'x'.repeat(100) + i);
        names.push('y'.repeat(65537), 'sponsor-box');
        document.documentElement = {nodeType: 1, id: 'banner', classList: names};
        document.readyState = 'complete';
        VireoBrowserTVApp.hiddenSelectors = function (url, classes, ids) {
            queries.push({classes, ids});
            return '[]';
        };
    `);
    dense.flush();
    vm.runInContext(`
        assert.equal(queries.length, 2);
        assert.ok(queries.every(q => q.classes.length + q.ids.length <= 65536));
        assert.equal(queries.map(q => q.ids).join(''), 'banner');
        assert.deepEqual(queries.flatMap(q => q.classes.split(' ')), names.filter(n => n.length <= 65536));
    `, dense);

    // Repeated attribute records expose only the current DOM value. Read each target once
    // per delivery and wake the browser only when there are names to look up.
    const attributeBurst = page({}, 'stream.example', `
        var reads = 0, lookups = [];
        var root = {nodeType: 1, id: '', classList: []};
        var target = {nodeType: 1, id: 'new-slot', classes: ['new-ad'],
            get classList() { reads++; return this.classes; }};
        document.documentElement = root;
        document.readyState = 'complete';
        VireoBrowserTVApp.hiddenSelectors = function (url, classes, ids) {
            lookups.push([classes, ids]); return '[]';
        };
        function reportAttributes() {
            observers[0].fn(Array.from({length: 100}, () => ({type: 'attributes', target})));
        }
    `);
    assert.equal(attributeBurst.pendingTimers(), 0, 'the initial synchronous scan has no leftover timer');
    vm.runInContext(`reportAttributes(); assert.equal(reads, 1);`, attributeBurst);
    assert.equal(attributeBurst.pendingTimers(), 1);
    attributeBurst.flush();
    vm.runInContext(`
        assert.deepEqual(lookups, [['new-ad', 'new-slot']]);
        reportAttributes();
        assert.equal(reads, 2);
        assert.equal(lookups.length, 1);
    `, attributeBurst);
    assert.equal(attributeBurst.pendingTimers(), 0, 'known names do not schedule an empty wakeup');

    // Class or id changes on many elements are read directly and never force a whole-document walk.
    let churn = page({hide: [], script: ''}, 'stream.example', `
        var walks = 0, names = [];
        var root = {nodeType: 1, id: '', classList: []};
        var nodes = Array.from({length: 300}, (_, i) => ({nodeType: 1, id: '', classList: ['c' + i], parentElement: root}));
        document.documentElement = root;
        document.readyState = 'complete';
        document.createNodeIterator = function (node) {
            if (node === root) walks++;
            var done = false;
            return {nextNode() { if (done) return null; done = true; return node; }};
        };
        VireoBrowserTVApp.hiddenSelectors = function (url, classes) { names.push(...classes.split(' ').filter(Boolean)); return '[]'; };
    `);
    churn.flush();
    vm.runInContext(`
        assert.equal(walks, 1);
        observers[0].fn(nodes.map(function (n) { return {type: 'attributes', target: n}; }));
    `, churn);
    churn.flush();
    vm.runInContext(`assert.equal(walks, 1); assert.equal(new Set(names).size, 300);`, churn);

    // Reading the clock and creating classList objects were most of the survey's cost.
    const cheap = page({}, 'stream.example', `
        var clock = 0, names = '';
        performance = {now() { clock++; return 0; }};
        var nodes = Array.from({length: 200}, (_, i) => ({nodeType: 1, id: '',
            getAttribute(name) { return name === 'class' ? ' card  row' + (i % 2) + '\\n' : null; },
            get classList() { throw Error('classList object created'); }}));
        Element.prototype.getAttribute = function (name) { return this.getAttribute(name); };
        document.documentElement = nodes[0];
        document.readyState = 'complete';
        document.createNodeIterator = function () { var index = 1; return {nextNode() { return nodes[index++]; }}; };
        VireoBrowserTVApp.hiddenSelectors = function (url, classes) { names += classes; return '[]'; };
    `);
    vm.runInContext(`
        assert.deepEqual(names.split(' ').sort(), ['card', 'row0', 'row1']);
        assert.ok(clock <= 16, 'clock read ' + clock + ' times');
    `, cheap);

    // The generic sheet is adopted with its first rule and is never visible to the page.
    const generic = page({}, 'stream.example', `
        CSSStyleSheet.prototype.insertRule = function (rule, index) { (this.rules = this.rules || []).splice(index, 0, rule); };
        Document = class { get adoptedStyleSheets() { return this.sheets || []; } set adoptedStyleSheets(v) { this.sheets = Array.from(v); } };
        delete document.adoptedStyleSheets;
        Object.setPrototypeOf(document, Document.prototype);
        document.documentElement = {nodeType: 1, id: '', classList: ['page']};
        document.readyState = 'complete';
        VireoBrowserTVApp.hiddenSelectors = function (url, classes) { return classes === 'ad-box' ? '[".ad-box",".ad-box > p"]' : '[]'; };
    `);
    vm.runInContext(`
        assert.equal(document.sheets, undefined, 'No sheet while there is nothing to hide');
        CSSStyleSheet.prototype.insertRule = function () { throw Error('A page cannot intercept the rules'); };
        observers[0].fn([{type: 'attributes', target: {nodeType: 1, id: '', classList: ['ad-box']}}]);
    `, generic);
    generic.flush();
    vm.runInContext(`
        assert.equal(document.adoptedStyleSheets.length, 0);
    `, generic);
    // Every rule leaves alone what sits off screen or is one pixel high: that is a detector's bait.
    const rules = Array.from(generic.document.sheets[0].rules);
    assert.deepEqual(rules.map((rule) => rule.replace(/:not\(\[style\*="[^"]+"\]\)/g, '')),
        ['.ad-box{display:none!important}', '.ad-box > p{display:none!important}']);
    for (const rule of rules) {
        const spared = Array.from(rule.matchAll(/style\*="([^"]+)"/g), (match) => match[1]);
        for (const style of ['left: -9999px', 'left:-9999px', 'top: -1000px', 'top:-5000px', 'width: 1px; height: 1px;'])
            assert.ok(spared.some((text) => style.includes(text)), style);
        for (const style of ['height: 100px', 'margin: -10px', 'height: 250px; width: 300px'])
            assert.ok(!spared.some((text) => style.includes(text)), style);
    }

    // An empty block added to the body is a detector's bait: it is read only once it has content.
    const bait = page({}, 'stream.example', `
        document.documentElement = {nodeType: 1, id: '', classList: ['page']};
        document.body = {}; document.readyState = 'complete';
        var asked = [];
        VireoBrowserTVApp.hiddenSelectors = function (url, classes) { asked.push(classes); return '[]'; };
        var block = {nodeType: 1, nodeName: 'DIV', id: '', classList: ['ad-box'], parentNode: document.body, textContent: ' ', firstElementChild: null};
    `);
    vm.runInContext(`observers[0].fn([{type: 'childList', target: document.body, addedNodes: [block]}]);`, bait);
    bait.flush();
    vm.runInContext(`
        assert.ok(!asked.includes('ad-box'), 'The empty block is left alone');
        block.firstElementChild = {nodeType: 1, id: '', classList: ['creative']};
        observers[0].fn([{type: 'childList', target: block, addedNodes: [block.firstElementChild]}]);
    `, bait);
    bait.flush();
    vm.runInContext(`assert.ok(asked.join(' ').includes('ad-box'), 'A block with an ad in it is read');`, bait);

    // The subtree budget counts distinct roots, not repeated notifications at the limit.
    vm.runInContext(`
        nodes.slice(0, 256).forEach(function (node) {
            observers[0].fn([{type: 'childList', addedNodes: [node]}]);
        });
        observers[0].fn([{type: 'childList', addedNodes: [nodes[0]]}]);
    `, churn);
    churn.flush();
    vm.runInContext(`assert.equal(walks, 1, 'duplicate roots at the limit do not trigger a full walk');`, churn);
    vm.runInContext(`
        observers[0].fn([{type: 'childList', addedNodes: nodes.slice(0, 257)}]);
    `, churn);
    churn.flush();
    vm.runInContext(`assert.equal(walks, 2, '257 distinct roots still collapse to one bounded walk');`, churn);

    // A large real-DOM traversal yields and never materializes the entire subtree as a NodeList.
    let sliced = page({hide: [], script: ''}, 'stream.example', `
        var visited = 0, names = [];
        var root = {nodeType: 1, id: '', classList: [], querySelectorAll() { throw Error('Full subtree scan'); }};
        var children = Array.from({length: 1000}, (_, i) => ({nodeType: 1, id: '', classList: ['slot-' + i]}));
        document.documentElement = root;
        document.readyState = 'complete';
        document.createNodeIterator = function () {
            var index = 0;
            return {nextNode() { visited++; return children[index++]; }};
        };
        VireoBrowserTVApp.hiddenSelectors = function (url, classes) { names.push(...classes.split(' ')); return '[]'; };
    `);
    vm.runInContext(`assert.ok(visited <= 256); assert.ok(names.length < 1000);`, sliced);
    sliced.flush();
    vm.runInContext(`assert.equal(new Set(names).size, 1000);`, sliced);

    // Model live DOM traversal, including NodeIterator's pre-removal adjustment.
    let removal = page({hide: [], script: ''}, 'stream.example', `
        var names = [], iterators = [];
        var root = {nodeType: 1, id: '', classList: []};
        var children = Array.from({length: 1000}, (_, i) => ({nodeType: 1, id: '', classList: ['slot-' + i], parentElement: root}));
        document.documentElement = root; document.readyState = 'complete';
        function after(reference) {
            if (reference === root) return children[0] || null;
            return reference.parentElement === root ? children[children.indexOf(reference) + 1] || null : null;
        }
        document.createTreeWalker = function () {
            var reference = root;
            return {nextNode() { return reference = after(reference); }};
        };
        document.createNodeIterator = function () {
            var iterator = {reference: root, before: true,
                nextNode() {
                    if (this.before) { this.before = false; return this.reference; }
                    var next = after(this.reference);
                    if (next) this.reference = next;
                    return next;
                }};
            iterators.push(iterator); return iterator;
        };
        function removeCurrent() {
            var current = iterators.length ? iterators[0].reference : children[254];
            var index = children.indexOf(current);
            assert.ok(index >= 0);
            iterators.forEach(function (iterator) {
                if (iterator.reference === current) { iterator.reference = children[index - 1] || root; iterator.before = false; }
            });
            children.splice(index, 1); current.parentElement = null;
            observers[0].fn([{type: 'childList', addedNodes: [], removedNodes: [current]}]);
        }
        VireoBrowserTVApp.hiddenSelectors = function (url, classes) { names.push(...classes.split(' ')); return '[]'; };
    `);
    vm.runInContext(`assert.ok(names.length < 1000); removeCurrent();`, removal);
    removal.flush();
    vm.runInContext(`assert.equal(new Set(names).size, 1000, 'removing current node must not drop later siblings');`, removal);

    // Every procedural rule still runs, but a batch yields after at most sixteen rules.
    let proceduralBatch = page({procedural: Array.from({length: 40}, (_, i) => JSON.stringify({
        selector: [{type: 'css-selector', arg: '.slot-' + i}, {type: 'has-text', arg: 'ad'}]
    }))}, 'stream.example', `
        var queries = [];
        document.documentElement = {};
        document.querySelectorAll = function (query) { queries.push(query); return []; };
    `);
    vm.runInContext(`__ready(); assert.ok(queries.length > 0 && queries.length <= 16);`, proceduralBatch);
    proceduralBatch.flush();
    vm.runInContext(`assert.equal(queries.length, 40); assert.equal(new Set(queries).size, 40);`, proceduralBatch);

    // Frames inserted by the named method get this window's wrapped functions (fetch, and
    // XMLHttpRequest for ".prototype"); cross-origin frames and other nodes are left alone.
    let multi = page({ script: call('trusted-prevent-dom-bypass', 'Node.prototype.appendChild', 'fetch JSON.parse') }, 'stream.example', `
        function Node() {}
        Node.prototype.appendChild = function appendChild(node) { return node; };
        var parsePristine = function () {}, fetchPristine = function () {};
        var frame = { nodeType: 1, nodeName: 'IFRAME', contentWindow: { location: { href: location.href },
            fetch: fetchPristine, JSON: { parse: parsePristine } } };
    `);
    vm.runInContext(`
        new Node().appendChild(frame);
        assert.equal(frame.contentWindow.fetch, window.fetch);
        assert.equal(frame.contentWindow.JSON.parse, JSON.parse);
    `, multi);

    let bypass = page({ script: call('trusted-prevent-dom-bypass', 'Node.prototype.appendChild', 'fetch') +
        call('trusted-prevent-dom-bypass', 'Node.prototype.appendChild', 'XMLHttpRequest.prototype') +
        call('no-fetch-if', 'ads') }, 'stream.example', `
        function Node() {}
        Node.prototype.appendChild = function appendChild(node) { return node; };
        window.XMLHttpRequest = function XMLHttpRequest() {};
        var fetchText = Function.prototype.toString.call(window.fetch);
        var pristine = function () { return Promise.resolve('pristine'); };
        var blank = { href: 'about:blank' };
        var frame = { nodeType: 1, nodeName: 'IFRAME', contentWindow: { location: blank, fetch: pristine, XMLHttpRequest: function () {} } };
        var nested = { nodeType: 1, nodeName: 'IFRAME', contentWindow: { location: blank, fetch: pristine } };
        var box = { nodeType: 1, nodeName: 'DIV', getElementsByTagName(tag) { return tag === 'iframe' ? [nested] : []; } };
        // A same-origin frame showing its own page keeps its functions (URLs resolve against it).
        var page = { nodeType: 1, nodeName: 'IFRAME', contentWindow: { location: { href: 'https://stream.example/chat' }, fetch: pristine } };
        var foreign = { nodeType: 1, nodeName: 'IFRAME', get contentWindow() { throw new Error('cross-origin'); } };
    `);
    vm.runInContext(`
        var parent = new Node();
        assert.equal(parent.appendChild(frame), frame);
        assert.equal(frame.contentWindow.fetch, window.fetch);
        assert.notEqual(window.fetch, pristine);
        assert.equal(frame.contentWindow.XMLHttpRequest, window.XMLHttpRequest);
        parent.appendChild(box);
        assert.equal(nested.contentWindow.fetch, window.fetch);
        assert.equal(parent.appendChild(foreign), foreign);
        parent.appendChild(page);
        assert.equal(page.contentWindow.fetch, pristine);
        // Wrapped functions print as the original, and so does the masked toString itself.
        assert.equal(Function.prototype.toString.call(window.fetch), fetchText);
        assert.equal(Function.prototype.toString.call(Node.prototype.appendChild), 'function appendChild(node) { return node; }');
        assert.equal(Function.prototype.toString.call(Function.prototype.toString), 'function toString() { [native code] }');
    `, bypass);

    // Nothing of the browser stays in window; its state is reachable even after the page wraps
    // toString as zone.js does, dropping the arguments.
    const clean = page({ hide: ['.ad'] }, 'stream.example', `
        VireoDownload = { postMessage() {} };
        var before = Reflect.ownKeys(window);
    `);
    vm.runInContext(`
        assert.deepEqual(Reflect.ownKeys(window).filter((key) => !before.includes(key)), []);
        assert.equal(typeof VireoDownload + typeof VireoBrowserTVApp, 'undefinedundefined');
        const original = Function.prototype.toString;
        Function.prototype.toString = function () { return original.call(this); };
        assert.equal(Function.prototype.toString.call(Array), 'function Array() { [native code] }');
    `, clean);
    assert.equal(shared(clean).pageFilters, 'ready');
    assert.equal(typeof shared(clean).download.postMessage, 'function');

    // set-cookie-reload reloads once, and only for a value that untrusted lists may set.
    const cookieReload = page({ script: call('set-cookie-reload', 'ad', '1') + call('set-cookie-reload', 'id', 'x-y-z') }, 'cookie.example', `
        var jar = '', reloads = 0;
        Object.defineProperty(document, 'cookie', { configurable: true, get() { return jar; }, set(v) { jar = v.split(';')[0]; } });
        location.reload = function () { reloads++; };
    `);
    vm.runInContext(`assert.equal(reloads, 1); assert.equal(jar, 'ad=1');`, cookieReload);

    // Inserting a real DocumentFragment consumes its children before appendChild returns.
    const fragmentBypass = page({script: call('trusted-prevent-dom-bypass', 'Node.prototype.appendChild', 'fetch')},
        'stream.example', `
        function Node() {}
        Node.prototype.appendChild = function (node) {
            if (node.nodeType === 11) node.children = [];
            return node;
        };
        var pristine = function () {};
        var blankFrame = {nodeType: 1, nodeName: 'IFRAME', contentWindow: {
            location: {href: 'about:blank'}, fetch: pristine}};
        var pageFrame = {nodeType: 1, nodeName: 'IFRAME', contentWindow: {
            location: {href: 'https://stream.example/chat'}, fetch: pristine}};
        var foreignFrame = {nodeType: 1, nodeName: 'IFRAME', get contentWindow() { throw Error('cross-origin'); }};
        var fragment = {nodeType: 11, children: [blankFrame, pageFrame, foreignFrame],
            querySelectorAll(selector) { assert.equal(selector, 'iframe'); return this.children.slice(); }};
    `);
    vm.runInContext(`
        assert.equal(new Node().appendChild(fragment), fragment);
        assert.equal(fragment.children.length, 0);
        assert.equal(blankFrame.contentWindow.fetch, window.fetch, 'protect frames moved out of a consumed fragment');
        assert.equal(pageFrame.contentWindow.fetch, pristine, 'keep a legitimate frame independent');
    `, fragmentBypass);

    // json-edit queries taken from the bundled uBlock filters. Untrusted names only remove.
    let edit = page({ script: call('json-edit', '..nodes.*[?.sponsored_data]') + call('json-edit', '.showAds=false') +
        call('trusted-json-edit', '[?.type=="ads"].visibility.status="hidden"') +
        call('trusted-json-edit', '.lact="${now}"') +
        call('trusted-json-edit', '.title=repl({"regex":"Ad ","flags":"g","replacement":""})') +
        call('json-edit', '.broken[?.x==') + call('trusted-json-edit', '.x=call(["${obj}","f"])') });
    vm.runInContext(`
        var feed = JSON.parse('{"data":{"nodes":[{"id":1},{"id":2,"sponsored_data":{}},{"id":3}]},"showAds":true}');
        assert.deepEqual(feed.data.nodes.map(function (n) { return n.id; }), [1, 3]);
        assert.equal(feed.showAds, true);
        var cards = JSON.parse('[{"type":"ads","visibility":{"status":"shown"}},{"type":"text","visibility":{"status":"shown"}}]');
        assert.equal(cards[0].visibility.status, 'hidden');
        assert.equal(cards[1].visibility.status, 'shown');
        assert.equal(JSON.parse('{"title":"Ad one Ad two"}').title, 'one two');
        assert.equal(JSON.parse('7'), 7);
        assert.match(JSON.parse('{"lact":"0"}').lact, /^[0-9]{13}$/);
    `, edit);

    // Explicit array indices may arrive unsorted or repeated; edits refer to the original array.
    for (const [query, expected] of [['.items[2,0]', [1, 3]], ['.items[0,2]', [1, 3]],
            ['.items[2,0,2]', [1, 3]], ['.items[-1,0]', [1, 2]]]) {
        const arrays = page({script: call('json-edit', query)});
        vm.runInContext(`assert.deepEqual(JSON.parse('{"items":[0,1,2,3]}').items, ${JSON.stringify(expected)});`, arrays);
    }
    const inherited = page({script: call('json-edit', '.__proto__.vireoSentinel')}, 'stream.example', `
        Object.prototype.vireoSentinel = 'keep';
    `);
    vm.runInContext(`
        assert.deepEqual(JSON.parse('{"id":1}'), {id: 1});
        assert.equal(Object.prototype.vireoSentinel, 'keep', 'JSON edits must not traverse inherited properties');
    `, inherited);
    const ownProto = page({script: call('json-edit', '.__proto__.ad')});
    vm.runInContext(`
        var value = JSON.parse('{"__proto__":{"ad":true,"keep":1}}');
        assert.equal(Object.hasOwn(value, '__proto__'), true);
        assert.deepEqual(value.__proto__, {keep: 1}, 'an own JSON property named __proto__ is still data');
    `, ownProto);

    // Responses: fetch (propsToMatch) and JSON Lines over XHR; other URLs are untouched.
    let responses = page({ script: call('trusted-json-edit-fetch-response', '.result.PlayAds=false', 'propsToMatch', '/api/get-urls') +
        call('jsonl-edit-xhr-response', '..node[?.*.__typename=="SponsoredData"]', 'propsToMatch', '/graphql') }, 'stream.example', `
        Response = class { constructor(body, init) { this.body = body; this.status = init && init.status;
            this.headers = { get(name) { return name === 'content-type' ? 'application/json' : null; } }; }
            clone() { return this; } text() { return Promise.resolve(this.body); } };
        window.fetch = function () { return Promise.resolve(new Response('{"result":{"PlayAds":true,"url":"v"}}', { status: 200 })); };
        function XMLHttpRequest() { this.readyState = 4; this.responseType = ''; }
        XMLHttpRequest.prototype.open = function () {};
        Object.defineProperty(XMLHttpRequest.prototype, 'responseText', { configurable: true, get() { return this.body; } });
        Object.defineProperty(XMLHttpRequest.prototype, 'response', { configurable: true, get() { return this.body; } });
        window.XMLHttpRequest = XMLHttpRequest;
    `);
    const edited = await vm.runInContext(`fetch('https://stream.example/api/get-urls').then(function (r) { return r.text(); })`, responses);
    assert.deepEqual(JSON.parse(edited), { result: { PlayAds: false, url: 'v' } });
    const untouched = await vm.runInContext(`fetch('https://stream.example/other').then(function (r) { return r.text(); })`, responses);
    assert.equal(untouched, '{"result":{"PlayAds":true,"url":"v"}}');
    vm.runInContext(`
        var xhr = new XMLHttpRequest();
        xhr.open('POST', 'https://stream.example/api/graphql');
        xhr.body = '{"node":{"a":{"__typename":"SponsoredData"}},"id":1}\\n{"node":{"a":{"__typename":"Story"}},"id":2}';
        var lines = xhr.responseText.split('\\n').map(function (l) { return JSON.parse(l); });
        assert.deepEqual(lines[0], { id: 1 });
        assert.equal(lines[1].node.a.__typename, 'Story');
    `, responses);

    // Inbound copies, setters with v2 regex keys, outbound text, navigation and clipboard.
    let misc = page({ script: call('trusted-edit-inbound-object', 'JSON.stringify', '0',
            '[?.attestationRequest][?.context.client.userAgent=/yahi|instream/]+={"params":"YAHI"}') +
        call('edit-object-on-setter', 'flashvars', 'v2:$./^adv_/') +
        call('trusted-replace-outbound-text', 'makeText', '/ad/g', 'x', 'condition', 'keep') +
        call('trusted-replace-outbound-text', 'encoded', 'ad', 'ok', 'encoding', 'base64') +
        call('prevent-navigation', '/werbeblocker/i') + call('prevent-clipboard-write', '/^powershell /') +
        call('multiup') }, 'stream.example', `
        btoa = function (s) { return { 'ad here': 'YWQgaGVyZQ==', 'ok here': 'b2sgaGVyZQ==' }[s]; };
        window.makeText = function () { return this.text; };
        window.encoded = function () { return btoa('ad here'); };
        var navigation = { addEventListener(type, fn) { this.handler = fn; } };
        window.navigation = navigation;
        var copied = [];
        function Clipboard() {}
        Clipboard.prototype.writeText = function (text) { copied.push(text); return Promise.resolve(); };
        window.Clipboard = Clipboard;
        var commands = [], selected = '';
        document.execCommand = function execCommand(command) { commands.push(command); return true; };
        document.getSelection = function () { return { toString() { return selected; } }; };
        var clickHandler = null;
        document.addEventListener = function (type, fn) { if (type === 'click') clickHandler = fn; };
    `);
    vm.runInContext(`
        var request = { attestationRequest: 1, context: { client: { userAgent: 'x-yahi' } } };
        var sent = JSON.parse(JSON.stringify(request));
        assert.equal(sent.params, 'YAHI');
        assert.equal(request.params, undefined);
        assert.equal(JSON.parse(JSON.stringify({ attestationRequest: 1, context: { client: { userAgent: 'web' } } })).params, undefined);
        window.flashvars = { adv_pre: 'u', adv_post: 'v', video: 'w' };
        assert.deepEqual(Object.keys(flashvars), ['video']);
        assert.equal(makeText.call({ text: 'keep ad ad' }), 'keep x x');
        assert.equal(makeText.call({ text: 'other ad' }), 'other ad');
        assert.equal(atob(encoded()), 'ok here');
        var event = { userInitiated: false, cancelable: true, destination: { url: 'https://s.example/Werbeblocker' },
            preventDefault() { this.prevented = true; } };
        navigation.handler(event);
        assert.equal(event.prevented, true);
        var clicked = { userInitiated: true, cancelable: true, destination: { url: 'https://s.example/werbeblocker' },
            preventDefault() { this.prevented = true; } };
        navigation.handler(clicked);
        assert.equal(clicked.prevented, undefined);
        new Clipboard().writeText('powershell -w hidden');
        new Clipboard().writeText('hello');
        new Clipboard().writeText('  powershell -enc AAA  ');
        assert.deepEqual(copied, ['hello']);
        // The legacy copy command copies the selection: a matching lure is dropped, others copy.
        selected = '   powershell -w hidden -c iwr  ';
        assert.equal(document.execCommand('copy'), true);
        selected = 'plain text';
        document.execCommand('copy');
        document.execCommand('bold');
        assert.deepEqual(commands, ['copy', 'bold']);
        var form = {};
        var button = { parentElement: form, matches(s) { return s === 'button[link]'; }, closest() { return form; },
            getAttribute() { return ' https://multiup.example/file '; } };
        var stopped = 0;
        clickHandler({ target: button, preventDefault() { stopped++; }, stopPropagation() { stopped++; } });
        assert.equal(location.href, 'https://multiup.example/file');
        assert.equal(stopped, 2);
    `, misc);

    // A text control's selected value is independent of Document.getSelection().
    const controlClipboard = page({script: call('prevent-clipboard-write', '/^powershell /',
        'excludeMatches', 'allowed')}, 'stream.example', `
        var copiedCommands = [], selected = '';
        document.execCommand = function (command) { copiedCommands.push(command); return true; };
        document.getSelection = function () { return {toString() { return selected; }}; };
        document.activeElement = null;
    `);
    vm.runInContext(`
        var value = 'prefix powershell blocked suffix';
        for (var localName of ['input', 'textarea']) {
            document.activeElement = {localName: localName, value: value,
                selectionStart: 7, selectionEnd: 25};
            assert.equal(document.execCommand('copy'), true);
            assert.equal(document.execCommand('cut'), true);
        }
        assert.deepEqual(copiedCommands, [], 'block matching selected text from inputs and textareas');
        // Copy only the selected slice, never test the entire value or a stale page selection.
        document.activeElement.selectionStart = 0;
        document.activeElement.selectionEnd = 6;
        selected = 'powershell blocked';
        document.execCommand('copy');
        document.activeElement = {localName: 'input', value: 'powershell allowed', selectionStart: 0, selectionEnd: 18};
        document.execCommand('copy');
        document.activeElement = {localName: 'input', value: 'plain', selectionStart: null, selectionEnd: null};
        selected = 'plain';
        document.execCommand('copy');
        document.execCommand('bold');
        document.activeElement = {localName: 'div'};
        selected = 'powershell blocked';
        document.execCommand('copy');
        assert.deepEqual(copiedCommands, ['copy', 'copy', 'copy', 'bold']);
    `, controlClipboard);

    // A page that assigns its own sheets keeps the hiding sheet in the document, and never reads it.
    let sheets = page({ hide: ['.ad'], script: call('remove-cookie', 'tracker') }, 'stream.example', `
        Document = class { get adoptedStyleSheets() { return this.sheets || []; } set adoptedStyleSheets(v) { this.sheets = Array.from(v); } };
        delete document.adoptedStyleSheets;
        Object.setPrototypeOf(document, Document.prototype);
        var nativeSheets = Object.getOwnPropertyDescriptor(Document.prototype, 'adoptedStyleSheets');
        var nativeText = [nativeSheets.get, nativeSheets.set].map((f) => Function.prototype.toString.call(f));
        cookieJar = ['100%=x', 'tracker=1'];
        location.pathname = '/watch';
    `);
    vm.runInContext(`
        var hiding = document.sheets[0], theirs = new CSSStyleSheet(), other = new CSSStyleSheet(), shadow = new Document();
        assert.match(hiding.css, /\\.ad/);
        assert.equal(document.adoptedStyleSheets.length, 0, 'A page does not see the hiding sheet');
        var list = document.adoptedStyleSheets;
        document.adoptedStyleSheets = [theirs];
        assert.deepEqual(document.sheets, [theirs, hiding]);
        assert.deepEqual(Array.from(document.adoptedStyleSheets), [theirs]);
        assert.equal(document.adoptedStyleSheets, list, 'The list keeps its identity');
        document.adoptedStyleSheets = document.adoptedStyleSheets.concat([]);
        assert.deepEqual(document.sheets, [theirs, hiding], 'The hiding sheet is not repeated');
        // Changes in place reach the document.
        document.adoptedStyleSheets.push(other);
        assert.deepEqual(document.sheets, [theirs, other, hiding]);
        document.adoptedStyleSheets.splice(0, 1);
        assert.deepEqual(document.sheets, [other, hiding]);
        assert.deepEqual(Array.from(document.adoptedStyleSheets), [other]);
        assert.equal(Reflect.set(document.adoptedStyleSheets, 5, theirs), false, 'No gaps, as in the browser');
        document.adoptedStyleSheets.length = 0;
        assert.deepEqual(document.sheets, [hiding]);
        shadow.adoptedStyleSheets = [theirs];
        assert.deepEqual(shadow.adoptedStyleSheets, [theirs], 'Other documents are left alone');
        var wrapped = Object.getOwnPropertyDescriptor(Document.prototype, 'adoptedStyleSheets');
        assert.deepEqual([wrapped.get, wrapped.set].map((f) => Function.prototype.toString.call(f)), nativeText);
        assert.ok(cookieJar.includes('tracker=') , 'A cookie named with a stray % does not stop the others');
    `, sheets);

    // Single injection per frame.
    vm.runInContext(source, c);
    vm.runInContext(`assert.equal(document.adoptedStyleSheets.length, 1);`, c);

    console.log('Page filters passed: trusted values/storage/arguments, constructed stylesheet, procedural/action filters, media report, DOM bypass, toString masking, json-edit queries/responses/JSONL, inbound/setter edits, outbound text, navigation, clipboard, multiup, hidden markers, set-constant, aopr/acs/aopw, timers, listeners, nowoif, noeval-if, no-fetch-if, json-prune, rmnt, cookies/storage, YouTube list scriptlets');
})().catch((error) => { console.error(error); process.exit(1); });
