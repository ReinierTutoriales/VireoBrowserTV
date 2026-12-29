// Loads real pages in the installed app on a disposable, rooted emulator and prints "@@J" JSON lines.
// Variants differ only in Chromium switches, so the same APK is compared with itself.
// MODE=anticipo compares two APKs instead: the second one opens the connection while a Home card has focus.
// MODE=red lists the protocols, TLS and compression in use, and compares trying HTTP/3 on the first visit.
// Usage: MODE=cache|atras|anticipo|red node measure-network-speed.cjs <apk> [<candidate apk>]
const { execFileSync, execSync } = require('node:child_process');
const fs = require('node:fs');
const WebSocket = globalThis.WebSocket || require('ws');
const PACKAGE = 'com.reiniertutoriales.vireobrowsertv', MODE = process.env.MODE;
const START = `am start -W -n ${PACKAGE}/.activity.main.MainActivity`;
const SITES = ['https://www.infobae.com/', 'https://www.marca.com/', 'https://www.dailymail.co.uk/', 'https://es.wikipedia.org/wiki/Televisi%C3%B3n',
    'https://www.bbc.com/', 'https://www.xataka.com/', 'https://www.theguardian.com/international', 'https://www.cnn.com/', 'https://www.20minutos.es/',
    'https://github.com/', 'https://www.lavanguardia.com/', 'https://www.speedtest.net/', 'https://www.clarin.com/', 'https://www.nytimes.com/'];
