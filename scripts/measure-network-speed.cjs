// Loads real pages in the installed app on a disposable, rooted emulator and prints "@@J" JSON lines.
// Variants differ only in Chromium switches, so the same APK is compared with itself.
// Usage: MODE=cache|atras node measure-network-speed.cjs <apk>
const { execFileSync, execSync } = require('node:child_process');
const fs = require('node:fs');
const WebSocket = globalThis.WebSocket || require('ws');
const PACKAGE = 'com.reiniertutoriales.vireobrowsertv', apk = process.argv[2], MODE = process.env.MODE;
const START = `am start -W -n ${PACKAGE}/.activity.main.MainActivity`;
const SITES = ['https://www.infobae.com/', 'https://www.marca.com/', 'https://www.dailymail.co.uk/', 'https://es.wikipedia.org/wiki/Televisi%C3%B3n',
    'https://www.bbc.com/', 'https://www.xataka.com/', 'https://www.theguardian.com/international', 'https://www.cnn.com/', 'https://www.20minutos.es/',
    'https://github.com/', 'https://www.lavanguardia.com/', 'https://www.speedtest.net/', 'https://www.clarin.com/', 'https://www.nytimes.com/'];
const CACHE = 'WebViewCacheSizeLimitDerivedFromAppCacheQuota:WebViewCacheSizeLimitMinimum/134217728';
const VARIANTS = MODE === 'cache' ? { normal: '', cache128: CACHE } : { normal: '', bfcache: 'WebViewBackForwardCache,BackForwardCache' };
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const adb = (...args) => {
    try { return execFileSync('adb', args, { encoding: 'utf8', timeout: 90000, maxBuffer: 1 << 26 }); }
    catch (error) { return 'ERR ' + String(error.message).slice(0, 200); }
};
const shell = (command) => adb('shell', command);
const print = (value) => console.log('@@J ' + JSON.stringify(value));
const median = (list) => { const s = list.filter((v) => v > 0).sort((a, b) => a - b); return s.length ? Math.round((s[(s.length - 1) >> 1] + s[s.length >> 1]) / 2) : null; };

