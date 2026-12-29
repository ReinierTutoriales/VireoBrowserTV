// Measures how many frames per second a long video has, so that the screen can be set to the same
// rate in fullscreen: a 24 fps film on a 60 Hz screen repeats frames unevenly and pans look jerky.
(function () {
    'use strict';
    var shared = __VIREO_SHARED__;
    var bridge = window.VireoVideo;
    try { delete window.VireoVideo; } catch (_) {}
    if (shared.videoRate || !bridge || !window.HTMLVideoElement || !HTMLVideoElement.prototype.requestVideoFrameCallback) return;
    shared.videoRate = true;
    var FRAMES = 96, LONG = 600; // Four seconds of film; ads and clips never change the screen.
    var known = new WeakMap(), measuring = new WeakSet();

    function report(video) {
        var rate = known.get(video);
        // A decoration or a preview is smaller than half of its page.
        if (rate && !video.paused && video.clientWidth * 2 >= window.innerWidth) bridge.postMessage(String(rate));
    }
    function measure(video) {
        if (!(video.duration >= LONG)) return;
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
            if (even.length < FRAMES * 0.8) return;
            var total = even.reduce(function (sum, step) { return sum + step; }, 0);
            known.set(video, Math.round(even.length / total * 1000) / 1000);
            report(video);
        }
        video.requestVideoFrameCallback(onFrame);
    }
    function measureAll() { document.querySelectorAll('video').forEach(function (video) { if (!video.paused) measure(video); }); }
    document.addEventListener('playing', function (event) { if (event.target instanceof HTMLVideoElement) measure(event.target); }, true);
    document.addEventListener('emptied', function (event) { known.delete(event.target); }, true);
    // A player that grows to fullscreen, itself or with its frame.
    window.addEventListener('resize', measureAll);
})();
