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
        const kind = name.startsWith(PACKAGE) ? 'app' : 'page';
        out[kind] = (out[kind] || 0) + (total ? Math.round((total[1] || total[2]) / 1024) : 0); // Several sandboxed processes can be alive.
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
// The checks that anti-adblock scripts make, run on a neutral page. Each entry that is not "ok" gives us away.
const detect = async () => {
    const out = {}, wait = (ms) => new Promise((ok) => setTimeout(ok, ms));
    const load = (src) => new Promise((ok) => { const s = document.createElement('script'); s.src = src; s.onload = () => ok('ok'); s.onerror = () => ok('error'); document.head.appendChild(s); setTimeout(() => ok('timeout'), 8000); });
    const baits = ['adsbox', 'ad-banner', 'pub_300x250 pub_728x90 text-ad textAd text_ad text_ads text-ads text-ad-links', 'banner_ad', 'adsbygoogle', 'ad-placement doubleclick', 'publicidad', 'sponsored-ad'];
    const els = baits.map((c) => { const e = document.createElement('div'); e.className = c; e.innerHTML = '&nbsp;'; e.style.cssText = 'width:300px;height:250px;position:absolute;left:-9999px'; document.body.appendChild(e); return e; });
    await wait(1500);
    out.baits = baits.filter((_, i) => !els[i].offsetHeight || getComputedStyle(els[i]).display === 'none').map((b) => b.slice(0, 30));
    const names = ['ad', 'ads', 'ad-banner', 'ad-slot', 'ad-unit', 'banner-ad', 'banner_ad', 'adbanner', 'ad-container', 'ad_box', 'adbox', 'ad-box', 'google-ad', 'google_ads', 'adsbygoogle', 'sponsored', 'ad-placement', 'ad-placeholder', 'ad-zone', 'ad-space', 'ads-banner', 'top-ads', 'adsense', 'ad300', 'pub_300x250', 'publicidad', 'textads', 'AdHeader', 'AdContainer', 'AD_Top', 'homead', 'ad-lead', 'carbonads', 'doubleclick', 'ad-text', 'adBanner', 'ad-top', 'adv', 'advert', 'advertisement', 'sidebar-ad', 'google-auto-placed', 'ad-header', 'adsBanner', 'ad-links', 'bottom_ad', 'wrapfabtest'];
    out.hidden = {};
    for (const [shape, attr, css, inner] of [['fuera', 'class', 'position:absolute;left:-9999px;width:300px;height:250px', '&nbsp;'], ['1px', 'class', 'position:absolute;width:1px;height:1px', ''], ['id', 'id', 'height:20px', '&nbsp;'], ['clase', 'class', 'height:20px', '&nbsp;']]) {
        const made = names.map((n) => { const e = document.createElement('div'); e.setAttribute(attr, n); e.style.cssText = css; e.innerHTML = inner; document.body.appendChild(e); return e; });
        await wait(1500); out.hidden[shape] = names.filter((n, i) => getComputedStyle(made[i]).display === 'none').join(' '); made.forEach((e) => e.remove());
    }
    try { out.head = (await fetch('https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js', { method: 'HEAD' })).headers.get('content-length'); } catch (e) { out.head = String(e); }
    for (const [name, src, ready] of [
        ['adsbygoogle', 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js', () => window.adsbygoogle && adsbygoogle.loaded],
        ['gpt', 'https://securepubads.g.doubleclick.net/tag/js/gpt.js', () => window.googletag && googletag.apiReady],
        ['analytics', 'https://www.google-analytics.com/analytics.js', () => typeof window.ga === 'function'],
        ['gtag', 'https://www.googletagmanager.com/gtag/js?id=G-XXXX', () => true],
        ['apstag', 'https://c.amazon-adsystem.com/aax2/apstag.js', () => !!window.apstag],
        ['ima', 'https://imasdk.googleapis.com/js/sdkloader/ima3.js', () => !!(window.google && google.ima)],
        ['prebid', 'https://cdn.jsdelivr.net/npm/prebid.js@latest/dist/not-for-prod/prebid.js', () => true],
        ['ads.js', 'https://example.com/ads.js', () => true], ['fbevents', 'https://connect.facebook.net/en_US/fbevents.js', () => true],
        ['taboola', 'https://cdn.taboola.com/libtrc/unip/1/tfa.js', () => true], ['criteo', 'https://static.criteo.net/js/ld/ld.js', () => true]
    ]) { const state = await load(src); await wait(200); let r; try { r = ready(); } catch (e) { r = String(e); } out['script ' + name] = state + (r === true ? '' : ' ready=' + r); }
    for (const url of ['https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js', 'https://googleads.g.doubleclick.net/pagead/id', 'https://ad.doubleclick.net/favicon.ico', 'https://static.doubleclick.net/instream/ad_status.js']) {
        try { const r = await fetch(url, { mode: 'no-cors', cache: 'no-store' }); out['fetch ' + url.slice(8, 60)] = 'ok ' + r.type; } catch (e) { out['fetch ' + url.slice(8, 60)] = e.message; }
        await new Promise((ok) => { const x = new XMLHttpRequest(); x.onloadend = () => { out['xhr ' + url.slice(8, 60)] = x.status + ' ' + x.responseText.length + ' ' + (x.statusText || ''); ok(); }; try { x.open('GET', url); x.send(); } catch (e) { out['xhr ' + url.slice(8, 60)] = e.message; ok(); } });
    }
    const frame = document.createElement('iframe'); document.body.appendChild(frame);
    const clean = frame.contentWindow, seen = (f, w) => w.Function.prototype.toString.call(f), changed = [], globals = [];
    const base = Object.getOwnPropertyNames(clean);
    for (const n of Object.getOwnPropertyNames(window)) if (!base.includes(n) && !/^\d+$/.test(n)) globals.push(n);
    const compare = (path, a, b, wa) => {
        for (const key of Reflect.ownKeys(b)) {
            const da = Object.getOwnPropertyDescriptor(a, key), db = Object.getOwnPropertyDescriptor(b, key);
            if (!da) { changed.push(path + String(key) + ' missing'); continue; }
            for (const side of ['value', 'get', 'set']) if (typeof db[side] === 'function') {
                const f = da[side], g = db[side], why = [];
                if (typeof f !== 'function') why.push('type'); else {
                    if (String(f) !== String(g)) why.push('toString');
                    if (seen(f, clean) !== seen(g, clean)) why.push('toString-iframe');
                    if (f.name !== g.name || f.length !== g.length) why.push('name');
                    if (Object.getOwnPropertyNames(f).join() !== Object.getOwnPropertyNames(g).join()) why.push('props');
                }
                if (da.enumerable !== db.enumerable || da.configurable !== db.configurable || da.writable !== db.writable) why.push('descriptor');
                if (why.length) changed.push(path + String(key) + (side === 'value' ? '' : ':' + side) + ' ' + why.join('+'));
            }
        }
        for (const key of Reflect.ownKeys(a)) if (!Object.getOwnPropertyDescriptor(b, key) && path) changed.push(path + String(key) + ' extra');
    };
    compare('', window, clean);
    for (const n of ['Function', 'Object', 'Document', 'Element', 'HTMLElement', 'Node', 'EventTarget', 'XMLHttpRequest', 'Response', 'Request', 'Navigator', 'HTMLMediaElement', 'HTMLVideoElement', 'HTMLScriptElement', 'HTMLIFrameElement', 'Storage', 'History', 'MediaSource', 'Performance', 'MouseEvent', 'CSSStyleSheet', 'Array', 'String', 'Promise', 'RegExp', 'Date'])
        if (window[n] && clean[n]) compare(n + '.prototype.', window[n].prototype, clean[n].prototype);
    for (const n of ['JSON', 'Object', 'Reflect', 'Math', 'Array', 'Promise', 'MediaSource', 'URL', 'Date']) if (clean[n]) compare(n + '.', window[n], clean[n]);
    out.globals = globals.slice(0, 40); out.changed = changed.slice(0, 80);
    out.sheets = document.adoptedStyleSheets.length;
    out.navigator = navigator.userAgent;
    for (const [n, src, test] of [
        ['fuckadblock', 'https://cdnjs.cloudflare.com/ajax/libs/fuckadblock/3.2.1/fuckadblock.min.js', () => new Promise((ok) => { const f = window.fuckAdBlock; if (!f) return ok('missing'); f.onDetected(() => ok('DETECTED')); f.onNotDetected(() => ok('ok')); f.check(); setTimeout(() => ok('no answer'), 4000); })],
        ['blockadblock', 'https://cdnjs.cloudflare.com/ajax/libs/blockadblock/3.2.1/blockadblock.min.js', () => new Promise((ok) => { const f = window.blockAdBlock; if (!f) return ok('missing'); f.onDetected(() => ok('DETECTED')); f.onNotDetected(() => ok('ok')); f.check(); setTimeout(() => ok('no answer'), 4000); })]
    ]) { const state = await load(src); out['library ' + n] = state === 'ok' ? await test() : state; }
    return out;
};
async function detectors(name) {
    const cdp = await connect();
    for (const domain of ['Runtime', 'Page']) await cdp.send(domain + '.enable');
    await cdp.send('Page.navigate', { url: 'https://example.com/' });
    await sleep(5000);
    cdp.send('Runtime.evaluate', { expression: `(${detect})().then((r) => { window.__result = r; }, (e) => { window.__result = { error: e.stack }; })` });
    let result;
    for (let i = 0; i < 20 && !result; i++) { await sleep(5000); result = (await cdp.send('Runtime.evaluate', { expression: 'window.__result', returnByValue: true })).result?.value; }
    print({ step: 'detectors', name, result });
    cdp.close();
}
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
// Which part of the blocker makes an anti-bot service (DataDome) refuse the page: the app runs with
// its blocker off and each variant gets only one part of it, with a clean session every time.
async function isolate() {
    const read = (f) => fs.readFileSync('app/src/main/assets/' + f, 'utf8');
    const data = fs.readFileSync('scripts/audit-data/elpais.json', 'utf8');
    const bridge = `Object.defineProperty(window, 'VireoBrowserTVApp', {configurable: true, value: {pageFilters() { return ${JSON.stringify(data)}; }, hiddenSelectors() { return '[]'; }, mediaStarted() {}}});`;
    const noScript = JSON.stringify({ ...JSON.parse(data), script: '', procedural: [] });
    const onlyCss = bridge.replace(JSON.stringify(data), JSON.stringify(noScript));
    const variants = {
        nada: [],
        ventana: [read('window_open_decoy.js')],
        filtros: [bridge + read('adblock/page_filters.js')],
        soloCss: [onlyCss + read('adblock/page_filters.js')],
        toString: ['(() => { const n = Function.prototype.toString; const m = new WeakMap(); const p = new Proxy(n, { apply: (t, s, a) => m.has(s) ? m.get(s) : Reflect.apply(t, s, a) }); m.set(p, n.call(n)); Function.prototype.toString = p; })();'],
        abrirSinMascara: ['window.open = new Proxy(window.open, { apply: (t, s, a) => Reflect.apply(t, s, a) });'],
        red: { block: ['*demdex.net*', '*AppMeasurement*', '*smetrics.*', '*doubleclick*', '*googlesyndication*', '*prisasd.com*', '*fundingchoices*', '*amazon-adsystem*', '*google-analytics*', '*googletagmanager*', '*chartbeat*', '*permutive*', '*scorecardresearch*'] },
        nada2: []
    };
    const names = Object.keys(variants); const turn = Number(process.env.TURN || 0) * 3 % names.length;
    for (const site of ['https://elpais.com/', 'https://as.com/', 'https://cadenaser.com/', 'https://www.leboncoin.fr/', 'https://www.tripadvisor.com/'])
        for (const name of [...names.slice(turn), ...names.slice(0, turn)]) {
            try {
                const cdp = await connect(), variant = variants[name];
                for (const domain of ['Network', 'Runtime', 'Page']) await cdp.send(domain + '.enable');
                await cdp.send('Page.navigate', { url: 'about:blank' }); await sleep(800);
                await cdp.send('Network.clearBrowserCookies'); await cdp.send('Network.clearBrowserCache');
                for (const source of Array.isArray(variant) ? variant : []) await cdp.send('Page.addScriptToEvaluateOnNewDocument', { source });
                if (variant.block) await cdp.send('Network.setBlockedURLs', { urls: variant.block });
                await cdp.send('Page.navigate', { url: site }); await sleep(9000);
                const r = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: `({ text: (document.body?.innerText || '').length, dd: [...document.querySelectorAll('iframe')].some((f) => /captcha-delivery/.test(f.src)), title: document.title.slice(0, 40) })` });
                print({ step: 'isolate', site, part: name, ...(r.result?.value || r) });
                if (site.includes('elpais')) shot('aislar-' + name);
                cdp.close(); await sleep(300);
            } catch (error) { print({ step: 'isolate', site, part: name, failure: String(error).slice(0, 150) }); }
        }
}
// Same emulator, same pages, alternating the published app, the candidate and the candidate with its
// blocker off: the only fair way to compare times.
async function compare() {
    const start = `am start -W -n ${PACKAGE}/.activity.main.MainActivity`;
    const sites = fs.readFileSync(sitesFile, 'utf8').split('\n').map((l) => l.trim()).filter(Boolean);
    const order = [['nueva', 'app.apk', true], ['anterior', 'previous.apk', true]];
    if (Number(process.env.TURN) >= 2) order.reverse();
    let planned = 0, completed = 0;
    for (let round = 0; round < 2; round++) for (const [name, apk, on] of round % 2 ? order.slice().reverse() : order) {
        shell(`pm uninstall ${PACKAGE}`); adb('install', '-g', apk);
        shell('logcat -G 8M'); shell('logcat -c'); shell(start); await sleep(75000);
        print({ step: 'compile', name, round, peakKb: /VmHWM:\s+(\d+)/.exec(shell(`cat /proc/${pid()}/status`))?.[1], files: shell(`ls -l /data/data/${PACKAGE}/files`).split('\n').filter((l) => /adblock/.test(l)).map((l) => l.split(/\s+/).slice(4).filter((x) => !/:|-\d\d-/.test(x)).join(' ')), log: shell('logcat -d').split('\n').filter((l) => /AdBlocker|vireoadblock|OutOfMemory|Clamp target GC|lowmemorykiller/i.test(l) && !/Downloading|Downloaded valid|nativeloader/.test(l)).map((l) => l.slice(0, 300)).slice(0, 40) });
        shell(`am force-stop ${PACKAGE}`);
        const file = `/data/data/${PACKAGE}/shared_prefs/` + shell(`cd /data/data/${PACKAGE}/shared_prefs && grep -l minimal_home_search_migrated *.xml`).trim().split('\n')[0];
        const xml = shell(`cat ${file}`).replace('</map>', `<boolean name="web_engine_debug" value="true" /><boolean name="adblock_enabled" value="${on}" /></map>`);
        fs.writeFileSync('prefs.xml', xml); adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml'); shell(`cat /data/local/tmp/prefs.xml > ${file}`);
        const cold = [1, 2, 3].map(() => { shell(`am force-stop ${PACKAGE}`); return Number(/TotalTime: (\d+)/.exec(shell(start))?.[1]); });
        print({ step: 'cold', name, round, cold }); await sleep(15000);
        if (name !== 'apagado' && round === 0) { try { await detectors(name); } catch (error) { print({ step: 'detectors', name, failure: String(error).slice(0, 200) }); } }
        for (const site of sites) try {
            planned++; const cdp = await connect(); let requests = 0, bytes = 0; const seen = new Map();
            cdp.on(({ method, params }) => { if (method === 'Network.requestWillBeSent') seen.set(params.requestId, [params.type, params.request.method, params.request.url.slice(0, 220)]); if (method === 'Network.responseReceived') { const q = seen.get(params.requestId); if (params.response.remoteIPAddress) { requests++; if (q) q.push('net'); } else if (q) q.push(params.response.status); } if (method === 'Network.loadingFinished') bytes += params.encodedDataLength; });
            for (const domain of ['Network', 'Page', 'Performance']) await cdp.send(domain + '.enable');
            await cdp.send('Network.setBlockedURLs', { urls: ['mp4', 'm3u8', 'ts', 'webm', 'mpd', 'm4s'].map((e) => '*.' + e + '*') });
            await cdp.send('Network.clearBrowserCache'); await cdp.send('Page.navigate', { url: site }); await sleep(13000);
            const m = Object.fromEntries(((await cdp.send('Performance.getMetrics')).metrics || []).map((x) => [x.name, x.value]));
            const r = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: "({ fcp: Math.round(performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0), load: Math.round(performance.getEntriesByType('navigation')[0]?.loadEventEnd || 0), text: document.body.innerText.length, title: document.title, html: document.body.innerText.length < 900 ? document.documentElement.outerHTML.length + ' ' + document.body.innerHTML.slice(0, 900) + ' ... ' + document.body.innerHTML.slice(-300) : '', notice: (/.{0,100}(ad.?block|bloqueador|werbeblocker|bloqueur).{0,120}/i.exec(document.body.innerText) || [null])[0] })" });
            const sent = [...seen.values()]; for (let i = 0; i < sent.length; i += 40) print({ step: 'log', name, round, site, sent: sent.slice(i, i + 40) });
            if (!round) shot(name + '-' + site.replace(/https:..(www.)?/, '').split('/')[0]);
            print({ step: 'ab', name, round, site, memory: memory(), requests, kb: Math.round(bytes / 1024), script: Math.round(m.ScriptDuration * 1000), style: Math.round(m.RecalcStyleDuration * 1000), task: Math.round(m.TaskDuration * 1000), heap: Math.round(m.JSHeapUsedSize / 1048576), ...r.result?.value });
            if (r.result?.value) completed++;
            cdp.close();
        } catch (error) { print({ step: 'ab', name, round, site, failure: String(error).slice(0, 150) }); if (!pid()) { shell(start); await sleep(12000); } }
        print({ step: 'memory', name, round, memory: memory() });
    }
    print({ step: 'coverage', planned, completed });
}
// What still leaves the app on many sites: every request that reached the network, the CNAME of each
// host, and whether the page talks about ad blockers.
async function leaks() {
    const start = `am start -W -n ${PACKAGE}/.activity.main.MainActivity`;
    const sites = fs.readFileSync(sitesFile, 'utf8').split('\n').map((l) => l.trim()).filter(Boolean);
    const hosts = new Set();
    shell(`pm uninstall ${PACKAGE}`); adb('install', '-g', 'app.apk'); shell(start); await sleep(30000); shell(`am force-stop ${PACKAGE}`);
    const file = `/data/data/${PACKAGE}/shared_prefs/` + shell(`cd /data/data/${PACKAGE}/shared_prefs && grep -l minimal_home_search_migrated *.xml`).trim().split('\n')[0];
    fs.writeFileSync('prefs.xml', shell(`cat ${file}`).replace('</map>', '<boolean name="web_engine_debug" value="true" /><boolean name="adblock_enabled" value="true" /></map>'));
    adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml'); shell(`cat /data/local/tmp/prefs.xml > ${file}`);
    shell(start); await sleep(75000); // The lists download and compile here.
    for (const site of sites) {
        try {
            const cdp = await connect(); const seen = new Map();
            cdp.on(({ method, params }) => {
                if (method === 'Network.requestWillBeSent') seen.set(params.requestId, [params.type, params.request.method, params.request.url.slice(0, 260), 'none', 0]);
                const q = seen.get(params.requestId); if (!q) return;
                if (method === 'Network.responseReceived') q[3] = params.response.remoteIPAddress ? 'net' : params.response.status;
                if (method === 'Network.loadingFinished') q[4] = Math.round(params.encodedDataLength / 1024);
            });
            for (const domain of ['Network', 'Page']) await cdp.send(domain + '.enable');
            await cdp.send('Page.navigate', { url: site }); await sleep(11000);
            await cdp.send('Runtime.evaluate', { expression: 'scrollTo(0, innerHeight * 2)' }); await sleep(4000);
            const r = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: "(() => { const t = document.body.innerText; const m = /.{0,120}(ad.?block|bloqueador|adblocker|ad blocker|werbeblocker|bloqueur).{0,160}/i.exec(t); return { url: location.href, text: t.length, title: document.title.slice(0, 60), notice: m && m[0], locked: getComputedStyle(document.body).overflow + '/' + getComputedStyle(document.documentElement).overflow }; })()" });
            const sent = [...seen.values()]; for (const q of sent) { try { hosts.add(new URL(q[2]).hostname); } catch { } }
            for (let i = 0; i < sent.length; i += 40) print({ step: 'log', name: 'nueva', round: 0, site, sent: sent.slice(i, i + 40) });
            print({ step: 'leak', site, requests: sent.length, ...(r.result?.value || {}) });
            shot(site.replace(/https:..(www.)?/, '').split('/')[0]); cdp.close();
        } catch (error) { print({ step: 'leak', site, failure: String(error).slice(0, 150) }); }
    }
    const names = {};
    for (const host of hosts) { try { names[host] = await require('dns').promises.resolveCname(host); } catch { } }
    const list = Object.entries(names); for (let i = 0; i < list.length; i += 60) print({ step: 'cname', names: list.slice(i, i + 60) });
}
(async () => {
    if (process.env.MODE === 'compare') { await compare(); process.exit(0); }
    if (process.env.MODE === 'leaks') { await leaks(); process.exit(0); }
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
    await sleep(process.env.MODE === 'isolate' ? 5000 : 100000);
    if (process.env.MODE === 'isolate') { await isolate(); process.exit(0); }
    if (process.env.MODE === 'frames') {
        const cdp = await connect(); for (const d of ['Runtime', 'Page']) await cdp.send(d + '.enable');
        await cdp.send('Page.navigate', { url: 'https://example.com/' }); await sleep(5000);
        const probe = async () => {
            const out = {}, own = (w) => Object.getOwnPropertyNames(w), main = own(window), wait = (ms) => new Promise((ok) => setTimeout(ok, ms));
            const make = (set) => { const f = document.createElement('iframe'); set(f); document.body.append(f); return f; };
            const frames = { blank: make(() => 0), srcdoc: make((f) => { f.srcdoc = '<p>x'; }), js: make((f) => { f.src = 'javascript:void 0'; }), blob: make((f) => { f.src = URL.createObjectURL(new Blob(['<p>x'], { type: 'text/html' })); }) };
            const read = (when) => { for (const [n, f] of Object.entries(frames)) { const w = f.contentWindow; try { out[when + ' ' + n] = { url: w.location.href.slice(0, 30), extra: own(w).filter((k) => !main.includes(k)), missing: main.filter((k) => !own(w).includes(k)).length, seesProxy: w.Function.prototype.toString.call(window.open).slice(0, 60), masked: String(w.open).slice(0, 60), sameToString: w.Function.prototype.toString.call(Function.prototype.toString).slice(0, 60) }; } catch (e) { out[when + ' ' + n] = String(e); } } };
            read('now'); await wait(2000); read('later'); return out;
        };
        print({ step: 'frames', r: await cdp.send('Runtime.evaluate', { expression: `(${probe})()`, awaitPromise: true, returnByValue: true }) });
        process.exit(0);
    }
    print({ step: 'lists', log: shell('logcat -d').split('\n').filter((l) => /adblock|filter list/i.test(l)).slice(0, 15), webview: shell('dumpsys webviewupdate').split('\n').slice(0, 3).join(' ') });
    try { await detectors(); } catch (error) { print({ step: 'detectors', failure: String(error).slice(0, 200) }); }
    for (const site of fs.readFileSync(sitesFile, 'utf8').split('\n').map((s) => s.trim()).filter((s) => s && !s.startsWith('#'))) {
        try { await visit(site); } catch (error) { print({ site, failure: String(error.message || error).slice(0, 200), pid: pid() }); if (!pid()) { shell(`${start} -d https://example.com/`); await sleep(15000); } }
    }
    print({ step: 'starts', cold: [1, 2, 3, 4, 5].map(() => { shell(`am force-stop ${PACKAGE}`); return /TotalTime: (\d+)/.exec(shell(start))?.[1]; }) });
    print({ step: 'crashes', log: shell('logcat -d -b crash').split('\n').slice(0, 60) });
    const mine = shell('logcat -d').split('\n').filter((l) => / [EW] /.test(l) && /vireo|chromium|StrictMode|Choreographer|ANR in/i.test(l) && !/console/i.test(l));
    print({ step: 'warnings', count: mine.length, log: [...new Set(mine.map((l) => l.slice(33, 230)))].slice(0, 60) });
    process.exit(0);
})();
