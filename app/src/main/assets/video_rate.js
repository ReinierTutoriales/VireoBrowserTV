// Measures how many frames per second a long video has, so that the screen can be set to the same
// rate in fullscreen: a 24 fps film on a 60 Hz screen repeats frames unevenly and pans look jerky.
(function () {
    'use strict';
    var shared = __VIREO_SHARED__;
    var bridge = window.VireoVideo;
    try { delete window.VireoVideo; } catch (_) {}
    if (shared.videoRate || !bridge || !window.HTMLVideoElement || !HTMLVideoElement.prototype.requestVideoFrameCallback) return;
    shared.videoRate = true;
    // Four seconds of film. Shorter videos never set the rate, but a clip undoes the one of the film
    // before it. Ads do not: the film comes back after them, and each change blacks out the screen.
    var FRAMES = 96, LONG = 600, AD = 60;
    var known = new WeakMap(), measuring = new WeakSet(), said = 0;

    function say(rate) {
        // The browser listens only in fullscreen, and forgets it afterwards: a rate is said every time.
        if (rate || said) bridge.postMessage(String(rate));
        said = rate;
    }
    // A decoration or a preview is smaller than half of its page.
    function shown(video) { return !video.paused && video.clientWidth * 2 >= window.innerWidth; }
    function report(video) {
        // Played faster or slower, it no longer has the rate of its film.
        if (shown(video)) say(video.playbackRate === 1 ? known.get(video) : 0);
    }
    function measure(video) {
        if (!(video.duration >= LONG)) {
            if (video.duration >= AD && shown(video)) say(0);
            return;
        }
        if (known.has(video)) { report(video); return; }
        if (measuring.has(video)) return;
        measuring.add(video);
        var last = null, steps = [], calls = 0;
        function onFrame(_, frame) {
            // Only frames shown one after another tell the rate; a skipped one would halve it.
            if (last && frame.presentedFrames === last.presentedFrames + 1 && frame.mediaTime > last.mediaTime) {
                steps.push(frame.mediaTime - last.mediaTime);
            }
            last = frame;
            if (steps.length < FRAMES && ++calls < FRAMES * 4 && !video.paused) { video.requestVideoFrameCallback(onFrame); return; }
            measuring.delete(video);
            if (steps.length < FRAMES) return;
            var middle = steps.slice().sort(function (a, b) { return a - b; })[FRAMES >> 1];
            // The average removes the rounding of the time stamps; a seek or a gap is left out.
            var even = steps.filter(function (step) { return Math.abs(step - middle) < middle / 4; });
            if (even.length < FRAMES * 0.8) { if (shown(video)) say(0); return; }
            var total = even.reduce(function (sum, step) { return sum + step; }, 0);
            known.set(video, Math.round(even.length / total * 1000) / 1000);
            report(video);
        }
        video.requestVideoFrameCallback(onFrame);
    }
    function measureAll() { document.querySelectorAll('video').forEach(function (video) { if (!video.paused) measure(video); }); }
    document.addEventListener('playing', function (event) { if (event.target instanceof HTMLVideoElement) measure(event.target); }, true);
    document.addEventListener('emptied', function (event) { known.delete(event.target); }, true);
    document.addEventListener('ratechange', function (event) { if (known.has(event.target)) report(event.target); }, true);
    document.addEventListener('fullscreenchange', function () { if (document.fullscreenElement) measureAll(); });
    // A player that grows to fullscreen with its frame.
    window.addEventListener('resize', measureAll);
})();
