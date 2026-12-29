const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const { asset } = require('./injected-asset.cjs');
const template = asset('media_policy.js');

function page(config, host = 'www.youtube.com', prepare = () => {}) {
    const context = vm.createContext({assert, Promise, location: {hostname: host}});
    vm.runInContext(`
        window = globalThis;
        var listeners = {};
        var player = null;
        document = {
            addEventListener(name, fn) { listeners[name] = fn; },
            getElementById(id) { return id === 'movie_player' ? player : null; }
        };
        MediaSource = { isTypeSupported(type) { return true; } };
        HTMLMediaElement = function () {};
        HTMLMediaElement.prototype.canPlayType = function () { return 'probably'; };
        var nativeResult = {supported: true, smooth: false, powerEfficient: false};
        var nativeAnswer;
        MediaCapabilities = class { decodingInfo(c) {
            return nativeAnswer = Promise.resolve(nativeResult);
        } };
        navigator = { mediaCapabilities: new MediaCapabilities() };
        var nativeText = [MediaSource.isTypeSupported, HTMLMediaElement.prototype.canPlayType, MediaCapabilities.prototype.decodingInfo]
            .map((f) => Function.prototype.toString.call(f));
    `, context);
    prepare(context);
    vm.runInContext(template.replace('__VIREO_MEDIA_POLICY__', JSON.stringify(config)), context);
    return context;
}

