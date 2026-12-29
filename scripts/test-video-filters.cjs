// The scripts of a page together, in the order the browser registers them, in a real Chromium: what
// reading a video ahead asks the servers for, seen from the servers. Usage: CHROME=<path> node <this>
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const fs = require('node:fs'), http = require('node:http'), os = require('node:os'), path = require('node:path');
const { asset } = require('./injected-asset.cjs');
const SCRIPTS = ['video_ahead.js', 'fullscreen_quiet.js', 'media_policy.js', 'window_open_decoy.js', 'adblock/page_filters.js'];
const POLICY = JSON.stringify({ block: ['av1'], maxHeight: 0 });
const chrome = process.env.CHROME || ['/usr/bin/google-chrome', '/opt/pw-browsers/chromium'].find((file) => fs.existsSync(file));
const wait = (ms) => new Promise((ok) => setTimeout(ok, ms));
/** Output format of adblock-rust's injected_script for our template resources. */
const rule = (name, ...args) => 'try {\n/*@VIREO@*/' + JSON.stringify([name, args.concat(Array.from({ length: 9 - args.length }, (_, i) => `{{${args.length + i + 1}}}`))]) + '/*@END@*/\n} catch ( e ) { }\n';

let asked = [];
const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': '*' };
const serve = (handler) => new Promise((ok) => { const server = http.createServer(handler).listen(0, '127.0.0.1', () => ok(server)); });
/** Every server notes who asked it for what. */
const answer = (name) => (request, response) => {
    const file = request.url.slice(1);
    if (request.method === 'OPTIONS') return response.writeHead(204, cors).end();
    if (file === 'page') return response.writeHead(200, { 'content-type': 'text/html' }).end('<!doctype html><video></video>');
    if (file.endsWith('.m3u8')) return response.writeHead(200, { ...cors, 'content-type': 'application/vnd.apple.mpegurl' })
        .end('#EXTM3U\n' + ['s0', 's1', 'preroll/s2', 's3', 's4'].map((s) => `#EXTINF:4,\n${s}.ts`).join('\n') + '\n#EXT-X-ENDLIST\n');
    if (file === 'favicon.ico') return response.writeHead(404).end(); // The browser's own, whenever it likes.
    asked.push({ server: name, file, key: request.headers['x-key'] });
    if (name === 'film' && file.startsWith('moved/') && file !== 'moved/s0.ts') return response.writeHead(302, { ...cors, location: `http://127.0.0.1:${other.address().port}/${file}` }).end();
    setTimeout(() => response.writeHead(200, { ...cors, 'cache-control': 'max-age=600' }).end(Buffer.alloc(100000)), file.startsWith('late/') ? 300 : 0);
};
let film, other;