function memory() {
    const out = {};
    for (const line of shell('ps -A -o PID,NAME').split('\n')) {
        const [id, name] = line.trim().split(/\s+/);
        if (!name || !(name.startsWith(PACKAGE) || name.includes('sandboxed_process'))) continue;
        const total = /TOTAL PSS:\s+(\d+)|TOTAL\s+(\d+)/.exec(shell(`dumpsys meminfo ${id}`));
        const kind = name.startsWith(PACKAGE) ? 'app' : 'page';
        out[kind] = (out[kind] || 0) + (total ? Math.round((total[1] || total[2]) / 1024) : 0);
    }
    return out;
}
async function connect() {
    adb('forward', '--remove-all');
    adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${shell(`pidof ${PACKAGE}`).trim().split(' ')[0]}`);
    const list = await (await fetch('http://127.0.0.1:9333/json/list')).json();
    const pages = list.filter((t) => t.type === 'page');
    const target = pages.find((t) => /"visible":true/.test(t.description) && /"attached":true/.test(t.description)) || pages[0];
    const socket = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((ok, bad) => { socket.onopen = ok; socket.onerror = bad; });
    let next = 1; const waiting = new Map(), listeners = new Set();
    socket.onmessage = (event) => {
        const message = JSON.parse(event.data);
        if (message.id) { waiting.get(message.id)?.(message); waiting.delete(message.id); } else for (const fn of listeners) fn(message);
    };
    const send = (method, params = {}) => new Promise((ok) => {
        const id = next++, timer = setTimeout(() => { waiting.delete(id); ok({ error: 'timeout ' + method }); }, 20000);
        waiting.set(id, (m) => { clearTimeout(timer); ok(m.result || { error: JSON.stringify(m.error) }); });
        socket.send(JSON.stringify({ id, method, params }));
    });
    for (const domain of ['Network', 'Runtime', 'Page']) await send(domain + '.enable');
    await send('Page.setLifecycleEventsEnabled', { enabled: true });
    return { send, on: (fn) => { listeners.add(fn); return () => listeners.delete(fn); }, close: () => socket.close() };
}
async function prepare(flags) {
    shell(`pm uninstall ${PACKAGE}`); print({ install: adb('install', '-g', apk).trim().slice(-60) });
    shell('rm -f /data/local/tmp/webview-command-line');
    shell(START); await sleep(25000); shell(`am force-stop ${PACKAGE}`);
    const dir = `/data/data/${PACKAGE}/shared_prefs`, file = shell(`grep -l minimal_home_search_migrated ${dir}/*.xml`).trim().split('\n')[0];
    fs.writeFileSync('prefs.xml', shell(`cat ${file}`).replace('</map>', '<boolean name="web_engine_debug" value="true" /></map>'));
    adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml'); shell(`cat /data/local/tmp/prefs.xml > ${file}`);
    fs.writeFileSync('flags', '_ ' + (flags ? '--enable-features=' + flags : '') + '\n');
    adb('push', 'flags', '/data/local/tmp/webview-command-line'); shell('chmod 644 /data/local/tmp/webview-command-line');
    shell(`${START} -d https://example.com/`); await sleep(75000); // The filter lists download and compile here.
}
async function load(cdp, site) {
    const requests = new Map(), hops = []; let bytes = 0;
    const off = cdp.on(({ method, params }) => {
        if (method === 'Network.requestWillBeSent' && /^https?:/.test(params.request.url)) {
            // A redirect reuses the id: its hop was a request of its own.
            if (params.redirectResponse && requests.has(params.requestId)) hops.push({ ip: !!params.redirectResponse.remoteIPAddress, cached: params.redirectResponse.fromDiskCache });
            requests.set(params.requestId, {});
        }
        const r = requests.get(params?.requestId);
        if (method === 'Network.requestServedFromCache' && r) r.cached = true;
        if (method === 'Network.responseReceived' && r) { r.ip = !!params.response.remoteIPAddress; r.cached ||= params.response.fromDiskCache; }
        if (method === 'Network.loadingFinished' && r) bytes += params.encodedDataLength;
    });
    const nav = await cdp.send('Page.navigate', { url: site }); await sleep(11000); off();
    if (nav.error || nav.errorText) return { failure: nav.error || nav.errorText };
    const t = (await cdp.send('Runtime.evaluate', { returnByValue: true, expression: "(() => { const n = performance.getEntriesByType('navigation')[0] || {}; return { fcp: Math.round(performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0), dcl: Math.round(n.domContentLoadedEventEnd || 0), load: Math.round(n.loadEventEnd || 0), text: (document.body?.innerText || '').length, host: location.hostname }; })()" })).result?.value;
    // Without a painted page with text the row is a failure, never a zero that improves a sum.
    if (!t || !t.fcp || t.text < 200) return { failure: 'no page: ' + JSON.stringify(t || null) };
    const all = [...requests.values(), ...hops];
    return { ...t, kb: Math.round(bytes / 1024), net: all.filter((r) => r.ip && !r.cached).length, cached: all.filter((r) => r.cached).length };
}
async function cache() {
    let cdp = await connect(); const rows = [[], []];
    const cleared = await cdp.send('Network.clearBrowserCache');
    if (cleared.error) throw new Error(cleared.error);
    for (const pass of [0, 1]) {
        for (const site of SITES) {
            let r;
            try { r = await load(cdp, site); if (/timeout/.test(r.failure || '')) throw new Error(r.failure); }
            catch (error) { r = { failure: String(error).slice(0, 100) }; try { cdp.close(); } catch { } cdp = await revive(); }
            rows[pass].push(r); print({ pass, site, ...r });
        }
        print({ pass, disk: shell(`du -sk /data/data/${PACKAGE}/cache/*/*/*Cache* /data/data/${PACKAGE}/cache/*/*Cache* 2>/dev/null`).trim().split('\n') });
    }
    cdp.close();
    return rows;
}
// The compared sites are those that loaded in every variant and pass; the rest are listed, not averaged.
function compareCache(results) {
    const valid = SITES.map((_, i) => i).filter((i) => results.every((r) => r.rows.every((pass) => pass[i] && !pass[i].failure)));
    print({ coverage: `${valid.length}/${SITES.length}`, excluded: SITES.filter((_, i) => !valid.includes(i)) });
    for (const { name, round, rows } of results) rows.forEach((all, pass) => {
        const r = valid.map((i) => all[i]), sum = (key) => r.reduce((total, x) => total + x[key], 0);
        print({ SUMMARY: 'cache', name, round, pass, kb: sum('kb'), net: sum('net'), cached: sum('cached'), fcp: median(r.map((x) => x.fcp)), dcl: median(r.map((x) => x.dcl)), load: median(r.map((x) => x.load)) });
    });
    return valid.length;
}
async function revive() {
    if (!shell(`pidof ${PACKAGE}`).trim()) shell(`${START} -d https://example.com/`);
    await sleep(6000);
    return connect();
}
async function back() {
    const cdp = await connect(), out = [];
    for (const site of SITES.slice(0, 9)) {
        const first = await load(cdp, site);
        if (first.failure) { print({ site, ...first }); continue; }
        const before = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: 'window.__mark = 1; scrollTo(0, 900); ({ y: scrollY, href: location.href })' });
        await sleep(500);
        const away = await cdp.send('Page.navigate', { url: 'https://example.com/' });
        await sleep(3000);
        const check = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: 'location.hostname' });
        if (!before.result?.value?.href || away.error || away.errorText || check.result?.value !== 'example.com') {
            print({ site, failure: 'intermediate navigation failed' });
            continue;
        }
        const mem = memory(), seen = {}, reasons = new Set(), started = Date.now();
        const off = cdp.on(({ method, params }) => {
            const at = Date.now() - started;
            if (method === 'Page.frameNavigated' && !params.frame.parentId) { seen.commit ??= at; seen.type = params.type; }
            if (method === 'Page.lifecycleEvent' && params.name === 'firstContentfulPaint') seen.fcp ??= at;
            if (method === 'Page.loadEventFired') seen.load ??= at;
            if (method === 'Page.backForwardCacheNotUsed') for (const e of params.notRestoredExplanations) reasons.add(e.reason);
        });
        shell('input keyevent 4'); await sleep(10000); off();
        const after = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: '({ kept: window.__mark === 1, y: Math.round(scrollY), href: location.href })' });
        const restored = after.result?.value;
        if (!restored || restored.href !== before.result.value.href || seen.commit == null) {
            print({ site, failure: 'original page not restored' });
            continue;
        }
        const row = { site, wasAt: before.result.value.y, ...seen, kept: restored.kept, y: restored.y, mem, reasons: [...reasons] };
        out.push(row); print(row);
    }
    cdp.close();
    return out;
}
function compareBack(results) {
    const planned = SITES.slice(0, 9);
    const valid = planned.filter(site => results.every(r => r.rows.some(row => row.site === site)));
    print({ coverage: valid.length + '/' + planned.length, excluded: planned.filter(site => !valid.includes(site)) });
    for (const { name, round, rows } of results) {
        const out = rows.filter(row => valid.includes(row.site));
        print({ SUMMARY: MODE, name, round, result: { pages: out.length, commit: median(out.map((r) => r.commit)), fcp: median(out.map((r) => r.fcp)), load: median(out.map((r) => r.load)), kept: out.filter((r) => r.kept).length, page: median(out.map((r) => r.mem.page)), app: median(out.map((r) => r.mem.app)) } });
    }
    return valid.length >= planned.length * 0.7;
}
(async () => {
    // A home connection: 40 ms more than the runner's own, on the interface the emulator goes out by.
    const nic = execSync("ip route get 1.1.1.1 | grep -oP 'dev \\K\\S+'", { encoding: 'utf8' }).trim();
    print({ netem: nic, out: execSync(`sudo tc qdisc add dev ${nic} root netem delay 40ms limit 20000 2>&1; tc qdisc show dev ${nic}`, { encoding: 'utf8' }) });
    print({ webview: shell('dumpsys webviewupdate').split('\n').slice(0, 4).join(' '), storage: shell('df -h /data | tail -1').trim() });
    const names = Object.keys(VARIANTS), results = []; let complete = true;
    for (let round = 0; round < 2; round++) for (const name of round % 2 ? names.slice().reverse() : names) {
        try {
            await prepare(VARIANTS[name]);
            if (MODE === 'cache') results.push({ name, round, rows: await cache() });
            else results.push({ name, round, rows: await back() });
        } catch (error) { complete = false; print({ name, round, failure: String(error.stack || error).slice(0, 400), log: shell('logcat -d -t 40 *:E').slice(-1500) }); }
    }
    if (MODE === 'cache') complete = complete && compareCache(results) >= SITES.length * 0.7;
    else complete = complete && compareBack(results);
    process.exitCode = complete ? 0 : 1;
})();
