const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const listeners = {};
let items = [];
const sandbox = {isFinite, document: {
    addEventListener: (name, fn) => { listeners['document:' + name] = fn; },
    querySelectorAll: () => items,
    querySelector: type => items.find(m => m.tag === type) || null,
}, addEventListener: (name, fn) => { listeners[name] = fn; }};
sandbox.window = sandbox;
vm.createContext(sandbox);
const compact = s => s.split(/\r?\n/).map(l => l.trim()).filter(l => l.length > 0 && !l.startsWith('//')).join('\n');
const source = compact(fs.readFileSync('app/src/main/assets/generic_injects.js', 'utf8'));
vm.runInContext(source, sandbox);
const ranges = values => ({length: values.length, start: i => values[i][0], end: i => values[i][1]});
const media = (overrides = {}) => ({tag: 'video', currentTime: 0, paused: false, ended: false,
    readyState: 1, seekable: ranges([[0, 120]]), plays: 0, pauses: 0,
    play() { this.plays++; return Promise.resolve(); },
    pause() { this.pauses++; this.paused = true; }, ...overrides});
(async () => {
    const buffering = media(); items = [buffering];
    sandbox.vireoBrowserTVPlay();
    assert.equal(buffering.plays, 0, 'dedicated play must not restart an already playing video');
    sandbox.vireoBrowserTVPause();
    assert.equal(buffering.pauses, 1);
    sandbox.vireoBrowserTVPause();
    assert.equal(buffering.pauses, 1, 'dedicated pause must not pause an already paused video');
    sandbox.vireoBrowserTVPlay();
    assert.equal(buffering.plays, 1);
    buffering.paused = false; buffering.plays = 0; buffering.pauses = 0;
    sandbox.vireoBrowserTVTogglePlayback();
    assert.equal(buffering.pauses, 1); assert.equal(buffering.plays, 0);
    const rejected = media({paused: true, play() { this.plays++; return Promise.reject(new Error('blocked')); }});
    items = [rejected]; sandbox.vireoBrowserTVTogglePlayback();
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(rejected.plays, 1);
    const active = media({currentTime: 105, seekable: ranges([[100, 110]])});
    const inactive = media({paused: true}); items = [inactive, active];
    sandbox.vireoBrowserTVRewind(); assert.equal(active.currentTime, 100); assert.equal(inactive.currentTime, 0);
    sandbox.vireoBrowserTVFastForward(); assert.equal(active.currentTime, 109.95);
    sandbox.vireoBrowserTVStopPlayback(); assert.equal(active.currentTime, 100); assert.equal(active.pauses, 1);
    const live = media({currentTime: 80, seekable: ranges([])}); items = [live];
    sandbox.vireoBrowserTVFastForward(); sandbox.vireoBrowserTVRewind();
    assert.equal(live.currentTime, 80);
    const gaps = media({seekable: ranges([[0, 10], [30, 40]])});
    sandbox.vireoBrowserTVSeek(gaps, 25); assert.equal(gaps.currentTime, 30);
    sandbox.vireoBrowserTVSeek(gaps, NaN); assert.equal(gaps.currentTime, 30);
    const dynamic = media({seekable: {length: 1, start() { throw Error('window moved'); }}});
    sandbox.vireoBrowserTVSeek(dynamic, 10); assert.equal(dynamic.currentTime, 0);
    const preview = media({getBoundingClientRect() { return {width: 160, height: 90}; }});
    const main = media({getBoundingClientRect() { return {width: 1280, height: 720}; }});
    const backgroundAudio = media({tag: 'audio'});
    items = [backgroundAudio, preview, main];
    sandbox.vireoBrowserTVTogglePlayback();
    assert.equal(main.pauses, 1); assert.equal(preview.pauses, 0); assert.equal(backgroundAudio.pauses, 0);
    const fullscreen = media();
    sandbox.document.fullscreenElement = fullscreen;
    fullscreen.matches = selector => selector === 'video, audio';
    sandbox.vireoBrowserTVTogglePlayback(); assert.equal(fullscreen.pauses, 1);
    delete sandbox.document.fullscreenElement;
    const hidden = media({getBoundingClientRect() { return {width: 0, height: 0}; }});
    items = [hidden, backgroundAudio];
    sandbox.vireoBrowserTVTogglePlayback(); assert.equal(backgroundAudio.pauses, 1); assert.equal(hidden.pauses, 0);
    const audioOnly = media({tag: 'audio', getBoundingClientRect() { return {width: 0, height: 0}; }});
    items = [hidden, audioOnly];
    sandbox.vireoBrowserTVTogglePlayback();
    assert.equal(audioOnly.pauses, 1, 'audio without a visual box remains controllable');
    sandbox.innerWidth = 1280; sandbox.innerHeight = 720;
    const offscreen = media({getBoundingClientRect() {
        return {left: 0, top: 800, right: 1920, bottom: 1880, width: 1920, height: 1080};
    }});
    const visible = media({getBoundingClientRect() {
        return {left: 0, top: 0, right: 640, bottom: 360, width: 640, height: 360};
    }});
    items = [offscreen, visible, audioOnly];
    sandbox.vireoBrowserTVTogglePlayback();
    assert.equal(visible.pauses, 1, 'an offscreen video cannot steal the visible player commands');
    assert.equal(offscreen.pauses, 0);
    const clipped = media({getBoundingClientRect() {
        return {left: 0, top: 719, right: 1920, bottom: 1799, width: 1920, height: 1080};
    }});
    const inView = media({getBoundingClientRect() {
        return {left: 0, top: 0, right: 640, bottom: 360, width: 640, height: 360};
    }});
    items = [clipped, inView];
    sandbox.vireoBrowserTVTogglePlayback();
    assert.equal(inView.pauses, 1, 'rank by visible area rather than the full offscreen box');
    assert.equal(clipped.pauses, 0);
    sandbox.document.fullscreenElement = offscreen;
    offscreen.matches = selector => selector === 'video, audio';
    sandbox.vireoBrowserTVTogglePlayback();
    assert.equal(offscreen.pauses, 1, 'fullscreen retains priority independently of viewport coordinates');
    delete sandbox.document.fullscreenElement;
    delete sandbox.innerWidth; delete sandbox.innerHeight;
    const progressive = media({duration: 120, currentTime: 50, seekable: ranges([])});
    items = [progressive];
    sandbox.vireoBrowserTVFastForward(); assert.equal(progressive.currentTime, 60);
    sandbox.vireoBrowserTVSeek(progressive, 300); assert.equal(progressive.currentTime, 120);
    const unseekableLive = media({duration: Infinity, currentTime: 50, seekable: ranges([])});
    items = [unseekableLive];
    sandbox.vireoBrowserTVFastForward(); assert.equal(unseekableLive.currentTime, 50);
    const links = ['ESPN', 'OP2', 'OP3', 'Disney+'].map((name, i) => ({href: 'https://example.com/' + i}));
    const script = fs.readFileSync('app/src/main/java/com/reiniertutoriales/vireobrowsertv/webengine/webview/PageScripts.kt', 'utf8').split('"""')[1];
    links.forEach(link => {
        const child = {isConnected: true, closest: selector => { assert.equal(selector, 'a[href]'); return link; }};
        listeners.mousedown({isTrusted: true, target: child, clientX: 12, clientY: 34});
        assert.equal(vm.runInContext(script, sandbox), link.href);
    });
    const tracked = sandbox.VIREOBROWSERTV_activeElement;
    listeners.mousedown({isTrusted: false, target: {}});
    assert.equal(sandbox.VIREOBROWSERTV_activeElement, tracked);
    listeners.touchstart({isTrusted: true, target: {isConnected: false}, touches: [{clientX: 1, clientY: 2}]});
    assert.equal(vm.runInContext(script, sandbox), null);
    assert.deepEqual(Object.keys(sandbox).filter(name => /vireo/i.test(name)), [],
        'Page scripts listing window keys must not find the browser');
    const cast = fs.readFileSync('app/src/main/java/com/reiniertutoriales/vireobrowsertv/activity/main/cast/YouTubeCastController.kt', 'utf8');
    const observe = [...cast.split('OBSERVE_SCRIPT =')[1].split('/**')[0].matchAll(/"(.*)"/g)].map(m => m[1]).join('');
    const watched = volume => JSON.parse(vm.runInNewContext(observe, {URL, location: {href: 'https://www.youtube.com/watch?v=a'},
        document: {querySelector: () => ({currentTime: 1, duration: 2, paused: false, volume, muted: false})}}));
    assert.equal(watched(0).vol, 0, 'A cast silenced from the phone must not be reported at full volume');
    assert.equal(watched(0.5).vol, 50);
    const ownContent = fs.readFileSync('app/src/main/java/com/reiniertutoriales/vireobrowsertv/webengine/webview/PageScripts.kt', 'utf8')
        .split('OWN_CONTENT_SCRIPT = """')[1].split('"""')[0];
    const holds = ({text = '', control = null, frames = []} = {}) => vm.runInNewContext(ownContent, {URL, self: {origin: 'https://site.test'},
        document: {body: {innerText: text, querySelector: () => control, querySelectorAll: () => frames}}});
    assert.equal(holds(), false, 'A blank window is a popunder');
    assert.equal(holds({text: 'Receipt'}), true);
    assert.equal(holds({frames: [{src: 'https://ads.test/x'}]}), false, 'Only a foreign frame is an ad window');
    assert.equal(holds({frames: [{src: 'https://site.test/print'}]}), true);
    const oldMouseListener = listeners.mousedown;
    vm.runInContext(source, sandbox); assert.equal(listeners.mousedown, oldMouseListener);
    console.log('WebView controls passed: buffering pause, rejected play, live/DVR/gap seeks, nested links, trusted input and reinjection');
})().catch(e => { console.error(e); process.exitCode = 1; });