async function browser() {
    const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'video-filters-'));
    const child = spawn(chrome, ['--headless=new', '--no-sandbox', '--disable-gpu', '--remote-debugging-port=0', `--user-data-dir=${profile}`, 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] });
    const address = await new Promise((ok, bad) => {
        let text = '';
        child.stderr.on('data', (part) => { text += part; const found = /ws:\/\/\S+/.exec(text); if (found) ok(found[0]); });
        child.on('exit', () => bad(new Error('Chromium did not start: ' + text)));
    });
    const socket = new WebSocket(address), waiting = new Map(), errors = [];
    await new Promise((ok) => { socket.onopen = ok; });
    let last = 0;
    socket.onmessage = ({ data }) => { const m = JSON.parse(data); if (m.method === 'Runtime.exceptionThrown') errors.push(m.params.exceptionDetails); waiting.get(m.id)?.(m); waiting.delete(m.id); };
    const send = (method, params = {}, sessionId) => new Promise((ok, bad) => {
        waiting.set(++last, (m) => m.error ? bad(new Error(method + ': ' + m.error.message)) : ok(m.result));
        socket.send(JSON.stringify({ id: last, method, params, sessionId }));
    });
    return { send, errors, close: () => { child.removeAllListeners('exit'); child.kill(); } };
}
/** Opens a page with these rules, plays a list as a player does and returns what the servers were asked for. */
async function play(chromium, { rules = '', folder = '', act = '' }) {
    const { browserContextId } = await chromium.send('Target.createBrowserContext');
    const { targetId } = await chromium.send('Target.createTarget', { url: 'about:blank', browserContextId });
    const { sessionId } = await chromium.send('Target.attachToTarget', { targetId, flatten: true });
    const send = (method, params) => chromium.send(method, params, sessionId);
    await send('Page.enable');
    await send('Runtime.enable');
    const bridge = `window.VireoBrowserTVApp={pageFilters:()=>${JSON.stringify(JSON.stringify({ script: rules }))},hiddenSelectors:()=>'[]'};`;
    for (const source of [bridge, ...SCRIPTS.map((name) => asset(name).replace('__VIREO_MEDIA_POLICY__', POLICY))])
        await send('Page.addScriptToEvaluateOnNewDocument', { source });
    await send('Page.navigate', { url: `http://127.0.0.1:${film.address().port}/page` });
    for (let ready = false; !ready;) {
        await wait(100);
        ready = (await send('Runtime.evaluate', { expression: "location.pathname === '/page' && document.readyState === 'complete'" })).result.value;
    }
    assert.deepEqual(chromium.errors, [], 'every script runs');
    asked = [];
    const { exceptionDetails } = await send('Runtime.evaluate', { awaitPromise: true, expression: `(async () => {
        const get = (url, key) => new Promise((ok) => { const x = new XMLHttpRequest(); x.open('GET', url); if (key) x.setRequestHeader('X-Key', key); x.onloadend = () => { x.responseText; ok(); }; x.send(); });
        const video = document.querySelector('video');
        ${act || `await get('/list.m3u8'); await get('/s0.ts');`} })()` });
    assert.equal(exceptionDetails, undefined);
    let count;
    do { count = asked.length; await wait(900); } while (asked.length !== count); // A busy machine takes longer.
    await chromium.send('Target.disposeBrowserContext', { browserContextId });
    return asked.map((a) => a.file);
}

(async () => {
    [film, other] = await Promise.all([serve(answer('film')), serve(answer('other'))]);
    const chromium = await browser();
    try {
        assert.deepEqual(await play(chromium, {}), ['s0.ts', 's1.ts', 'preroll/s2.ts', 's3.ts', 's4.ts'], 'without rules, the whole list');
        for (const rules of [rule('no-xhr-if', '/preroll/'), rule('no-fetch-if', '/preroll/'), rule('m3u-prune', '/preroll/', '.m3u8'),
            rule('trusted-replace-xhr-response', '/#EXTINF:[^\\n]+\\n[^\\n]*preroll\\/[^\\n]+/gms', '', '.m3u8')]) {
            const files = await play(chromium, { rules });
            assert.ok(files.includes('s4.ts'), 'the film is read ahead with ' + rules);
            assert.ok(!files.includes('preroll/s2.ts'), 'the ad is not with ' + rules);
        }
        await play(chromium, { act: `await get('/moved/list.m3u8'); await get('/moved/s0.ts', 'secret');` });
        assert.deepEqual(asked.filter((a) => a.server === 'other'), [], 'a key does not follow a redirection to another server');
        assert.ok(asked.some((a) => a.file === 'moved/s1.ts' && a.key === 'secret'), 'it was asked to the server of the player');
        assert.deepEqual(await play(chromium, { act: `await get('/late/list.m3u8'); const last = get('/late/s0.ts'); video.src = 'data:video/mp4,'; await new Promise((ok) => setTimeout(ok, 50)); video.removeAttribute('src'); video.load(); await last;` }),
            ['late/s0.ts'], 'nothing is read for a player that was closed');
        assert.ok((await play(chromium, { act: `await get('/list.m3u8'); const x = new XMLHttpRequest(); x.open('GET', '/s3.ts'); x.send(); await new Promise((ok) => setTimeout(ok, 0)); x.open('GET', '/s0.ts'); await new Promise((ok) => { x.onloadend = ok; x.send(); });` }))
            .includes('s1.ts'), 'a request object used again does not stop it');
        console.log('Video and filters together passed: rules on segments and on lists, redirections, closed player, reused requests');
    } finally { chromium.close(); film.close(); other.close(); }
    process.exit(0);
})().catch((error) => { console.error(error); process.exit(1); });
