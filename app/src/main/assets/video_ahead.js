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
    // How much to have read ahead, not a ceiling of traffic: a server that does not say the size of a segment
    // can send one more piece before it is cut. Kept on disk, not in memory. WebView's smallest web cache is 20 MB: reading further ahead would push
    // out the segments that are needed first. Reading them costs memory meanwhile: half on a small device.
    var BYTES = __VIREO_SMALL_DEVICE__ ? 6e6 : 12e6;
    // Segments of all the lists kept, other qualities and earlier videos included, and of the longest one
    // accepted: the one being played and a new one always fit. A three-hour film has 2,700 to 5,400.
    var SEGMENTS = 12000, LONGEST = SEGMENTS / 2;
    var PAUSE = 60000; // A short pause goes on filling, as people expect of it; a long one is somebody who left.
    var fetchNative = window.fetch, now = performance.now.bind(performance);
    var proto = XMLHttpRequest.prototype, header = proto.getResponseHeader, listen = EventTarget.prototype.addEventListener;
    var segments = new Map(), lists = new Map(), requests = new WeakMap(), heard = new WeakSet(), unstorable = new Set();
    var loading = 0, last = null, own = null, resting = 0, kept = 0, viewing = 0, film = null;

    /** Whether the filters of this page keep its own requests for this address from leaving. */
    function filtered(url, credentials, redirect) {
        var details = {url: url, method: 'GET', mode: 'cors', credentials: credentials, redirect: redirect, cache: 'default'};
        return (shared.prevented || []).some(function (matches) { return matches(details); });
    }
    /** Ends it for this list; [lasting] also when the player asks for the same address again. */
    function refuse(list, lasting) {
        list.refused = true;
        if (!lasting) return;
        unstorable.add(list.name);
        if (unstorable.size > 50) unstorable.delete(unstorable.values().next().value);
    }
    function drop(address) {
        var list = lists.get(address);
        if (!list) return;
        lists.delete(address);
        kept -= list.length;
        list.forEach(function (segment) {
            var found = segments.get(segment.url);
            if (found && found.list === list) segments.delete(segment.url);
        });
    }
    function learn(text, address) {
        if (typeof text !== 'string' || text.lastIndexOf('#EXTM3U', 1) === -1 || text.indexOf('#EXT-X-ENDLIST') === -1 ||
            text.indexOf('#EXT-X-BYTERANGE') !== -1) return;
        var list = [];
        list.name = address;
        list.seconds = 0;
        if (unstorable.has(list.name)) return;
        for (var from = 0, to; from < text.length; from = to + 1) {
            to = text.indexOf('\n', from);
            if (to < 0) to = text.length;
            var line = text.slice(from, to).trim();
            if (line.lastIndexOf('#EXTINF:', 0) === 0) list.seconds += parseFloat(line.slice(8)) || 0;
            if (!line || line.charAt(0) === '#') continue;
            if (list.length === LONGEST) return;
            try { list.push({url: new URL(line, address).href, size: 0, time: 0}); } catch (_) {}
        }
        drop(address);
        lists.set(address, list);
        kept += list.length;
        list.forEach(function (segment, index) { segments.set(segment.url, {list: list, index: index}); });
        // The oldest first, never the one being played.
        lists.forEach(function (old, from) {
            if (kept > SEGMENTS && old !== list && !(last && last.list === old)) drop(from);
        });
    }
    /** Whether the server allows storing the answer for a minute or more, as HTTP caches decide it. */
    function storable(read) {
        var control = (read('cache-control') || '').toLowerCase();
        if (/no-store|no-cache|private\s*=/.test(control)) return false;
        var age = /max-age=(\d+)/.exec(control);
        if (age) return +age[1] >= 60;
        var expires = Date.parse(read('expires') || '');
        if (expires) return expires - Date.now() >= 60000;
        // Without an explicit time, caches keep it for a tenth of its age.
        var modified = Date.parse(read('last-modified') || '');
        return !!modified && Date.now() - modified >= 600000;
    }
    function idle() { return !loading && !document.hidden && resting !== true; }
    async function readAhead() {
        if (!idle() || own || !last) return;
        var from = last, list = from.list, left = BYTES, usual = from.list[from.index].size;
        var redirect = from.personal ? 'error' : 'follow';
        for (var i = from.index + 1; i < from.list.length && !list.refused && idle() && last === from; i++) {
            var segment = from.list[i];
            // What the player sends to one server, such as a key, is not for another one.
            if (from.personal && new URL(segment.url).origin !== from.origin) return;
            if (filtered(segment.url, from.credentials, redirect)) continue;
            // One that does not fit is not started: what was read of it would be thrown away.
            if ((segment.size || usual) > left) return;
            if (!segment.time) {
                var request = own = {url: segment.url, abort: new AbortController()};
                var start = now(), bytes = 0;
                try {
                    var answer = await fetchNative.call(window, segment.url, {signal: request.abort.signal, priority: 'low',
                        credentials: from.credentials, headers: from.headers, redirect: redirect});
                    var fine = answer.status === 200;
                    if (!fine || !storable(function (name) { return answer.headers.get(name); })) { refuse(list, fine); request.abort.abort(); return; }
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
                    if (!request.abort.signal.aborted) refuse(list, false);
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
        request.viewing = viewing;
        // The player takes over: the same segment is shared by the cache, any other one gives way.
        if (own && own.url !== request.url) yieldNow();
    }
    function onEnd() {
        var request = requests.get(this), found = request.found, xhr = this;
        if (!found) {
            if ((xhr.responseType === '' || xhr.responseType === 'text') && xhr.status === 200) learn(xhr.responseText, xhr.responseURL);
            return;
        }
        request.found = null;
        loading--;
        // Asked for by a player that was closed while it arrived.
        if (xhr.status !== 200 || request.viewing !== viewing) return;
        var segment = found.list[found.index];
        var credentials = xhr.withCredentials ? 'include' : 'same-origin';
        if (filtered(segment.url, credentials, 'follow')) return;
        // It was stored but had to be downloaded again: this server or cache does not keep it.
        if (segment.time > 300) found.list.misses = now() - request.start > segment.time / 2 ? (found.list.misses || 0) + 1 : 0;
        if (found.list.misses > 1 || !storable(function (name) { return header.call(xhr, name); })) { refuse(found.list, true); return; }
        segment.size = +header.call(xhr, 'content-length') || segment.size;
        last = {list: found.list, index: found.index, headers: request.headers, credentials: credentials,
            origin: new URL(segment.url).origin, personal: xhr.withCredentials || Object.keys(request.headers).length > 0};
        film = playerOf(found.list) || film;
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
    function videos() { return Array.from(document.querySelectorAll('video')); }
    /** The video that plays this list: the one that lasts the same. */
    function playerOf(list) {
        return videos().find(function (video) { return Math.abs(video.duration - list.seconds) <= Math.max(1, list.seconds / 100); });
    }
    /** Whether the film goes on without [except]; until its player is known, whether any video does. */
    function playing(except) {
        if (film) return film !== except && !film.paused;
        return videos().some(function (video) { return video !== except && !video.paused; });
    }
    // A preview or an ad that ends beside the film is not the end of the film, even if the film is paused.
    function leave(event) {
        if (film ? event.target !== film : playing(event.target)) return;
        viewing++; last = film = null; yieldNow();
    }
    // Nobody is watching: the page is in the background, the video ended, was closed or changed, or is on a long pause.
    document.addEventListener('visibilitychange', function () { if (document.hidden) yieldNow(); else readAhead(); });
    document.addEventListener('emptied', leave, true);
    document.addEventListener('ended', leave, true);
    document.addEventListener('pause', function () {
        if (resting) return;
        resting = setTimeout(function () { resting = !playing(); if (resting) yieldNow(); }, PAUSE);
    }, true);
    document.addEventListener('playing', function () {
        if (resting !== true) clearTimeout(resting);
        resting = 0;
        readAhead();
    }, true);
    wrap('open', function (xhr, args) {
        // Opened again while it was loading: the earlier request ends without any event.
        var before = requests.get(xhr);
        if (before && before.found) loading--;
        requests.delete(xhr);
        if (String(args[0]).toUpperCase() !== 'GET') return;
        requests.set(xhr, {url: new URL(args[1], document.baseURI).href, headers: {}, start: 0, found: null});
        if (heard.has(xhr)) return;
        heard.add(xhr);
        listen.call(xhr, 'loadstart', function () { if (requests.has(xhr)) onStart.call(xhr); });
        listen.call(xhr, 'loadend', function () { if (requests.has(xhr)) onEnd.call(xhr); });
    });
    wrap('setRequestHeader', function (xhr, args) {
        var request = requests.get(xhr);
        if (request) request.headers[String(args[0])] = String(args[1]);
    });
})();
