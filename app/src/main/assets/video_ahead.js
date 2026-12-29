// Reads the next segments of the HLS video being played into the browser's own cache while the
// player's connection is idle, so a slow spell of the server finds them already on the device. Only
// for finished videos (not live) whose segments the server lets the browser store. One request at a
// time, the ones the player would make next with its same headers, and none while it is loading.
(function () {
    'use strict';
    var shared = __VIREO_SHARED__;
    if (shared.videoAhead) return;
    shared.videoAhead = true;
    if (!window.XMLHttpRequest || !window.AbortController || !window.ReadableStream || !window.fetch) return;
    // Kept on disk, not in memory. WebView's smallest web cache is 20 MB: reading further ahead would push
    // out the segments that are needed first. Reading them costs memory meanwhile: half with 1 GB or less.
    var BYTES = navigator.deviceMemory <= 1 ? 6e6 : 12e6;
    // Lists of other qualities and earlier videos are dropped beyond this; a three-hour film has about 2,700.
    var SEGMENTS = 8000;
    var fetchNative = window.fetch, now = performance.now.bind(performance);
    var proto = XMLHttpRequest.prototype, header = proto.getResponseHeader, listen = EventTarget.prototype.addEventListener;
    var segments = new Map(), lists = new Map(), requests = new WeakMap();
    var loading = 0, last = null, own = null, stopped = false, misses = 0;

    function drop(address) {
        var list = lists.get(address);
        if (!list) return;
        lists.delete(address);
        list.forEach(function (segment) {
            var found = segments.get(segment.url);
            if (found && found.list === list) segments.delete(segment.url);
        });
    }
    function learn(text, address) {
        if (typeof text !== 'string' || text.lastIndexOf('#EXTM3U', 1) === -1 || text.indexOf('#EXT-X-ENDLIST') === -1 ||
            text.indexOf('#EXT-X-BYTERANGE') !== -1) return;
        var list = [];
        text.split('\n').forEach(function (line) {
            line = line.trim();
            if (!line || line.charAt(0) === '#') return;
            try { list.push({url: new URL(line, address).href, size: 0, time: 0}); } catch (_) {}
        });
        drop(address);
        lists.set(address, list);
        list.forEach(function (segment, index) { segments.set(segment.url, {list: list, index: index}); });
        // The oldest first, never the one being played.
        lists.forEach(function (old, from) {
            if (segments.size > SEGMENTS && old !== list && !(last && last.list === old)) drop(from);
        });
    }
    /** Whether the server allows storing the answer for a minute or more, as HTTP caches decide it. */
    function storable(xhr) {
        var control = (header.call(xhr, 'cache-control') || '').toLowerCase();
        if (/no-store|no-cache|private\s*=/.test(control)) return false;
        var age = /max-age=(\d+)/.exec(control);
        if (age) return +age[1] >= 60;
        var expires = Date.parse(header.call(xhr, 'expires') || '');
        if (expires) return expires - Date.now() >= 60000;
        // Without an explicit time, caches keep it for a tenth of its age.
        var modified = Date.parse(header.call(xhr, 'last-modified') || '');
        return !!modified && Date.now() - modified >= 600000;
    }
    function idle() { return !stopped && !loading && !document.hidden; }
    async function readAhead() {
        if (!idle() || own || !last) return;
        var from = last, left = BYTES, usual = from.list[from.index].size;
        for (var i = from.index + 1; i < from.list.length && idle() && last === from; i++) {
            var segment = from.list[i];
            // What the player sends to one server, such as a key, is not for another one.
            if (from.personal && new URL(segment.url).origin !== from.origin) return;
            // One that does not fit is not started: what was read of it would be thrown away.
            if ((segment.size || usual) > left) return;
            if (!segment.time) {
                var request = own = {url: segment.url, abort: new AbortController()};
                var start = now(), bytes = 0;
                try {
                    var answer = await fetchNative.call(window, segment.url, {signal: request.abort.signal, priority: 'low',
                        credentials: from.credentials, headers: from.headers});
                    if (answer.status !== 200) { stopped = true; request.abort.abort(); return; }
                    segment.size = +answer.headers.get('content-length') || 0;
                    if (segment.size > left) { request.abort.abort(); return; }
                    var reader = answer.body.getReader();
                    for (var part; !(part = await reader.read()).done;) {
                        bytes += part.value.length;
                        // Without a length, or with one that was not true.
                        if (bytes > left) { segment.size = bytes; request.abort.abort(); return; }
                    }
                    segment.size = bytes;
                    segment.time = Math.max(now() - start, 1);
                } catch (_) {
                    if (!request.abort.signal.aborted) stopped = true;
                    return;
                } finally { own = null; }
            }
            usual = segment.size;
            left -= segment.size;
        }
    }
    function yieldNow() { if (own) own.abort.abort(); }
    function onStart() {
        var request = requests.get(this), found = segments.get(request.url);
        if (!found) return;
        loading++;
        request.start = now();
        request.found = found;
        // The player takes over: the same segment is shared by the cache, any other one gives way.
        if (own && own.url !== request.url) yieldNow();
    }
    function onEnd() {
        var request = requests.get(this), found = request.found, xhr = this;
        if (!found) {
            if (!stopped && (xhr.responseType === '' || xhr.responseType === 'text') && xhr.status === 200) learn(xhr.responseText, xhr.responseURL);
            return;
        }
        request.found = null;
        loading--;
        if (xhr.status !== 200) return;
        var segment = found.list[found.index];
        // It was stored but had to be downloaded again: this server or cache does not keep it.
        if (segment.time > 300) misses = now() - request.start > segment.time / 2 ? misses + 1 : 0;
        if (misses > 1 || !storable(xhr)) { stopped = true; return; }
        segment.size = +header.call(xhr, 'content-length') || segment.size;
        last = {list: found.list, index: found.index, headers: request.headers, credentials: xhr.withCredentials ? 'include' : 'same-origin',
            origin: new URL(segment.url).origin, personal: xhr.withCredentials || Object.keys(request.headers).length > 0};
        // After the player has reacted to its answer and asked for more if it wants it.
        setTimeout(readAhead, 100);
    }
    function wrap(name, before) {
        proto[name] = shared.cloak(new Proxy(proto[name], { apply: function (original, xhr, args) {
            var result = Reflect.apply(original, xhr, args);
            try { before(xhr, args); } catch (_) {}
            return result;
        } }), proto[name]);
    }
    // Nobody is watching: the page is in the background, or the player was closed or given another video.
    document.addEventListener('visibilitychange', function () { if (document.hidden) yieldNow(); else readAhead(); });
    document.addEventListener('emptied', function () { last = null; yieldNow(); }, true);
    wrap('open', function (xhr, args) {
        if (String(args[0]).toUpperCase() !== 'GET') { requests.delete(xhr); return; }
        var known = requests.has(xhr);
        requests.set(xhr, {url: new URL(args[1], document.baseURI).href, headers: {}, start: 0, found: null});
        if (known) return;
        listen.call(xhr, 'loadstart', function () { if (requests.has(xhr)) onStart.call(xhr); });
        listen.call(xhr, 'loadend', function () { if (requests.has(xhr)) onEnd.call(xhr); });
    });
    wrap('setRequestHeader', function (xhr, args) {
        var request = requests.get(xhr);
        if (request) request.headers[String(args[0])] = String(args[1]);
    });
})();
