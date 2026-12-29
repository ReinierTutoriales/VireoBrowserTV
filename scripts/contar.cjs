// Decision cache and service worker counters of an instrumented build, one line per real page that did load.
const { execFileSync } = require('node:child_process'), fs = require('node:fs');
const P = 'com.reiniertutoriales.vireobrowsertv', START = `am start -W -n ${P}/.activity.main.MainActivity`;
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const adb = (...a) => { try { return execFileSync('adb', a, { encoding: 'utf8', timeout: 90000, maxBuffer: 1 << 27 }); } catch (e) { return 'ERR ' + String(e.message).slice(0, 200); } };
const shell = (c) => adb('shell', c);
/** The counters the app wrote after this call: it writes them every second. */
async function counters() {
    const mark = `marca-${Date.now()}`; shell(`log -t Contadores -p w ${mark}`);
    for (let i = 0; i < 20; i++) {
        await sleep(700);
        const text = adb('logcat', '-d', '-s', 'Contadores:W'), line = text.slice(text.indexOf(mark)).split('\n').find((l) => l.includes('hits='));
        if (text.includes(mark) && line) return Object.fromEntries([...line.matchAll(/(\w+)=(-?\d+)/g)].map((m) => [m[1], +m[2]]));
    }
    throw new Error('sin contadores');
}
async function page() {
    adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${shell(`pidof ${P}`).trim().split(' ')[0]}`);
    const all = (await (await fetch('http://127.0.0.1:9333/json/list')).json()).filter((t) => t.type === 'page');
    const socket = new WebSocket((all.find((t) => /"visible":true/.test(t.description) && /"attached":true/.test(t.description)) || all[0]).webSocketDebuggerUrl);
    await new Promise((ok, bad) => { socket.onopen = ok; socket.onerror = bad; });
    let id = 1; const waiting = new Map();
    socket.onmessage = (e) => { const m = JSON.parse(e.data); waiting.get(m.id)?.(m.result); };
    const send = (method, params) => new Promise((ok) => { const n = id++; waiting.set(n, ok); setTimeout(() => ok(null), 10000); socket.send(JSON.stringify({ id: n, method, params })); });
    return { go: (url) => send('Page.navigate', { url }), eval: async (expression) => (await send('Runtime.evaluate', { expression, returnByValue: true }))?.result?.value, close: () => socket.close() };
}
const main = async () => {
    adb('root'); await sleep(5000); adb('wait-for-device'); console.log(adb('install', '-g', 'app.apk').trim()); adb('logcat', '-G', '16M');
    shell(START); await sleep(60000); shell(`am force-stop ${P}`);
    const dir = `/data/data/${P}/shared_prefs/`, file = dir + shell(`cd ${dir} && grep -l minimal_home_search_migrated *.xml`).trim().split('\n')[0];
    fs.writeFileSync('prefs.xml', shell(`cat ${file}`).replace(/<boolean name="web_engine_debug"[^>]*\/>/g, '').replace('</map>', '<boolean name="web_engine_debug" value="true" /></map>'));
    adb('push', 'prefs.xml', '/data/local/tmp/prefs.xml'); shell(`cat /data/local/tmp/prefs.xml > ${file}`); shell(START); await sleep(12000);
    console.log('@@ inicio ' + JSON.stringify(await counters())); // Without counters nothing below means anything.
    const total = { 1: {}, 2: {} }, loaded = { 1: 0, 2: 0 };
    for (const round of [1, 2]) for (const url of fs.readFileSync('scripts/sitios.txt', 'utf8').split('\n').filter(Boolean)) try {
        const before = await counters(), tab = await page(); await tab.go(url);
        let state = null; const begin = Date.now();
        const read = async () => JSON.parse(await tab.eval("JSON.stringify({host:location.host,ready:document.readyState,text:document.body?document.body.innerText.length:0,items:performance.getEntriesByType('resource').length})") || 'null');
        while (Date.now() - begin < 40000) { await sleep(1500); state = await read().catch(() => null); if (state?.ready === 'complete' && state.text > 500) break; }
        // Quiet for three seconds, scrolling as a reader does.
        for (let last = -1, i = 0; i < 6; i++) { await tab.eval('scrollBy(0, innerHeight)'); await sleep(3000); state = await read().catch(() => state); if (state?.items === last) break; last = state?.items; }
        const after = await counters(), diff = {}; tab.close();
        for (const k of ['hits', 'misses', 'us', 'evicted', 'sw', 'swsinsitio']) diff[k] = after[k] - before[k];
        const site = new URL(url).host, valid = !!state && state.ready === 'complete' && state.host.replace(/^www\./, '') === site.replace(/^www\./, '') && state.text > 500;
        console.log('@@ ' + JSON.stringify({ round, site, valid, ...state, ...diff, cacheBytes: after.bytes }));
        if (valid) { loaded[round]++; for (const k in diff) total[round][k] = (total[round][k] || 0) + diff[k]; }
    } catch (error) { console.log('@@ ' + JSON.stringify({ round, site: new URL(url).host, valid: false, error: String(error).slice(0, 120) })); if (!shell(`pidof ${P}`).trim()) { shell(START); await sleep(10000); } }
    for (const round of [1, 2]) console.log(`@@ visita ${round}: ${loaded[round]} webs válidas ` + JSON.stringify(total[round]));
    const frames = {}; for (const m of adb('logcat', '-d').matchAll(/PRECARGA (\w+) (\d+)/g)) frames[m[1]] = (frames[m[1]] || 0) + +m[2];
    console.log('@@ marcos que han adelantado vídeo y sus bytes ' + JSON.stringify(frames));
    const seen = {}; for (const l of adb('logcat', '-d', '-s', 'Contadores:W').split('\n')) { const m = /sinsitio (.*)/.exec(l); if (m) seen[m[1]] = (seen[m[1]] || 0) + 1; }
    Object.entries(seen).sort((a, b) => b[1] - a[1]).slice(0, 40).forEach(([k, n]) => console.log(`@@ sinsitio ${n} ${k}`));
    process.exit(Math.min(loaded[1], loaded[2]) >= 8 ? 0 : 1); // Two thirds of the pages, in both visits.
};
main().catch((error) => { console.error(error); process.exit(1); });