const CACHE = 'WebViewCacheSizeLimitDerivedFromAppCacheQuota:WebViewCacheSizeLimitMinimum/134217728';
const VARIANTS = MODE === 'red' ? { normal: '', quic: 'TryQuicByDefault' } : MODE === 'cache' ? { normal: '', cache128: CACHE } : MODE === 'anticipo' ? { publicada: '', anticipo: '' } : { normal: '', bfcache: 'WebViewBackForwardCache,BackForwardCache' };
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
// Size in KB of the HTTP cache on disk. Chromium falls back to 20 MiB, ignoring the switch, when Android's
// quota is not known yet: only a cache that grew past that limit proves the larger one was in effect.
const cacheDisk = () => Math.max(0, ...shell(`find /data/data/${PACKAGE}/cache -type d -name '*Cache*' -exec du -sk {} +`).split('\n').filter((l) => /HTTP Cache/.test(l)).map((l) => parseInt(l, 10) || 0));
async function prepare(flags, apk = process.argv[2]) {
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
    const requests = new Map(), hops = [], used = {}; let bytes = 0;
    const count = (key) => { used[key] = (used[key] || 0) + 1; };
    const off = cdp.on(({ method, params }) => {
        if (method === 'Network.requestWillBeSent' && /^https?:/.test(params.request.url)) {
            // A redirect reuses the id: its hop was a request of its own.
            if (params.redirectResponse && requests.has(params.requestId)) hops.push({ ip: !!params.redirectResponse.remoteIPAddress, cached: params.redirectResponse.fromDiskCache });
            requests.set(params.requestId, {});
        }
        const r = requests.get(params?.requestId);
        if (method === 'Network.requestServedFromCache' && r) r.cached = true;
        if (method === 'Network.responseReceived' && r) { r.ip = !!params.response.remoteIPAddress; r.cached ||= params.response.fromDiskCache;
            if (r.ip && !r.cached) {
                const tls = params.response.securityDetails, encoding = Object.entries(params.response.headers).find(([name]) => /^content-encoding$/i.test(name));
                count(params.response.protocol); if (tls) { count(tls.protocol); count(tls.keyExchangeGroup); } if (encoding) count(encoding[1]);
            }
        }
        if (method === 'Network.loadingFinished' && r) bytes += params.encodedDataLength;
    });
    const nav = await cdp.send('Page.navigate', { url: site }); await sleep(11000); off();
    if (nav.error || nav.errorText) return { failure: nav.error || nav.errorText };
    const t = (await cdp.send('Runtime.evaluate', { returnByValue: true, expression: "(() => { const n = performance.getEntriesByType('navigation')[0] || {}; return { fcp: Math.round(performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0), dcl: Math.round(n.domContentLoadedEventEnd || 0), load: Math.round(n.loadEventEnd || 0), text: (document.body?.innerText || '').length, host: location.hostname }; })()" })).result?.value;
    // Without a painted page with text the row is a failure, never a zero that improves a sum.
    if (!t || !t.fcp || t.text < 200) return { failure: 'no page: ' + JSON.stringify(t || null) };
    const all = [...requests.values(), ...hops];
    return { ...t, used, kb: Math.round(bytes / 1024), net: all.filter((r) => r.ip && !r.cached).length, cached: all.filter((r) => r.cached).length };
}
async function network() {
    let cdp = await connect(); const rows = [];
    await cdp.send('Network.clearBrowserCache');
    for (const site of SITES) {
        let r;
        try { r = await load(cdp, site); if (/timeout/.test(r.failure || '')) throw new Error(r.failure); }
        catch (error) { r = { failure: String(error).slice(0, 100) }; try { cdp.close(); } catch { } cdp = await revive(); }
        rows.push(r); print({ site, ...r });
    }
    cdp.close();
    return rows;
}
function compareNetwork(results) {
    const valid = SITES.map((_, i) => i).filter((i) => results.every((r) => !r.rows[i].failure));
    print({ coverage: `${valid.length}/${SITES.length}`, excluded: SITES.filter((_, i) => !valid.includes(i)) });
    for (const { name, round, rows } of results) {
        const r = valid.map((i) => rows[i]), used = {};
        for (const row of r) for (const [key, n] of Object.entries(row.used)) used[key] = (used[key] || 0) + n;
        print({ SUMMARY: 'red', name, round, fcp: median(r.map((x) => x.fcp)), dcl: median(r.map((x) => x.dcl)), load: median(r.map((x) => x.load)), net: r.reduce((n, x) => n + x.net, 0), used });
    }
    return valid.length >= SITES.length * 0.7;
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
        print({ pass, disk: cacheDisk() });
    }
    cdp.close();
    return rows;
}
// The compared sites are those that loaded in every variant and pass; the rest are listed, not averaged.
function compareCache(results) {
    const valid = SITES.map((_, i) => i).filter((i) => results.every((r) => r.rows.every((pass) => pass[i] && !pass[i].failure)));
    print({ coverage: `${valid.length}/${SITES.length}`, excluded: SITES.filter((_, i) => !valid.includes(i)) });
    for (const { name, round, rows, disk } of results) rows.forEach((all, pass) => {
        const r = valid.map((i) => all[i]), sum = (key) => r.reduce((total, x) => total + x[key], 0);
        print({ SUMMARY: 'cache', name, round, pass, disk, effective: name === 'normal' || disk > 25000, kb: sum('kb'), net: sum('net'), cached: sum('cached'), fcp: median(r.map((x) => x.fcp)), dcl: median(r.map((x) => x.dcl)), load: median(r.map((x) => x.load)) });
    });
    return valid.length;
}
async function revive() {
    if (!shell(`pidof ${PACKAGE}`).trim()) shell(`${START} -d https://example.com/`);
    await sleep(6000);
    return connect();
}
/** Resource id (the Compose test tag) of the control with focus. */
function focused() {
    shell('uiautomator dump /data/local/tmp/ui.xml');
    // A focused host view is listed before the control inside it that has the focus.
    const node = shell('cat /data/local/tmp/ui.xml').match(/<node [^>]*>/g)?.findLast((n) => / focused="true"/.test(n));
    return node ? idOf(node) || /class="([^"]*)"/.exec(node)[1] : '';
}
const idOf = (node) => /resource-id="([^"]*)"/.exec(node)?.[1] || '';
/** The D-pad key that brings focus from its card toward [target], read from where both are drawn. */
function keyToward(target) {
    const nodes = shell('cat /data/local/tmp/ui.xml').match(/<node [^>]*>/g) || [];
    const box = (node) => node && /bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/.exec(node).slice(1).map(Number);
    const from = box(nodes.findLast((n) => / focused="true"/.test(n))), to = box(nodes.find((n) => idOf(n) === target));
    if (!from || !to) return 20;
    if (to[1] >= from[3]) return 20;
    if (to[3] <= from[1]) return 19;
    return to[0] < from[0] ? 21 : 22;
}
const CARDS = [['https://es.wikipedia.org/', 'https://www.bbc.com/', 'https://www.marca.com/', 'https://github.com/'],
    ['https://www.infobae.com/', 'https://www.xataka.com/', 'https://www.lavanguardia.com/', 'https://www.speedtest.net/']];
