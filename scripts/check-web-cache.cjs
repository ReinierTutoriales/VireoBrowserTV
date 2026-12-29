// Checks the size of the web cache in the installed app on a disposable, rooted emulator whose WebView
// is 151 or newer. A local page downloads 90 files of 1 MB; the server counts what each visit requests.
// Usage: node check-web-cache.cjs <published apk> <candidate apk>
const { execFileSync } = require('node:child_process');
const { randomBytes } = require('node:crypto');
const http = require('node:http');
const PACKAGE = 'com.reiniertutoriales.vireobrowsertv', FILES = 90, PORT = 8099, FILL = '/data/local/tmp/fill';
const MAIN = '.activity.main.MainActivity';
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const adb = (...args) => {
    try { return execFileSync('adb', args, { encoding: 'utf8', timeout: 120000, maxBuffer: 1 << 26 }); }
    catch (error) { return 'ERR ' + String(error.stdout || '') + String(error.message).slice(0, 300); }
};
const shell = (command) => adb('shell', command);
const print = (value) => console.log('@@J ' + JSON.stringify(value));
let served = 0, done = () => {};
http.createServer((request, response) => {
    const path = request.url.split('?')[0];
    if (path === '/page') return response.writeHead(200, { 'content-type': 'text/html', 'cache-control': 'no-store' }).end(
        `<h1>Cache</h1><script>(async () => { let failed = 0; for (let i = 0; i < ${FILES}; i++) try { await (await fetch('/file' + i)).arrayBuffer(); } catch { failed++; }
        await fetch('/done?' + failed, { cache: 'no-store' }); document.body.append('done'); })()</script>`);
    if (path === '/done') { response.writeHead(204, { 'cache-control': 'no-store' }).end(); return done(Number(request.url.split('?')[1])); }
    if (!path.startsWith('/file')) return response.writeHead(404).end();
    served++;
    response.writeHead(200, { 'content-type': 'application/octet-stream', 'cache-control': 'max-age=86400' }).end(randomBytes(1 << 20));
}).listen(PORT, '127.0.0.1');
const caches = () => Object.fromEntries(shell(`find /data/data/${PACKAGE} -type d -name 'HTTP Cache' -exec du -sm {} +`).split('\n')
    .map((line) => line.trim().split('\t')).filter((parts) => parts[1]).map(([mb, dir]) => [dir.replace(`/data/data/${PACKAGE}/`, ''), Number(mb)]));
const freeMb = () => Math.round(Number(shell('df -k /data | tail -1').trim().split(/\s+/)[3]) / 1024);
const settings = () => shell(`grep -ohE '"[a-z_]*(cache|quota)[a-z_.]*":[^,}]*' /data/data/${PACKAGE}/app_webview/Default/Preferences`).trim().split('\n').slice(0, 8);
let visits = 0;
/** A visit in a new process: how many of the files had to be downloaded, and the size of the cache afterwards. */
async function visit(name, activity = MAIN) {
    shell(`am force-stop ${PACKAGE}`); await sleep(1500);
    shell('logcat -c'); served = 0;
    const finished = new Promise((ok) => { done = ok; });
    const start = shell(`am start -W -n ${PACKAGE}/${activity} -d http://127.0.0.1:${PORT}/page?${++visits}`);
    const failed = await Promise.race([finished, sleep(60000).then(() => 'timeout')]);
    await sleep(12000); // Evictions and the cache index are written in the background.
    const row = { name, downloaded: served, failed, caches: caches(), freeMb: freeMb(), settings: settings() };
    print(row);
    if (failed) {
        shell('uiautomator dump /data/local/tmp/ui.xml');
        print({ screen: (shell('cat /data/local/tmp/ui.xml').match(/(text|resource-id)="[^"]+"/g) || []).slice(0, 40) });
        for (const line of shell("logcat -d -v time | grep -iE 'chromium|cr_|AndroidRuntime|DEBUG|ANR|VireoBrowser|WebViewNetwork|WebViewFactory' | tail -60").split('\n')) console.log('LOG ' + line.slice(0, 300));
    }
    return row;
}
async function install(apk) {
    shell(`pm uninstall ${PACKAGE}`); print({ apk, install: adb('install', '-g', apk).trim().slice(-80) });
}
const main = (row) => Object.entries(row.caches).filter(([dir]) => !/incognito/i.test(dir)).reduce((n, [, mb]) => Math.max(n, mb), 0);
const hidden = (row) => Object.entries(row.caches).filter(([dir]) => /incognito/i.test(dir)).reduce((n, [, mb]) => Math.max(n, mb), 0);
(async () => {
    // This Chromium build checks assertions that a published WebView leaves out, and one of them fails when a
    // page needs WebView while its asynchronous start is still running (StartupTasksRunner). Start it in one go.
    shell("echo '_ --webview-run-startup-tasks-sync' > /data/local/tmp/webview-command-line; chmod 644 /data/local/tmp/webview-command-line");
    adb('reverse', `tcp:${PORT}`, `tcp:${PORT}`);
    print({ webview: /Current WebView package.*/.exec(shell('dumpsys webviewupdate'))?.[0], freeMb: freeMb() });
    const [published, candidate] = process.argv.slice(2), rows = {};
    await install(published);
    await visit('publicada 1'); rows.published = await visit('publicada 2');
    await install(candidate);
    rows.first = await visit('candidata 1'); rows.second = await visit('candidata 2');
    shell(`fallocate -l ${freeMb() - 600}M ${FILL}`);
    await visit('poco espacio 1'); rows.low = await visit('poco espacio 2');
    shell(`rm -f ${FILL}`);
    await visit('espacio recuperado 1'); rows.back = await visit('espacio recuperado 2');
    // As the menu does: the setting is saved and the main window opens the private one, in its own process.
    shell(`am force-stop ${PACKAGE}`); await sleep(1500);
    shell(`sed -i -e '/name="incognito_mode"/d' -e 's#</map>#<boolean name="incognito_mode" value="true" /></map>#' /data/data/${PACKAGE}/shared_prefs/main.xml.xml`);
    rows.private = await visit('privado');
    print({ processes: shell('ps -A -o NAME').split('\n').filter((name) => name.startsWith(PACKAGE)) });
    const checks = {
        'todas las visitas completas': Object.values(rows).every((row) => row.failed === 0),
        'la publicada descarga otra vez casi todo': rows.published.downloaded > FILES / 2,
        'la candidata no descarga nada en la segunda visita': rows.second.downloaded === 0 && main(rows.second) >= FILES,
        'el modo privado conserva el tamaño de WebView': hidden(rows.private) > 0 && hidden(rows.private) < 60,
        'con poco espacio vuelve al tamaño de WebView': rows.low.freeMb < 1024 && main(rows.low) < 60 && rows.low.downloaded > FILES / 2,
        'al recuperar espacio vuelve a ampliarse': rows.back.downloaded === 0,
    };
    print({ SUMMARY: checks });
    process.exit(Object.values(checks).every(Boolean) ? 0 : 1);
})();