(async () => {
    // Force H.264: VP9/VP8/AV1 and codec-less WebM video are rejected, H.264 and audio are not.
    let c = page({block: ['vp8', 'vp9', 'av1'], maxHeight: 0});
    vm.runInContext(`
        var ok = t => MediaSource.isTypeSupported(t);
        assert.deepEqual([MediaSource.isTypeSupported, HTMLMediaElement.prototype.canPlayType, MediaCapabilities.prototype.decodingInfo]
            .map((f) => Function.prototype.toString.call(f)), nativeText, 'Wrapped functions print as the original');
        assert.equal(Object.keys(navigator.mediaCapabilities).length, 0);
        assert.equal(ok('video/webm; codecs="vp9"'), false);
        assert.equal(ok('video/webm; codecs="vp09.00.51.08"'), false);
        assert.equal(ok('video/webm; codecs="vp8"'), false);
        assert.equal(ok('video/mp4; codecs="av01.0.05M.08"'), false);
        assert.equal(ok('video/webm'), false);
        assert.equal(ok('video/mp4; codecs="avc1.4d401f"'), true);
        assert.equal(ok('audio/webm; codecs="opus"'), true);
        assert.equal(ok('audio/mp4; codecs="mp4a.40.2"'), true);
        var media = new HTMLMediaElement();
        assert.equal(media.canPlayType('video/webm; codecs="vp9"'), '');
        assert.equal(media.canPlayType('video/mp4; codecs="avc1.42E01E"'), 'probably');
    `, c);
    let info = await vm.runInContext(`navigator.mediaCapabilities.decodingInfo({video: {contentType: 'video/webm; codecs="vp09.00.10.08"', width: 1280, height: 720}})`, c);
    assert.equal(info.supported, false);
    info = await vm.runInContext(`navigator.mediaCapabilities.decodingInfo({video: {contentType: 'video/mp4; codecs="avc1.4d401f"', width: 1280, height: 720}})`, c);
    assert.equal(info.supported, true);

    // Automatic mode on a device with hardware VP9 but no AV1: VP9 stays available.
    c = page({block: ['av1'], maxHeight: 0});
    vm.runInContext(`
        assert.equal(MediaSource.isTypeSupported('video/webm; codecs="vp9"'), true);
        assert.equal(MediaSource.isTypeSupported('video/mp4; codecs="av01.0.08M.08"'), false);
    `, c);

    // A TV with VP8 hardware but no VP9 must keep VP8 (and generic WebM) available.
    c = page({block: ['vp9', 'av1'], maxHeight: 0});
    vm.runInContext(`
        assert.equal(MediaSource.isTypeSupported('video/webm; codecs="vp8"'), true);
        assert.equal(MediaSource.isTypeSupported('video/webm; codecs="vp9"'), false);
        assert.equal(MediaSource.isTypeSupported('video/webm'), true);
    `, c);
    c = page({block: ['vp8'], maxHeight: 0});
    vm.runInContext(`
        assert.equal(MediaSource.isTypeSupported('video/webm; codecs="vp8"'), false);
        assert.equal(MediaSource.isTypeSupported('video/webm; codecs="vp9"'), true);
    `, c);

    // Quality cap: resolution probes above 720p fail, portrait videos are compared by area.
    c = page({block: [], maxHeight: 720});
    vm.runInContext(`
        assert.equal(MediaSource.isTypeSupported('video/mp4; codecs="avc1.640028"; width=1920; height=1080'), false);
        assert.equal(MediaSource.isTypeSupported('video/mp4; codecs="avc1.4d401f"; width=1280; height=720'), true);
        assert.equal(MediaSource.isTypeSupported('video/mp4; codecs="avc1.4d401f"; width=720; height=1280'), true);
        assert.equal(MediaSource.isTypeSupported('video/webm; codecs="vp9"'), true);
        var calls = [];
        player = {
            getAvailableQualityLevels() { return ['hd1080', 'hd720', 'large', 'medium', 'auto']; },
            getVideoData() { return {video_id: 'one'}; },
            setPlaybackQualityRange(a, b) { calls.push(a + '-' + b); },
            setPlaybackQuality(q) { calls.push(q); }
        };
        listeners.playing();
        listeners.loadedmetadata();
        assert.deepEqual(calls, ['hd720-hd720', 'hd720'], 'cap once per video');
        player.getVideoData = () => ({video_id: 'two'});
        listeners['yt-navigate-finish']();
        assert.equal(calls.length, 4);
    `, c);
    info = await vm.runInContext(`navigator.mediaCapabilities.decodingInfo({video: {contentType: 'video/mp4; codecs="avc1.640028"', width: 1920, height: 1080}})`, c);
    assert.equal(info.supported, false);

    // The YouTube player hook stays off other sites; a second injection is a no-op.
    c = page({block: [], maxHeight: 480}, 'example.com');
    vm.runInContext(`
        assert.equal(listeners.playing, undefined);
        var before = MediaSource.isTypeSupported;
    `, c);
    vm.runInContext(template.replace('__VIREO_MEDIA_POLICY__', JSON.stringify({block: ['vp9'], maxHeight: 0})), c);
    vm.runInContext(`assert.equal(MediaSource.isTypeSupported, before);`, c);

    // Automatic on a TV whose hardware decodes VP9 to 4K at 30 fps but 1080p at 60, without 10-bit,
    // and HEVC to 4K60 with 10-bit; AV1 has no hardware decoder and is blocked.
    c = page({block: ['av1'], maxHeight: 0, hw: {vp9: {h30: 2160, h60: 1080, t30: 1080, t60: 720},
        hevc: {h30: 2160, h60: 2160, t30: 2160, t60: 2160}}}, 'example.com');
    vm.runInContext(`
        var ok = t => MediaSource.isTypeSupported(t);
        assert.equal(ok('video/webm; codecs="vp09.00.51.08"; width=3840; height=2160; framerate=30'), true, '4K30 in hardware');
        assert.equal(ok('video/webm; codecs="vp09.00.51.08"; width=3840; height=2160; framerate=60'), false, '4K60 would be software');
        assert.equal(ok('video/webm; codecs="vp09.00.41.08"; width=1920; height=1080; framerate=60'), true);
        assert.equal(ok('video/webm; codecs="vp09.00.51.08"; width=2160; height=3840; framerate=30'), true, 'portrait 4K');
        assert.equal(ok('video/webm; codecs="vp09.02.51.10"; width=1920; height=1080'), true, '10-bit 1080p in hardware');
        assert.equal(ok('video/webm; codecs="vp09.02.51.10"; width=3840; height=2160'), false, '4K and 10-bit need one decoder');
        assert.equal(ok('video/webm; codecs="vp09.02.51.10"; width=1920; height=1080; framerate=60'), false, '10-bit 60fps limited to 720p');
        assert.equal(ok('video/webm; codecs="vp09.02.51.10"; width=1280; height=720; framerate=60'), true);
        assert.equal(ok('video/mp4; codecs="hvc1.2.4.L153.B0"; width=3840; height=2160; framerate=60'), true, 'HEVC Main 10 4K60');
        assert.equal(ok('video/mp4; codecs="avc1.640033"; width=3840; height=2160'), true, 'no AVC entry: WebView decides');
        assert.equal(ok('video/webm; codecs="vp9"'), true, 'no size: the codec alone is fine');
        var media = new HTMLMediaElement();
        assert.equal(media.canPlayType('video/webm; codecs="vp09.02.10.10"'), 'probably', '10-bit decoder exists');
        assert.equal(media.canPlayType('video/webm; codecs="vp09.00.10.08"'), 'probably');
    `, c);
    info = await vm.runInContext(`navigator.mediaCapabilities.decodingInfo({video: {contentType: 'video/webm; codecs="vp09.00.51.08"', width: 3840, height: 2160, framerate: 60}})`, c);
    assert.equal(info.supported, false);
    info = await vm.runInContext(`navigator.mediaCapabilities.decodingInfo({video: {contentType: 'video/webm; codecs="vp09.00.41.08"', width: 1920, height: 1080, framerate: 60}})`, c);
    assert.deepEqual([info.supported, info.smooth, info.powerEfficient], [true, false, false], 'hardware presence must not override the provider assessment');
    assert.equal(info, vm.runInContext('nativeResult', c), 'preserve the native result object');
    vm.runInContext(`
        var configuration = {video: {contentType: 'video/webm; codecs="vp09.00.41.08"',
            width: 1920, height: 1080, framerate: 60}};
        assert.equal(navigator.mediaCapabilities.decodingInfo(configuration), nativeAnswer,
            'eligible queries must return the native promise without another continuation');
        nativeResult = {supported: true, smooth: true, powerEfficient: true, keySystemAccess: {}};
    `, c);
    info = await vm.runInContext('navigator.mediaCapabilities.decodingInfo(configuration)', c);
    assert.equal(info, vm.runInContext('nativeResult', c), 'preserve positive assessments and DRM access');
    vm.runInContext('nativeResult = {supported: false, smooth: false, powerEfficient: false}', c);
    info = await vm.runInContext('navigator.mediaCapabilities.decodingInfo(configuration)', c);
    assert.equal(info.supported, false, 'a hardware entry cannot enable unsupported native configurations');
    vm.runInContext('nativeResult = {supported: true}', c);
    info = await vm.runInContext(`navigator.mediaCapabilities.decodingInfo({video: {contentType: 'video/mp4; codecs="avc1.640028"', width: 1920, height: 1080}})`, c);
    assert.equal(info.smooth, undefined, 'outside known hardware the WebView answer is untouched');

    // Players that never ask about sizes (video.js, hls.js before 1.5) read them from the HLS
    // playlist: it arrives without the streams the TV does not decode in hardware.
    const stream = (size, fps, codecs, uri) => `#EXT-X-STREAM-INF:BANDWIDTH=1000,RESOLUTION=${size}` +
        (fps ? `,FRAME-RATE=${fps}` : '') + (codecs ? `,CODECS="${codecs}"` : '') + `\r\n${uri}\r\n`;
    const head = '#EXTM3U\r\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="es",URI="audio.m3u8"\r\n';
    const hd30 = stream('1920x1080', '30.000', 'avc1.640028,mp4a.40.2', 'hd30.m3u8');
    const hd60 = stream('1920x1080', '59.940', 'avc1.64002a,mp4a.40.2', 'hd60.m3u8');
    const uhd = stream('3840x2160', '', '', 'uhd.m3u8');
    const sd = stream('640x360', '', 'avc1.4d401e', 'sd.m3u8');
    const av1 = stream('640x360', '30', 'av01.0.01M.08', 'av1.m3u8');
    const audioOnly = '#EXT-X-STREAM-INF:BANDWIDTH=64,CODECS="mp4a.40.2"\r\naudio-only.m3u8\r\n';
    const network = (context) => vm.runInContext(`
        body = '';
        XMLHttpRequest = class { get readyState() { return 4; } get response() { return body; } get responseText() { return body; } };
        Response = class { constructor(url, type) { this.url = url; this.headers = {get: () => type}; } text() { return Promise.resolve(body); } };
        nativeNetwork = [Object.getOwnPropertyDescriptor(XMLHttpRequest.prototype, 'response').get, Response.prototype.text].map(String);
    `, context);
    const limited = async (config, body, host = 'example.com') => {
        const context = page(config, host, network);
        context.body = body;
        const xhr = vm.runInContext('var x = new XMLHttpRequest(); [x.response, x.responseText, x.responseText]', context);
        const fetched = [await vm.runInContext(`new Response('https://cdn.example/master.m3u8?t=1', '').text()`, context),
            await vm.runInContext(`new Response('https://cdn.example/play', 'application/vnd.apple.mpegurl').text()`, context)];
        assert.equal(new Set([...xhr, ...fetched]).size, 1, 'XMLHttpRequest and fetch give the same playlist');
        assert.deepEqual([...vm.runInContext(`[Object.getOwnPropertyDescriptor(XMLHttpRequest.prototype, 'response').get, Response.prototype.text].map(String)`, context)],
            [...context.nativeNetwork], 'Wrapped network functions print as the original');
        return xhr[0];
    };
    const tv = {block: ['av1'], maxHeight: 0, hw: {avc: {h30: 1080, h60: 720, t30: 0, t60: 0}}};
    assert.equal(await limited(tv, head + sd + hd30 + hd60 + uhd + audioOnly), head + sd + hd30 + audioOnly, '1080p60 and 4K need another TV');
    assert.equal(await limited({...tv, maxHeight: 720}, head + sd + hd30 + hd60), head + sd, 'the chosen quality applies');
    assert.equal(await limited(tv, head + sd + hd30), head + sd + hd30, 'nothing above the limits: untouched');
    assert.equal(await limited(tv, head + uhd + hd60), head + hd60, 'the smallest stays when all are above');
    assert.equal(await limited(tv, head + av1 + hd60 + audioOnly), head + av1 + hd60 + audioOnly, 'a blocked codec or audio alone is not a video to play');
    assert.equal(await limited({block: ['av1'], maxHeight: 0}, head + hd60 + uhd), head + hd60 + uhd, '«Sin límite» keeps every stream');
    assert.equal(await limited(tv, '#EXTM3U\n#EXTINF:4,\nuhd-3840x2160.ts\n'), '#EXTM3U\n#EXTINF:4,\nuhd-3840x2160.ts\n', 'segments are never touched');
    assert.equal(await limited(tv, head + sd + uhd, 'm.youtube.com'), head + sd + uhd, 'YouTube is left to its own player');

    console.log('Media policy passed: VP9/VP8/AV1 rejection, audio kept, hardware-aware mode, hardware size/rate/10-bit limits, resolution cap, YouTube cap, HLS playlists, single injection');
})().catch(error => { console.error(error); process.exit(1); });