const HOME = 'home_tile_';
// Opens each site from its Home card with the remote, in a new process every time so that no connection is reused.
async function cards() {
    const rows = [];
    const openHome = async () => {
        shell(`am force-stop ${PACKAGE}`); shell(`rm -f /data/data/${PACKAGE}/databases/*`); shell(START); await sleep(7000);
    };
    for (const list of CARDS) {
        await openHome();
        const cdp = await connect();
        const saved = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: `localStorage.setItem('vireo.home.shortcuts.v1', ${JSON.stringify(JSON.stringify(list))}); localStorage.setItem('vireo.home.youtube.hidden.v1', '1'); location.href` });
        print({ home: saved.result?.value || saved }); cdp.close(); await sleep(12000); // localStorage reaches the disk later.
        for (let turn = 0; turn < 3; turn++) for (const site of list) {
            const row = { site, turn };
            try {
                await openHome();
                let at = focused();
                for (let i = 0; i < 8 && !at.startsWith(HOME); i++) { shell('input keyevent 20'); await sleep(500); at = focused(); }
                for (let i = 0; i < 6 && at !== HOME + 'shortcut:' + site; i++) { shell('input keyevent ' + keyToward(HOME + 'shortcut:' + site)); await sleep(500); at = focused(); }
                if (at !== HOME + 'shortcut:' + site) throw new Error('card not reached: ' + at);
                await sleep(1000); shell('input keyevent 23'); await sleep(9000);
                const page = await connect();
                const t = (await page.send('Runtime.evaluate', { returnByValue: true, expression: "(() => { const n = performance.getEntriesByType('navigation')[0] || {}; return { host: location.hostname, text: (document.body?.innerText || '').length, protocol: n.nextHopProtocol, redirects: n.redirectCount, dns: Math.round(n.domainLookupEnd - n.domainLookupStart), connect: Math.round(n.connectEnd - n.connectStart), request: Math.round(n.requestStart), response: Math.round(n.responseStart), fcp: Math.round(performance.getEntriesByName('first-contentful-paint')[0]?.startTime || 0), load: Math.round(n.loadEventEnd || 0) }; })()" })).result?.value;
                page.close();
                if (!t || !t.fcp || t.text < 200 || !t.response || !site.includes(t.host.replace(/^(www|m)\./, ''))) throw new Error('no page: ' + JSON.stringify(t || null));
                Object.assign(row, t);
            } catch (error) { row.failure = String(error).slice(0, 220); }
            rows.push(row); print(row);
        }
    }
    return rows;
}
function compareCards(results) {
    const planned = CARDS.flat(), good = (r, site) => r.rows.filter((x) => x.site === site && !x.failure);
    const valid = planned.filter((site) => results.every((r) => good(r, site).length >= 2));
    print({ coverage: valid.length + '/' + planned.length, excluded: planned.filter((site) => !valid.includes(site)) });
    for (const name of Object.keys(VARIANTS)) for (const site of [...valid, 'todas']) {
        const rows = results.filter((r) => r.name === name).flatMap((r) => (site === 'todas' ? valid : [site]).flatMap((x) => good(r, x)));
        // Zero is a real answer here: a connection that was already open costs nothing.
        const middle = (key) => { const v = rows.map((x) => x[key]).sort((a, b) => a - b); return v.length ? Math.round((v[(v.length - 1) >> 1] + v[v.length >> 1]) / 2) : null; };
        print({ SUMMARY: 'anticipo', name, site, n: rows.length, dns: middle('dns'), connect: middle('connect'), request: middle('request'), response: middle('response'), fcp: middle('fcp'), load: middle('load') });
    }
    return valid.length >= planned.length * 0.7;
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
        const mem = memory();
        // On a page the Back key opens the capsule (contract N08); its Back button, focused then, returns.
        // A D-pad key first: Back alone does not take Android out of touch mode, where the button gets no focus.
        shell('input keyevent 20'); await sleep(700);
        shell('input keyevent 4'); await sleep(1500);
        const at = focused();
        if (at !== 'back_button') { print({ site, failure: 'capsule Back not focused: ' + at, touch: /mInTouchMode=\w+|touchMode\w*=\w+/i.exec(shell('dumpsys window'))?.[0], ids: [...new Set((shell('cat /data/local/tmp/ui.xml').match(/<node [^>]*>/g) || []).map((n) => (/ focused="true"/.test(n) ? '*' : '') + (idOf(n) || /class="([^"]*)"/.exec(n)[1])))].slice(0, 40) }); continue; }
        const seen = {}, reasons = new Set(), started = Date.now();
        const off = cdp.on(({ method, params }) => {
            const at = Date.now() - started;
            if (method === 'Page.frameNavigated' && !params.frame.parentId) { seen.commit ??= at; seen.type = params.type; }
            if (method === 'Page.lifecycleEvent' && params.name === 'firstContentfulPaint') seen.fcp ??= at;
            if (method === 'Page.loadEventFired') seen.load ??= at;
            if (method === 'Page.backForwardCacheNotUsed') for (const e of params.notRestoredExplanations) reasons.add(e.reason);
        });
        shell('input keyevent 23'); await sleep(10000); off();
        const after = await cdp.send('Runtime.evaluate', { returnByValue: true, expression: '({ kept: window.__mark === 1, y: Math.round(scrollY), href: location.href })' });
        const restored = after.result?.value;
        if (!restored || restored.href !== before.result.value.href || seen.commit == null) {
            // Where the key went: another window, a history without entries, or the browser's own controls.
            const history = await cdp.send('Page.getNavigationHistory');
            print({ site, failure: 'original page not restored', at: restored, focus: shell("dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'").trim(), focused: focused(),
                history: { index: history.currentIndex, urls: (history.entries || []).map((e) => e.url.slice(0, 60) + ' ' + e.transitionType).slice(-5) } });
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
    for (let round = 0; round < (MODE === 'cache' || MODE === 'red' ? 3 : 2); round++) for (const name of round % 2 ? names.slice().reverse() : names) {
        try {
            await prepare(VARIANTS[name], MODE === 'anticipo' && name === 'anticipo' ? process.argv[3] : process.argv[2]);
            if (MODE === 'cache') {
                const rows = await cache(); results.push({ name, round, rows, disk: cacheDisk() });
            } else if (MODE === 'red') results.push({ name, round, rows: await network() });
            else if (MODE === 'anticipo') results.push({ name, round, rows: await cards() });
            else results.push({ name, round, rows: await back() });
        } catch (error) { complete = false; print({ name, round, failure: String(error.stack || error).slice(0, 400), log: shell('logcat -d -t 40 *:E').slice(-1500) }); }
    }
    // Always print what there is; an interrupted round leaves sockets open, so end the process explicitly.
    const covered = MODE === 'cache' ? compareCache(results) >= SITES.length * 0.7 : MODE === 'anticipo' ? compareCards(results) : MODE === 'red' ? compareNetwork(results) : compareBack(results);
    process.exit(complete && covered ? 0 : 1);
})();
