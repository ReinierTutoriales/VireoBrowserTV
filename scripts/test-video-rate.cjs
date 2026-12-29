// Runs video_rate.js against a simulated player: the rate it reports, and the videos it leaves alone.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { asset } = require('./injected-asset.cjs');
const script = asset('video_rate.js');

function page({ fps = 24, round = 1e6, duration = 5400, width = 1920, skipEvery = 0, seekAt = 0 } = {}) {
    const sent = [];
    class HTMLVideoElement extends EventTarget {
        paused = false; playbackRate = 1; duration = duration; clientWidth = width; asked = 0;
        requestVideoFrameCallback(callback) { this.asked++; this.callback = callback; }
        /** Presents [count] frames, with time stamps rounded as containers do. */
        show(count) {
            for (let i = 0; i < count && this.callback; i++) {
                this.n = (this.n ?? 0) + 1;
                this.shown = (this.shown ?? 0) + (skipEvery && this.n % skipEvery === 0 ? 2 : 1);
                const callback = this.callback; this.callback = null;
                callback(0, { presentedFrames: this.shown, mediaTime: Math.round((this.shown / fps + (seekAt && this.n > seekAt ? 300 : 0)) * round) / round });
            }
        }
    }
    const video = new HTMLVideoElement(), document = {}, listeners = {}, on = (type, run) => { listeners[type] = run; };
    const context = vm.createContext({ HTMLVideoElement, innerWidth: 1920, VireoVideo: { postMessage: (m) => sent.push(m) },
        addEventListener: on, document: Object.assign(document, { addEventListener: on, querySelectorAll: () => [video], fullscreenElement: null }) });
    context.window = context;
    vm.runInContext(script, context);
    assert.equal(vm.runInContext('typeof VireoVideo', context), 'undefined', 'the page never sees the bridge');
    vm.runInContext(script, context);
    return { sent, video, document, fire: (type) => listeners[type]({ target: video }) };
}
const play = (options, frames = 400) => { const p = page(options); p.fire('playing'); p.video.show(frames); return p; };

for (const fps of [24, 24000 / 1001, 25, 30, 60000 / 1001]) for (const round of [1e6, 1e3]) {
    const { sent } = play({ fps, round });
    assert.equal(sent.length, 1, 'one report');
    assert.ok(Math.abs(sent[0] / fps - 1) < 0.0005, `${fps} fps reported as ${sent[0]}`);
}
assert.ok(Math.abs(play({ skipEvery: 5 }).sent[0] / 24 - 1) < 0.0005, 'frames the TV did not show do not change the rate');
assert.ok(Math.abs(play({ seekAt: 40 }).sent[0] / 24 - 1) < 0.0005, 'nor does a jump');
assert.deepEqual(play({ duration: 30 }).sent, [], 'ads and clips are left alone');
assert.deepEqual(play({ width: 300 }).sent, [], 'and so are small videos');

let p = play({ width: 300 });
p.video.clientWidth = 1920;
p.fire('resize');
assert.equal(p.sent.length, 1, 'a player that grows to fullscreen is reported then');
assert.equal(p.video.asked, 97, 'without measuring it again');
p.fire('emptied'); p.fire('playing'); p.video.show(400);
assert.equal(p.sent.length, 2, 'another video in the same player is measured');
p = page(); p.fire('playing'); p.fire('playing'); p.video.paused = true; p.video.show(5); p.video.paused = false; p.fire('playing'); p.video.show(400);
assert.equal(p.sent.length, 1, 'a pause while measuring starts over');

// The browser only listens in fullscreen, so what is on screen is said when it starts.
p = play({});
p.document.fullscreenElement = p.video; p.fire('fullscreenchange');
assert.deepEqual(p.sent, ['24', '24'], 'entering fullscreen says the rate again');
p.document.fullscreenElement = null; p.fire('fullscreenchange');
assert.equal(p.sent.length, 2, 'leaving it says nothing');
const next = (duration) => { p.sent.length = 0; p.fire('emptied'); p.video.duration = duration; p.fire('playing'); p.video.show(400); };
next(20);
assert.deepEqual(p.sent, [], 'an ad in the same player leaves the screen as it is');
next(300);
assert.deepEqual(p.sent, ['0'], 'a clip after a film does not keep the rate of the film');
next(300);
assert.deepEqual(p.sent, [], 'and it is said once');

p = play({});
p.sent.length = 0;
p.video.playbackRate = 1.5; p.fire('ratechange');
p.video.playbackRate = 1; p.fire('ratechange');
assert.deepEqual(p.sent, ['0', '24'], 'a film played faster does not have its own rate; at normal speed it does again');
p = page(); p.video.playbackRate = 2; p.fire('playing'); p.video.show(400);
assert.deepEqual(p.sent, [], 'a film that starts faster changes nothing');
console.log('Video rate checks passed');
