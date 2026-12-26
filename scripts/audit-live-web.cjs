// Opens real pages in the installed app on a disposable, rooted emulator and prints what a person
// would see and wait for: one "@@J" JSON line and two "@@P" pictures (base64 chunks) per page.
// Usage: node audit-live-web.cjs <variant> <adblock on|off> <sites file>
const { execFileSync } = require('node:child_process');
const fs = require('node:fs');
const WebSocket = globalThis.WebSocket || require('ws');
const PACKAGE = 'com.reiniertutoriales.vireobrowsertv';
const [, , variant, blocking, sitesFile] = process.argv;
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const adb = (...args) => {
    try { return execFileSync('adb', args, { encoding: 'utf8', timeout: 40000, maxBuffer: 1 << 26 }); }
    catch (error) { return 'ERR ' + String(error.message).slice(0, 200); }
};
const shell = (command) => adb('shell', command);
const print = (value) => console.log('@@J ' + JSON.stringify({ variant, ...value }));
let shots = 0;
function shot(name) {
    try {
        const png = execFileSync('adb', ['exec-out', 'screencap', '-p'], { timeout: 40000, maxBuffer: 1 << 27 });
        fs.writeFileSync('shot.png', png);
        execFileSync('python3', ['-c', "from PIL import Image; Image.open('shot.png').convert('RGB').resize((960,540)).save('shot.jpg',quality=45)"]);
        const text = fs.readFileSync('shot.jpg').toString('base64');
        const id = `${variant}-${String(shots++).padStart(2, '0')}-${name}`;
        for (let i = 0; i < text.length; i += 8000) console.log(`@@P ${id} ${text.slice(i, i + 8000)}`);
    } catch (error) { print({ shotError: String(error.message).slice(0, 200) }); }
}
function pid() { return shell(`pidof ${PACKAGE}`).trim().split(' ')[0]; }
function memory() {
    const out = {};
    for (const line of shell('ps -A -o PID,RSS,NAME').split('\n')) {
        const [id, , name] = line.trim().split(/\s+/);
        if (!name || !(name.startsWith(PACKAGE) || name.includes('sandboxed_process'))) continue;
        const total = /TOTAL PSS:\s+(\d+)|TOTAL\s+(\d+)/.exec(shell(`dumpsys meminfo ${id}`));
        out[name.startsWith(PACKAGE) ? 'app' : 'page'] = total ? Math.round((total[1] || total[2]) / 1024) : -1;
    }
    return out;
}
async function connect() {
    adb('forward', '--remove-all');
    adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${pid()}`);
    const list = await (await fetch('http://127.0.0.1:9333/json/list')).json();
    const pages = list.filter((t) => t.type === 'page');
    const target = pages.find((t) => /"visible":true/.test(t.description) && /"attached":true/.test(t.description)) || pages[0];
    const socket = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((ok, bad) => { socket.onopen = ok; socket.onerror = bad; });
    let next = 1;
    const waiting = new Map(), listeners = [];
    socket.onmessage = (event) => {
        const message = JSON.parse(event.data);
        if (message.id) { waiting.get(message.id)?.(message); waiting.delete(message.id); }
        else for (const fn of listeners) fn(message);
    };
    const send = (method, params = {}) => new Promise((ok) => {
        const id = next++;
        const timer = setTimeout(() => { waiting.delete(id); ok({ error: 'timeout ' + method }); }, 15000);
        waiting.set(id, (m) => { clearTimeout(timer); ok(m.result || { error: JSON.stringify(m.error) }); });
        socket.send(JSON.stringify({ id, method, params }));
    });
    return { send, on: (fn) => listeners.push(fn), close: () => socket.close() };
}
// Runs in the page. Reads only; what it reports is a hint to check in the pictures.
const survey = () => {
    const adName = /(^|[-_\s])(ads?|adv|advert\w*|adslot|adunit|publi\w*|sponsor\w*|taboola\w*|outbrain\w*|gpt|dfp|banner)([-_\s\d]|$)/i;
    const adUrl = /doubleclick|googlesyndication|adservice|taboola|outbrain|amazon-adsystem|adnxs|criteo|pubmatic|rubicon|teads|smartadserver|adform|mgid|seedtag/i;
    const seen = (el) => { const r = el.getBoundingClientRect(), s = getComputedStyle(el); return r.width >= 80 && r.height >= 40 && s.visibility !== 'hidden' && s.opacity !== '0' ? r : null; };
    const nameOf = (el) => (el.tagName + '#' + el.id + '.' + (el.getAttribute('class') || '')).slice(0, 90);
    const adFrames = [], slots = [], covers = [];
    for (const f of document.querySelectorAll('iframe')) { const r = seen(f); if (r && (adUrl.test(f.src) || /google_ads|aswift/.test(f.id))) adFrames.push([nameOf(f), Math.round(r.width) + 'x' + Math.round(r.height), f.src.slice(0, 80)]); }
    for (const el of document.querySelectorAll('div[id],div[class],ins,aside,section[class]')) {
        if (slots.length > 25) break;
        if (!adName.test(el.id + ' ' + (el.getAttribute('class') || '')) || slots.some((s) => s.el.contains(el))) continue;
        const r = seen(el); if (r && r.height < 1500) slots.push({ el, r });
    }
    for (const el of document.querySelectorAll('body *')) {
        const s = getComputedStyle(el); if (s.position !== 'fixed') continue;
        const r = seen(el); if (r && r.width * r.height > innerWidth * innerHeight * 0.3 && !covers.some((c) => c.el.contains(el))) covers.push({ el, r });
    }
    const text = (document.body && document.body.innerText) || '';
    const walls = text.match(/[^\n]{0,80}(ad ?-?block|bloqueador|adblocker|disable your ad|desactiva\w* .{0,20}anuncios)[^\n]{0,80}/gi) || [];
    const nav = performance.getEntriesByType('navigation')[0] || {};
    const paint = performance.getEntriesByName('first-contentful-paint')[0];
    return {
        url: location.href.slice(0, 120), title: document.title.slice(0, 80), text: text.length, start: text.trim().slice(0, 120),
        height: document.documentElement.scrollHeight, view: innerWidth + 'x' + innerHeight, elements: document.querySelectorAll('*').length,
        locked: getComputedStyle(document.documentElement).overflowY === 'hidden' || (document.body && getComputedStyle(document.body).overflowY === 'hidden'),
        fcp: paint ? Math.round(paint.startTime) : null, dcl: Math.round(nav.domContentLoadedEventEnd || 0), load: Math.round(nav.loadEventEnd || 0),
        adFrames, slots: slots.map((s) => [nameOf(s.el), Math.round(s.r.width) + 'x' + Math.round(s.r.height), s.el.innerText.trim().slice(0, 60), s.el.querySelectorAll('iframe,img,video').length]),
        covers: covers.map((c) => [nameOf(c.el), Math.round(c.r.width) + 'x' + Math.round(c.r.height), c.el.innerText.trim().slice(0, 160)]).slice(0, 5), walls: walls.slice(0, 5)
    };
};
const frames = () => new Promise((ok) => {
    const times = []; let last = performance.now(); const end = last + 5000;
    const step = (now) => { times.push(now - last); last = now; if (now < end) requestAnimationFrame(step); else {
        times.shift(); const sorted = times.slice().sort((a, b) => a - b);
        ok({ frames: times.length, p50: Math.round(sorted[sorted.length >> 1]), p95: Math.round(sorted[Math.floor(sorted.length * 0.95)]), worst: Math.round(sorted.at(-1)), over50: times.filter((t) => t > 50).length, y: Math.round(scrollY) });
    } };
    requestAnimationFrame(step);
});
async function visit(site) {
    const cdp = await connect();
    const requests = new Map(), errors = [];
    cdp.on(({ method, params }) => {
        if (method === 'Network.requestWillBeSent') requests.set(params.requestId, { url: params.request.url, type: params.type, status: 0, bytes: 0 });
        const r = params && requests.get(params.requestId);
        if (r && method === 'Network.responseReceived') { r.status = params.response.status; r.ip = !!params.response.remoteIPAddress; }
        if (r && method === 'Network.loadingFinished') r.bytes = params.encodedDataLength;
        if (r && method === 'Network.loadingFailed') r.failed = params.errorText + (params.blockedReason ? ':' + params.blockedReason : '');
        if (method === 'Runtime.exceptionThrown') { const d = params.exceptionDetails; errors.push(((d.exception && d.exception.description) || d.text || '').slice(0, 220) + ' @' + (d.url || '').slice(0, 90)); }
        if (method === 'Page.javascriptDialogOpening') cdp.send('Page.handleJavaScriptDialog', { accept: false });
    });
    for (const domain of ['Network', 'Runtime', 'Page', 'Performance']) await cdp.send(domain + '.enable');
    await cdp.send('Page.navigate', { url: site });
    await sleep(18000);
    const run = async (fn) => { const r = await cdp.send('Runtime.evaluate', { expression: `(${fn})()`, awaitPromise: true, returnByValue: true }); return r.result ? r.result.value : { error: r.error || JSON.stringify(r).slice(0, 200) }; };
    const name = new URL(site).hostname.replace(/^www\./, '');
    shot(name + '-a');
    const metrics = Object.fromEntries(((await cdp.send('Performance.getMetrics')).metrics || []).map((m) => [m.name, m.value]));
    const scrolling = run(frames);
    const keys = 'input keyevent ' + Array(14).fill('DPAD_DOWN').join(' ');
    shell(keys);
    const scroll = await scrolling;
    await run(() => { window.scrollTo(0, innerHeight * 3); });
    await sleep(3500);
    const page = await run(survey);
    shot(name + '-b');
    const all = [...requests.values()].filter((r) => /^http/.test(r.url));
    const hosts = {};
    for (const r of all) { const h = new URL(r.url).hostname; const loaded = r.ip && !r.failed; const e = hosts[h] ||= [0, 0, 0]; e[loaded ? 0 : 1]++; if (loaded) e[2] += r.bytes; }
    print({
        site, page, scroll, memory: memory(), requests: all.length, loaded: all.filter((r) => r.ip && !r.failed).length,
        kb: Math.round(all.reduce((sum, r) => sum + r.bytes, 0) / 1024), script: Math.round(metrics.ScriptDuration * 1000), style: Math.round(metrics.RecalcStyleDuration * 1000),
        layout: Math.round(metrics.LayoutDuration * 1000), task: Math.round(metrics.TaskDuration * 1000), heap: Math.round(metrics.JSHeapUsedSize / 1048576),
        errors: [...new Set(errors)].slice(0, 12), hosts,
        unanswered: all.filter((r) => !r.ip).slice(0, 40).map((r) => [r.url.slice(0, 110), r.type, r.status, r.failed || ''])
    });
    cdp.close();
}
(async () => {
    const start = `am start -W -n ${PACKAGE}/.activity.main.MainActivity`;
    print({ step: 'first start', out: shell(start).replace(/\s+/g, ' ') });
    await sleep(15000);
    shot('primer-arranque');
    shell(`am force-stop ${PACKAGE}`);
    const dir = `/data/data/${PACKAGE}/shared_prefs`;
    const file = shell(`grep -l minimal_home_search_migrated ${dir}/*.xml`).trim().split('\n')[0];
    let xml = shell(`cat ${file}`);
    print({ step: 'prefs', file, xml: xml.slice(0, 1500) });
    for (const [key, value] of [['web_engine_debug', true], ['adblock_enabled', blocking === 'on']]) {
        xml = xml.replace(new RegExp(`\\s*<boolean name="${key}"[^>]*/>`), '').replace('</map>', `    <boolean name="${key}" value="${value}" />\n</map>`);
    }
    fs.writeFileSync('prefs.xml', xml);
    adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml');
    shell(`cat /data/local/tmp/prefs.xml > ${file}`);
    shell('logcat -c');
    print({ step: 'second start', out: shell(`${start} -d https://example.com/`).replace(/\s+/g, ' ') });
    // Same time for every variant: downloading and compiling the lists happens here.
    await sleep(100000);
    print({ step: 'lists', log: shell('logcat -d').split('\n').filter((l) => /adblock|filter list/i.test(l)).slice(0, 15), webview: shell('dumpsys webviewupdate').split('\n').slice(0, 3).join(' ') });
    for (const site of fs.readFileSync(sitesFile, 'utf8').split('\n').map((s) => s.trim()).filter((s) => s && !s.startsWith('#'))) {
        try { await visit(site); } catch (error) { print({ site, failure: String(error.message || error).slice(0, 200), pid: pid() }); if (!pid()) { shell(`${start} -d https://example.com/`); await sleep(15000); } }
    }
    print({ step: 'starts', cold: [1, 2, 3, 4, 5].map(() => { shell(`am force-stop ${PACKAGE}`); return /TotalTime: (\d+)/.exec(shell(start))?.[1]; }) });
    print({ step: 'crashes', log: shell('logcat -d -b crash').split('\n').slice(0, 60) });
    const mine = shell('logcat -d').split('\n').filter((l) => / [EW] /.test(l) && /vireo|chromium|StrictMode|Choreographer|ANR in/i.test(l) && !/console/i.test(l));
    print({ step: 'warnings', count: mine.length, log: [...new Set(mine.map((l) => l.slice(33, 230)))].slice(0, 60) });
    process.exit(0);
})();
