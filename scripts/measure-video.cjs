// Plays video in the installed app on a disposable, rooted emulator and prints what a viewer notices:
// stops, dropped frames and the quality chosen. One "@@J" JSON line per playback.
// Usage: node measure-video.cjs <local|real> <name=apk>...   Blocker on and off alternate on one emulator.
const { execFile, execFileSync } = require('node:child_process');
const fs = require('node:fs'), http = require('node:http'), path = require('node:path');
const PACKAGE = 'com.reiniertutoriales.vireobrowsertv', PORT = 8099;
const START = `am start -W -n ${PACKAGE}/.activity.main.MainActivity`;
const [, , mode, ...apps] = process.argv;
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const adb = (...args) => {
    try { return execFileSync('adb', args, { encoding: 'utf8', timeout: 90000, maxBuffer: 1 << 26 }); }
    catch (error) { return 'ERR ' + String(error.message).slice(0, 200); }
};
const shell = (command) => adb('shell', command);
const print = (value) => console.log('@@J ' + JSON.stringify(value));
const pid = () => shell(`pidof ${PACKAGE}`).trim().split(' ')[0];

const TYPES = { '.m3u8': 'application/vnd.apple.mpegurl', '.js': 'text/javascript' };
const PLAYERS = {
    'hls.js 1.7': ['hls.js/dist/hls.min.js', "h=new Hls({abrEwmaDefaultEstimate:3e7,capLevelToPlayerSize:false});h.loadSource(src);h.attachMedia(v)"],
    'hls.js 1.4': ['hls14/dist/hls.min.js', "h=new Hls({abrEwmaDefaultEstimate:3e7,capLevelToPlayerSize:false});h.loadSource(src);h.attachMedia(v)"],
    'video.js 8': ['videojs8/dist/video.min.js', "v.className='video-js';h=videojs(v,{html5:{vhs:{overrideNative:true,bandwidth:3e7}}});h.src({src:src,type:'application/x-mpegURL'});h.muted(true);h.play()"],
};
// A page as busy as a live site: clock, progress bar, control classes and chat lines that change all the time.
const BUSY = `const side=document.createElement('div');side.style.cssText='position:absolute;right:0;top:0;width:25vw;height:100vh;overflow:hidden;color:#fff';document.body.append(side);
let n=0;setInterval(()=>{n++;bar.style.width=n%100+'%';clock.textContent=new Date().toISOString();v.parentNode.className='player state-'+n%7;
const line=document.createElement('div');line.className='chat-line user-'+n+' badge-'+n%50;line.innerHTML='<span class="name n'+n+'">user</span><span class="msg">message '+n+'</span>';side.prepend(line);if(side.children.length>150)side.lastChild.remove()},100);`;
// A server that sends in bursts: 20 s fast and then 70 s well below what the video needs.
const visits = {};
async function slowServer(url, response) {
    const [, , id, list, file] = url.pathname.split('/');
    const visit = visits[id] ??= { start: Date.now(), free: 0, bytes: 0 };
    const body = fs.readFileSync(path.join('streams', path.basename(list), path.basename(file))), video = /m4s|mp4/.test(file);
    response.writeHead(200, { 'content-type': video ? 'video/mp4' : TYPES['.m3u8'], 'cache-control': video ? 'max-age=600' : 'no-store', 'content-length': body.length });
    if (!video) return response.end(body);
    for (let i = 0; i < body.length && !response.destroyed; i += 8192) {
        const part = body.subarray(i, i + 8192), now = Date.now(), rate = ((now - visit.start) / 1000) % 90 < 20 ? 40e6 : 3e5;
        visit.free = Math.max(visit.free, now) + part.length * 8000 / rate; visit.bytes += part.length;
        response.write(part);
        const wait = visit.free - Date.now(); if (wait > 2) await sleep(wait);
    }
    response.end();
}
// Read from /proc without blocking this process, which is also the video server: `dumpsys meminfo` on the
// page's process never answered and stopped everything until its 90 s limit.
const later = (command) => new Promise((ok) => execFile('adb', ['shell', command], { encoding: 'utf8', timeout: 8000 }, (error, out) => ok(out || '')));
/** Processor ticks (hundredths of a second) spent so far by the app and by its page process. */
async function cpu() {
    const out = { app: 0, page: 0 }, lines = await later(`ps -A -o PID,NAME | grep -E '${PACKAGE}|sandboxed_process' | while read id name; do echo "$name $(cat /proc/$id/stat)"; done`);
    for (const line of lines.split('\n')) { const m = /^(\S+) .*\) \S (.*)/.exec(line.trim()); if (m) { const f = m[2].split(' '); out[m[1].startsWith(PACKAGE) && !m[1].includes('sandboxed') ? 'app' : 'page'] += +f[10] + +f[11]; } }
    return out;
}
async function memory() {
    const out = {}, lines = await later(`ps -A -o PID,NAME | grep -E '${PACKAGE}|sandboxed_process' | while read id name; do echo "$name $(grep '^Pss:' /proc/$id/smaps_rollup)"; done`);
    for (const line of lines.split('\n')) {
        const found = /^(\S+) Pss:\s+(\d+)/.exec(line.trim()); if (!found) continue;
        const kind = found[1].startsWith(PACKAGE) ? 'app' : 'page';
        out[kind] = (out[kind] || 0) + Math.round(found[2] / 1024);
    }
    return out;
}
http.createServer((request, response) => {
    const url = new URL(request.url, 'http://x');
    if (url.pathname.startsWith('/slow/')) return slowServer(url, response);
    if (url.pathname === '/beat') { print({ page: url.searchParams.get('n'), t: url.searchParams.get('t'), size: url.searchParams.get('size') }); return response.writeHead(204).end(); }
    // A site around its player: an address of its own, and decorations that never stop moving.
    if (url.pathname === '/site') return response.writeHead(200, { 'content-type': 'text/html' }).end(`<!doctype html><meta name=viewport content="width=device-width"><style>body{margin:0;background:#222}
@keyframes g{to{transform:rotate(360deg)}}@keyframes c{to{background:#f00}}.t{animation:g 2s linear infinite;width:80px;height:80px;background:#08f;display:inline-block}.p{animation:c 1s linear infinite alternate;width:80px;height:80px;display:inline-block}</style>
${url.searchParams.get('video') ? `<iframe id=f allow="autoplay; fullscreen" allowfullscreen style="border:0;width:70vw;height:70vh" src="http://localhost:${PORT}/play?player=hls.js%201.7&list=film"></iframe>` : '<p>quieta</p>'}
<div>${{ t: '<i class=t></i>'.repeat(4), p: '<i class=p></i>'.repeat(4) }[url.searchParams.get('move')] || ''}</div>${{ marco: `<iframe style="width:300px;height:100px" src="http://localhost:${PORT}/site?move=p"></iframe>`, waapi: '<div id=j style="width:80px;height:80px;background:#0f0"></div><script>j.animate([{transform:"none"},{transform:"translateX(200px)"}],{duration:1000,iterations:Infinity})</script>', before: '<style>.b::before{content:"";display:block;width:80px;height:80px;background:#0f0;animation:c 1s linear infinite alternate}</style><i class=b></i>' }[url.searchParams.get('move')] || ''}${url.searchParams.get('move') === 'js' ? '<div id=j style="width:80px;height:80px;background:#0f0"></div><script>let n=0;(function k(){j.style.transform="translateX("+(n++%200)+"px)";requestAnimationFrame(k)})()</script>' : ''}`);
    // As on the sites reported: the player lives in a frame of another address and shows a wheel while it waits.
    if (url.pathname === '/wrap') return response.writeHead(200, { 'content-type': 'text/html' }).end(`<!doctype html><body style="margin:0;background:#222"><iframe allow="autoplay" style="border:0;width:100vw;height:95vh" src="http://localhost:${PORT}/play${url.search}&wheel=1"></iframe>`);
    if (url.pathname === '/play') {
        const [library, run] = PLAYERS[url.searchParams.get('player')];
        return response.writeHead(200, { 'content-type': 'text/html', 'cache-control': 'no-store' }).end(`<!doctype html><meta name=viewport content="width=device-width"><body style="margin:0;background:#000">
<div><video id=v muted autoplay playsinline style="width:100vw;height:100vh"></video></div><div id=bar style="position:absolute;bottom:0;height:6px;background:red"></div><div id=clock style="position:absolute;bottom:9px;color:#fff"></div>
<script>window.S={waits:0};let h;const v=document.getElementById('v'),src='${url.searchParams.get('src') || '/s/' + url.searchParams.get('list') + '.m3u8'}';v.addEventListener('waiting',()=>S.waits++);${url.searchParams.get('beat') ? "let n=0;setInterval(()=>{const m=document.querySelector('video');fetch('/beat?n='+(n+=2)+'&t='+m.currentTime.toFixed(1)+'&size='+m.videoWidth)},2000)" : ''}</script>
${url.searchParams.get('wheel') ? `<style>@keyframes g{to{transform:rotate(360deg)}}#w{display:none;position:absolute;left:45vw;top:40vh;width:60px;height:60px;border:6px solid #fff;border-top-color:red;border-radius:50%;animation:g 1s linear infinite}</style><div id=w></div><script>for(const [e,d] of [['waiting','block'],['playing','none']])document.addEventListener(e,()=>w.style.display=d,true)</script>` : ''}<script src="/n/${library}"></script><script>${run};${url.searchParams.get('busy') ? BUSY : ''}</script>`);
    }
    const file = path.normalize(url.pathname.startsWith('/n/') ? 'node_modules/' + url.pathname.slice(3) : 'streams/' + url.pathname.slice(3));
    if (!/^(node_modules|streams)\//.test(file) || !fs.existsSync(file)) return response.writeHead(404).end();
    response.writeHead(200, { 'content-type': TYPES[path.extname(file)] || 'video/mp4', 'cache-control': 'max-age=600' });
    fs.createReadStream(file).pipe(response);
}).listen(PORT, '127.0.0.1');

async function connect() {
    for (let i = 0; ; i++) try { return await attach(); } catch (error) { if (i > 8) throw error; await sleep(4000); }
}
async function attach() {
    adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${pid()}`);
    const pages = (await (await fetch('http://127.0.0.1:9333/json/list')).json()).filter((t) => t.type === 'page');
    const target = pages.find((t) => /"visible":true/.test(t.description) && /"attached":true/.test(t.description)) || pages[0];
    const socket = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((ok, bad) => { socket.onopen = ok; socket.onerror = bad; });
    let next = 1; const waiting = new Map();
    socket.onmessage = (event) => { const m = JSON.parse(event.data); if (m.id) { waiting.get(m.id)?.(m); waiting.delete(m.id); } };
    const send = (method, params = {}) => new Promise((ok) => {
        const id = next++, timer = setTimeout(() => ok({ error: 'timeout ' + method }), 15000);
        waiting.set(id, (m) => { clearTimeout(timer); ok(m.result || { error: JSON.stringify(m.error) }); });
        socket.send(JSON.stringify({ id, method, params }));
    });
    return { send, close: () => socket.close(), eval: async (expression) => { const r = await send('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true, userGesture: true }); return r.result ? r.result.value : { error: JSON.stringify(r).slice(0, 200) }; } };
}
const SAMPLE = `(() => { const v = [...document.querySelectorAll('video')].sort((a, b) => b.videoWidth * b.clientWidth - a.videoWidth * a.clientWidth)[0]; if (!v) return null;
    const q = v.getVideoPlaybackQuality(), b = v.buffered; let ahead = 0; for (let i = 0; i < b.length; i++) if (b.start(i) <= v.currentTime + .1 && b.end(i) > v.currentTime) ahead = b.end(i) - v.currentTime;
    if (!v.dataset.w) { v.dataset.w = '0'; v.addEventListener('waiting', () => v.dataset.w = +v.dataset.w + 1); }
    return { t: v.currentTime, now: performance.now(), total: q.totalVideoFrames, dropped: q.droppedVideoFrames, size: v.videoWidth + 'x' + v.videoHeight, ahead: Math.round(ahead), paused: v.paused, waits: +v.dataset.w }; })()`;
async function play(url, seconds, warm, row) {
    try {
        const cdp = await connect();
        await cdp.send('Performance.enable');
        await cdp.send('Page.navigate', { url });
        await sleep(warm);
        if (mode === 'real') await cdp.eval("document.querySelectorAll('video').forEach((v) => { v.muted = true; v.play().catch(() => {}); })");
        const task = async () => Object.fromEntries(((await cdp.send('Performance.getMetrics')).metrics || []).map((m) => [m.name, m.value]));
        const m0 = await task(), first = await cdp.eval(SAMPLE);
        shell(`dumpsys gfxinfo ${PACKAGE} reset`);
        await sleep(seconds * 1000);
        const last = await cdp.eval(SAMPLE), m1 = await task(), gfx = shell(`dumpsys gfxinfo ${PACKAGE}`);
        const pick = (re) => Number(re.exec(gfx)?.[1]);
        if (!first || !last || first.error || last.error) print({ ...row, novideo: true, page: await cdp.eval("document.title.slice(0,60)+' | '+document.body.innerText.slice(0,120)") });
        else print({ ...row, size: last.size, frames: last.total - first.total, dropped: last.dropped - first.dropped, waits: last.waits - first.waits,
            stoppedMs: Math.round((last.now - first.now) - (last.t - first.t) * 1000), ahead: last.ahead, paused: last.paused,
            script: Math.round((m1.ScriptDuration - m0.ScriptDuration) * 1000), style: Math.round((m1.RecalcStyleDuration - m0.RecalcStyleDuration) * 1000), task: Math.round((m1.TaskDuration - m0.TaskDuration) * 1000),
            appFrames: pick(/Total frames rendered: (\d+)/), appP50: pick(/50th percentile: (\d+)/), appP95: pick(/95th percentile: (\d+)/) });
        await cdp.send('Page.navigate', { url: 'about:blank' });
        cdp.close();
    } catch (error) { print({ ...row, failure: String(error).slice(0, 150) }); if (!pid()) { shell(START); await sleep(10000); } }
}
async function configure(on, height = 0) {
    shell(`am force-stop ${PACKAGE}`); await sleep(1000);
    const dir = `/data/data/${PACKAGE}/shared_prefs/`;
    const file = dir + shell(`cd ${dir} && grep -l minimal_home_search_migrated *.xml`).trim().split('\n')[0];
    // Element by element: the app only rewrites the file, one per line, when it changes something.
    const xml = shell(`cat ${file}`).replace(/<(boolean|int) name="(web_engine_debug|adblock_enabled|video_max_height)"[^>]*\/>/g, '')
        .replace('</map>', `<boolean name="web_engine_debug" value="true" /><boolean name="adblock_enabled" value="${on}" /><int name="video_max_height" value="${height}" /></map>`);
    fs.writeFileSync('prefs.xml', xml); adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml'); shell(`cat /data/local/tmp/prefs.xml > ${file}`);
    shell(START); await sleep(9000);
    const kept = shell(`cat ${file}`), value = (key) => new RegExp(`name="${key}" value="([^"]*)"`).exec(kept)?.[1];
    if (value('adblock_enabled') !== String(on) || value('video_max_height') !== String(height)) print({ failure: 'ajustes no aplicados', on, height, kept: kept.slice(-600) });
    print({ applied: { blocker: value('adblock_enabled'), height: value('video_max_height') } });
}
const local = (player, list, busy) => `http://127.0.0.1:${PORT}/play?player=${encodeURIComponent(player)}&list=${list}${busy ? '&busy=1' : ''}`;
// Real servers: the runner's incoming traffic is limited, the server and its headers are untouched.
const network = (kbps) => { try {
    execFileSync('sh', ['-c', `d=$(ip route show default | awk '{print $5; exit}'); sudo tc qdisc del dev $d ingress 2>/dev/null; ${kbps ? `sudo tc qdisc add dev $d handle ffff: ingress && sudo tc filter add dev $d parent ffff: protocol ip u32 match u32 0 0 police rate ${kbps}kbit burst 64k drop flowid :1` : 'true'}`]);
} catch (error) { print({ failure: 'red sin limitar ' + String(error).slice(0, 150) }); } };
/** The media playlist closest to a height, so that both apps play the same quality. */
async function variant(master, height) {
    const lines = (await (await fetch(master)).text()).split('\n').map((l) => l.trim()), found = [];
    lines.forEach((line, i) => { const size = /^#EXT-X-STREAM-INF.*RESOLUTION=\d+x(\d+)/.exec(line); if (size) found.push([Math.abs(size[1] - height), new URL(lines[i + 1], master).href]); });
    return found.sort((a, b) => a[0] - b[0])[0]?.[1] || master;
}
async function slow(list) {
    let id = 0; const real = list[0] === 'r';
    for (let round = 0; round < 2; round++) for (const app of round % 2 ? [...apps].reverse() : apps) {
        const [name, apk] = app.split('=');
        shell(`pm uninstall ${PACKAGE}`); adb('install', '-g', apk); shell(START); await sleep(45000); await configure(true);
        for (const master of real ? fs.readFileSync('scripts/real-streams.txt', 'utf8').split('\n').filter(Boolean) : ['']) for (const player of ['video.js 8', 'hls.js 1.7']) try {
            const visit = `v${id++}`, src = real ? await variant(master, +list.slice(1)) : `/slow/${visit}/${list}/master.m3u8`, cdp = await connect();
            await cdp.send('Page.navigate', { url: `http://127.0.0.1:${PORT}/play?player=${encodeURIComponent(player)}&src=${encodeURIComponent(src)}` });
            const cpu0 = await cpu(), begin = Date.now(); let limited = false; let deepest = 0, peak = { page: 0, app: 0 }, last, samples = 0, widest = 0, start = 0, stops = 0, stopped = 0, first = 0;
            while (Date.now() - begin < 92000) {
                if (real && !limited && Date.now() - begin > 20000) { network(300); limited = true; }
                await sleep(1000); const s = await cdp.eval(SAMPLE); if (!s || s.error) continue;
                deepest = Math.max(deepest, s.ahead); samples++; start ||= s.now; if (last) widest = Math.max(widest, s.now - last.now);
                if (s.t > 0.2 && !first) first = Date.now() - begin;
                if (last && last.t > 0.2 && s.t - last.t < (s.now - last.now) / 2000) { stopped += (s.now - last.now) / 1000 - (s.t - last.t); if (!last.stuck) stops++; s.stuck = true; }
                last = s;
                if (samples % 15 === 0) { const m = await memory(); peak = { page: Math.max(peak.page, m.page || 0), app: Math.max(peak.app, m.app || 0) }; }
            }
            if (real) network(0);
            const cpu1 = await cpu(), used = (Date.now() - begin) / 1000;
            print({ test: 'lenta', cpu: { app: +((cpu1.app - cpu0.app) / used).toFixed(1), page: +((cpu1.page - cpu0.page) / used).toFixed(1) }, src, valid: samples > 60 && widest < 6000, samples, widestMs: Math.round(widest), watchedS: Math.round((last?.now - start) / 1000), list, name, round, player, played: Math.round(last?.t || 0), stops, stoppedS: Math.round(stopped), startMs: first, size: last?.size, dropped: last?.dropped, bufferS: deepest, mb: +((visits[visit]?.bytes || 0) / 1e6).toFixed(1), peak, cacheMb: shell(`find /data/data/${PACKAGE} -type d -name 'HTTP Cache' -exec du -sm {} +`).trim().split(/\s/)[0] });
            await cdp.send('Page.navigate', { url: 'about:blank' }); cdp.close(); await sleep(1500);
        } catch (error) { if (real) network(0); print({ test: 'lenta', name, player, failure: String(error).slice(0, 150) }); }
    }
    process.exit(0);
}
(async () => {
    adb('reverse', `tcp:${PORT}`, `tcp:${PORT}`);
    print({ codecs: shell('dumpsys media.player | grep -iE "^ *Decoder|hardware-accelerated|c2.goldfish" | head -20').slice(0, 900), webview: /Current WebView package.*/.exec(shell('dumpsys webviewupdate'))?.[0] });
    if (mode === 'diag') {
        const [name, apk] = apps.at(-1).split('=');
        shell(`pm uninstall ${PACKAGE}`); adb('install', '-g', apk); shell(START); await sleep(20000);
        await configure(true, 720);
        print({ prefs: shell(`grep -rl video_max_height /data/data/${PACKAGE}/shared_prefs; grep -rh video_max_height /data/data/${PACKAGE}/shared_prefs`) });
        for (const player of ['hls.js 1.4', 'hls.js 1.7']) {
            const cdp = await connect();
            await cdp.send('Page.navigate', { url: local(player, 'master') }); await sleep(8000);
            print({ name, player, result: await cdp.eval(`(async () => { const get = () => new Promise((ok) => { const x = new XMLHttpRequest(); x.open('GET', '/s/master.m3u8'); x.onload = () => ok(x.responseText); x.send(); });
                const d = Object.getOwnPropertyDescriptor(XMLHttpRequest.prototype, 'responseText'); const text = await get();
                return { agent: navigator.userAgent, text, fetched: await (await fetch('/s/master.m3u8')).text(), size1080: MediaSource.isTypeSupported('video/mp4; codecs="avc1.42c01f"; width=1920; height=1080'), vp8: MediaSource.isTypeSupported('video/webm; codecs="vp8"'),
                    getter: String(d.get), levels: h.levels && h.levels.map((l) => l.width + 'x' + l.height + ' ' + (l.url[0] || l.url)), playing: v.videoWidth + 'x' + v.videoHeight }; })()`) });
            cdp.close();
        }
        process.exit(0);
    }
    if (mode === 'frecuencia') {
        const [name, apk] = apps.at(-1).split('=');
        shell(`pm uninstall ${PACKAGE}`); print({ install: adb('install', '-g', apk).trim().slice(-60) }); shell(START); await sleep(45000); await configure(true);
        const cdp = await connect(); let from = 0;
        const said = () => { const all = [...adb('logcat', '-d', '-s', 'WebViewPageEngine:I').matchAll(/Video in fullscreen: (\S+)/g)].map((m) => m[1]), now = all.slice(from); from = all.length; return now; };
        const step = async (label, expression, wait) => { const value = expression ? await cdp.eval(expression) : null; await sleep(wait); print({ test: 'frecuencia', name, label, value: value ?? undefined, said: said(),
            state: await cdp.eval("[document.hidden, !!document.fullscreenElement, v.duration, v.playbackRate, v.currentTime.toFixed(1), v.paused].join(' ')") }); };
        const enter = "v.requestFullscreen().then(() => 'dentro', (e) => String(e))";
        await cdp.send('Page.navigate', { url: local('hls.js 1.7', 'long') }); await sleep(20000);
        await step('ventana', '', 1000);
        await step('entra en pantalla completa', enter, 5000);
        await step('a 1,5x', 'v.playbackRate = 1.5', 3000);
        await step('a 1x', 'v.playbackRate = 1', 3000);
        await step('sale', "document.exitFullscreen().then(() => 'fuera')", 3000);
        await step('entra otra vez', enter, 4000);
        await step('video corto en el mismo reproductor', "h.loadSource('/s/clip.m3u8'); v.play().then(() => 'ok', String)", 9000);
        await step('sale con el corto', "document.exitFullscreen().then(() => 'fuera')", 3000);
        await step('entra con el corto', enter, 5000);
        await step('vuelve la pelicula', "h.loadSource('/s/long.m3u8'); v.play().then(() => 'ok', String)", 15000);
        await step('sale', "document.exitFullscreen().then(() => 'fuera')", 3000);
        shell('input keyevent HOME'); await step('en segundo plano', '', 4000);
        process.exit(0);
    }
    if (mode === 'redibujo') {
        // What redraws the window and what it costs: ticks of each process and of the app's busiest threads.
        const ticks = () => {
            const out = shell(`for p in $(ps -A -o PID,NAME | grep -E '${PACKAGE}|sandboxed_process' | awk '{print $1}'); do echo "P $(cat /proc/$p/stat)"; done; for t in /proc/$(pidof ${PACKAGE})/task/*; do echo "T $(cat $t/stat)"; done`);
            const all = {};
            for (const line of out.split('\n')) { const m = /^(\w) (\d+) \((.*)\) \S (.*)/.exec(line.trim()); if (!m) continue; const rest = m[4].split(' '); all[m[1] + ' ' + m[3] + ' ' + m[2]] = +rest[10] + +rest[11]; }
            return all;
        };
        const drawn = () => Number(/Total frames rendered: (\d+)/.exec(shell(`dumpsys gfxinfo ${PACKAGE}`))?.[1]);
        const HIDE = "(() => { const s = document.createElement('style'); s.textContent = 'html{visibility:hidden!important}:fullscreen{visibility:visible!important}'; document.head.append(s); })()";
        for (const app of [...apps, ...[...apps].reverse()]) {
            const [name, apk] = app.split('=');
            shell(`pm uninstall ${PACKAGE}`); adb('install', '-g', apk); shell(START); await sleep(45000); await configure(true);
            for (const [label, query, full, pause] of [['solo video', '', 1, 0], ['giro', 't', 1, 0], ['js', 'js', 1, 0]].map(([l, q, ...r]) => [l, 'video=1&move=' + q, ...r])) try {
                const cdp = await connect(); await cdp.send('Page.navigate', { url: `http://127.0.0.1:${PORT}/site?${query}` }); await sleep(7000);
                
                const state = full ? await cdp.eval("document.getElementById('f').requestFullscreen().then(() => 'dentro', (e) => String(e))") : '';
                if (pause) await cdp.eval(HIDE);
                await sleep(8000); // The pointer hides after five seconds.
                const f0 = drawn(), t0 = ticks(), at = Date.now(); await sleep(12000);
                const f1 = drawn(), t1 = ticks(), s = (Date.now() - at) / 1000;
                const cost = Object.entries(t1).map(([k, v]) => [k, Math.round((v - (t0[k] ?? v)) / s)]).sort((a, b) => b[1] - a[1]);
                print({ test: 'redibujo', name, label, state, still: full ? await cdp.eval('document.fullscreenElement && getComputedStyle(document.fullscreenElement).visibility') : undefined, fps: +((f1 - f0) / s).toFixed(1), process: cost.filter(([k]) => k[0] === 'P'), threads: cost.filter(([k]) => k[0] === 'T').slice(0, 6) });
                if (full) await cdp.eval('document.exitFullscreen()');
                await cdp.send('Page.navigate', { url: 'about:blank' }); cdp.close(); await sleep(1000);
            } catch (error) { print({ test: 'redibujo', name, label, failure: String(error).slice(0, 150) }); }
        }
        process.exit(0);
    }
    if (mode === 'sonda') {
        // The probe the owner runs on the TV, without root, against what the page itself reports.
        const [, apk] = apps[0].split('=');
        print({ install: adb('install', '-g', apk).trim().slice(-60) }); shell(START); await sleep(45000); await configure(true);
        adb('reverse', `tcp:${PORT}`, `tcp:${PORT}`);
        adb('push', 'scripts/medir-video.sh', '/data/local/tmp/medir-video.sh');
        shell(`am start -a android.intent.action.VIEW -d 'http://127.0.0.1:${PORT}/wrap?beat=1&player=video.js%208&src=/slow/sonda/t10/master.m3u8' ${PACKAGE}`);
        await sleep(6000);
        const run = (file, args) => new Promise((ok) => execFile(file, args, { encoding: 'utf8', timeout: 200000 }, (error, out, bad) => ok(out + bad + (error || ''))));
        const [window, player] = await Promise.all([run('adb', ['shell', 'sh /data/local/tmp/medir-video.sh 88']), run('python3', ['scripts/medir-reproductor.py', '88'])]);
        print({ probe: window }); print({ probe: player });
        print({ layers: await later('dumpsys SurfaceFlinger --list'), user: await later('id') });
        process.exit(0);
    }
    if (/^[tr]\d/.test(mode)) return slow(mode);
    for (const app of apps) {
        const [name, apk] = app.split('=');
        shell(`pm uninstall ${PACKAGE}`); print({ name, install: adb('install', '-g', apk).trim().slice(-60) });
        shell(START); await sleep(75000); // The lists download and compile here.
        if (mode === 'local') {
            for (const height of [0, 720]) {
                await configure(true, height);
                for (const player of Object.keys(PLAYERS)) for (const round of [0, 1]) await play(local(player, 'master'), 10, 9000, { test: 'calidad', name, height, player, round });
            }
            for (let round = 0; round < 2; round++) for (const on of round % 2 ? [false, true] : [true, false]) {
                await configure(on);
                const probe = await connect(); await probe.send('Page.navigate', { url: `http://127.0.0.1:${PORT}/play?player=hls.js%201.7&list=steady` }); await sleep(4000);
                print({ blocker: on, adRequest: await probe.eval("fetch('https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js', {mode: 'no-cors'}).then((r) => r.type, (e) => e.message)"), adBox: await probe.eval("(async () => { const d = document.createElement('div'); d.className = 'ad-banner'; d.innerHTML = '<p>x</p>'; document.body.append(d); await new Promise((ok) => setTimeout(ok, 1500)); return getComputedStyle(d).display; })()") }); probe.close();
                for (const busy of [false, true]) await play(local('hls.js 1.7', 'steady', busy), 20, 8000, { test: 'fluidez', name, blocker: on, busy, round });
            }
        } else for (let round = 0; round < 2; round++) for (const on of round % 2 ? [false, true] : [true, false]) {
            await configure(on);
            for (const url of fs.readFileSync('scripts/video-sites.txt', 'utf8').split('\n').filter(Boolean)) await play(url, 20, 14000, { test: 'web', name, blocker: on, round, url });
        }
    }
    process.exit(0);
})();
