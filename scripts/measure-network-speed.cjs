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
const median = (list) => { const s = list.filter((v) => v > 0).sort((a, b) => a - b); return s.length ? Math.round(s[s.length >> 1]) : null; };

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
    const requests = new Map(); let bytes = 0;
    const off = cdp.on(({ method, params }) => {
        if (method === 'Network.requestWillBeSent') requests.set(params.requestId, {});
        const r = requests.get(params?.requestId);
        if (method === 'Network.requestServedFromCache' && r) r.cached = true;
        if (method === 'Network.responseReceived' && r) { r.ip = !!params.response.remoteIPAddress; r.cached ||= params.response.fromDiskCache; }
        if (method === 'Network.loadingFinished') bytes += params.encodedDataLength;
    });
    await cdp.send('Page.navigate', { url: site }); await sleep(11000); off();
    const t = (await cdp.send('Runtime.evaluate', { returnByValue: true, expression: "(() => { const n = performance.getEntriesByType('navigation')[0] || {}; return { fcp: Math.round(performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0), dcl: Math.round(n.domContentLoadedEventEnd || 0), load: Math.round(n.loadEventEnd || 0) }; })()" })).result?.value || {};
    const all = [...requests.values()];
    return { ...t, kb: Math.round(bytes / 1024), net: all.filter((r) => r.ip && !r.cached).length, cached: all.filter((r) => r.cached).length };
}
async function cache() {
    const cdp = await connect(), rows = [[], []];
    await cdp.send('Network.clearBrowserCache');
    for (const pass of [0, 1]) {
        for (const site of SITES) { const r = await load(cdp, site); rows[pass].push(r); print({ pass, site, ...r }); }
        print({ pass, disk: shell(`du -sk /data/data/${PACKAGE}/cache/*/*/*Cache* /data/data/${PACKAGE}/cache/*/*Cache* 2>/dev/null`).trim().split('\n') });
    }
    cdp.close();
    return rows.map((r) => ({ kb: r.reduce((s, x) => s + x.kb, 0), net: r.reduce((s, x) => s + x.net, 0), cached: r.reduce((s, x) => s + x.cached, 0), fcp: median(r.map((x) => x.fcp)), dcl: median(r.map((x) => x.dcl)), load: median(r.map((x) => x.load)) }));
}
async function back() {
    const cdp = await connect(), out = [];
    for (const site of SITES.slice(0, 9)) {
        await load(cdp, site);
        const before = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: 'window.__mark = 1; scrollTo(0, 900); scrollY' });
        await sleep(500);
        await cdp.send('Page.navigate', { url: 'https://example.com/' }); await sleep(3000);
        const mem = memory(), seen = {}, reasons = new Set(), started = Date.now();
        const off = cdp.on(({ method, params }) => {
            const at = Date.now() - started;
            if (method === 'Page.frameNavigated' && !params.frame.parentId) { seen.commit ??= at; seen.type = params.type; }
            if (method === 'Page.lifecycleEvent' && params.name === 'firstContentfulPaint') seen.fcp ??= at;
            if (method === 'Page.loadEventFired') seen.load ??= at;
            if (method === 'Page.backForwardCacheNotUsed') for (const e of params.notRestoredExplanations) reasons.add(e.reason);
        });
        shell('input keyevent 4'); await sleep(10000); off();
        const after = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: '({ kept: window.__mark === 1, y: Math.round(scrollY), url: location.href.slice(0, 60) })' });
        const row = { site, wasAt: before.result?.value, ...seen, ...after.result?.value, mem, reasons: [...reasons] };
        out.push(row); print(row);
    }
    cdp.close();
    return { commit: median(out.map((r) => r.commit)), fcp: median(out.map((r) => r.fcp)), load: median(out.map((r) => r.load)), kept: out.filter((r) => r.kept).length, page: median(out.map((r) => r.mem.page)), app: median(out.map((r) => r.mem.app)) };
}
(async () => {
    // A home connection: 40 ms more than the runner's own, on the interface the emulator goes out by.
    const nic = execSync("ip route get 1.1.1.1 | grep -oP 'dev \\K\\S+'", { encoding: 'utf8' }).trim();
    print({ netem: nic, out: execSync(`sudo tc qdisc add dev ${nic} root netem delay 40ms limit 20000 2>&1; tc qdisc show dev ${nic}`, { encoding: 'utf8' }) });
    print({ webview: shell('dumpsys webviewupdate').split('\n').slice(0, 4).join(' '), storage: shell('df -h /data | tail -1').trim() });
    const names = Object.keys(VARIANTS);
    for (let round = 0; round < 2; round++) for (const name of round % 2 ? names.slice().reverse() : names) {
        try { await prepare(VARIANTS[name]); print({ SUMMARY: MODE, name, round, result: await (MODE === 'cache' ? cache() : back()) }); }
        catch (error) { print({ name, round, failure: String(error.stack || error).slice(0, 400), log: shell('logcat -d -t 40 *:E').slice(-1500) }); }
    }
    process.exit(0);
})();
