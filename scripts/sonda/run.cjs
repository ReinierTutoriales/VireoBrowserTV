// What does Android WebView tell an app about each request, and which type was it really?
// Joins the app's notes (headers) with the page's own network log (true type). Prints "@@J" lines.
const { execFileSync } = require('node:child_process');
const http = require('node:http');
const fs = require('node:fs');
const WebSocket = globalThis.WebSocket || require('ws');
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));
const adb = (...args) => { try { return execFileSync('adb', args, { encoding: 'utf8', timeout: 60000, maxBuffer: 1 << 28 }); } catch (e) { return 'ERR ' + String(e.message).slice(0, 200); } };
const print = (value) => console.log('@@J ' + JSON.stringify(value));
const notes = () => adb('shell', 'cat /data/data/test.sonda/files/requests.jsonl').split('\n').filter((l) => l.startsWith('{')).map((l) => { try { return JSON.parse(l); } catch (_) { return null; } }).filter(Boolean);
const PAGE = `<!doctype html><meta charset=utf-8><title>t</title><body><a id=a href="/clicked" ping="http://localhost:8080/ping-link">x</a><script>
const X = 'http://localhost:8080/';
async function all() {
  const out = {}, wait = (ms) => new Promise((ok) => setTimeout(ok, ms));
  navigator.sendBeacon('/beacon-same', 'x');
  navigator.sendBeacon(X + 'beacon-text', 'x');
  navigator.sendBeacon(X + 'beacon-form', new URLSearchParams('a=1'));
  navigator.sendBeacon(X + 'beacon-json', new Blob(['{}'], { type: 'application/json' }));
  navigator.sendBeacon(X + 'beacon-empty');
  const go = (u, o) => fetch(X + u, o).catch(() => 0);
  go('fetch-get'); go('fetch-nocors', { mode: 'no-cors' }); go('fetch-post', { method: 'POST', body: 'x' });
  go('fetch-post-nocors', { method: 'POST', mode: 'no-cors', body: 'x' });
  go('fetch-keepalive', { method: 'POST', mode: 'no-cors', body: 'x', keepalive: true });
  go('fetch-noreferrer', { referrerPolicy: 'no-referrer' });
  const x = new XMLHttpRequest(); x.open('POST', X + 'xhr-post'); x.send('x');
  const s = document.createElement('script'); s.src = X + 'script-noext'; document.head.append(s);
  const l = document.createElement('link'); l.rel = 'stylesheet'; l.href = X + 'style-noext'; document.head.append(l);
  new Image().src = X + 'image-noext';
  const f = document.createElement('iframe'); f.src = X + 'frame-noext'; document.body.append(f);
  const v = document.createElement('video'); v.src = X + 'video-noext'; document.body.append(v);
  try { const w = new WebSocket('ws://localhost:8080/socket'); w.onerror = () => { out.socket = 'error'; }; w.onopen = () => { out.socket = 'open'; }; } catch (e) { out.socket = String(e); }
  const w = new Worker(URL.createObjectURL(new Blob(['fetch("' + X + 'worker-fetch").catch(()=>0)'])));
  try {
    await navigator.serviceWorker.register('/sw.js'); await navigator.serviceWorker.ready; await wait(1500);
    if (!navigator.serviceWorker.controller) out.sw = 'uncontrolled'; else out.sw = 'controlled';
    for (const u of ['sw-page-cors', 'sw-page-noref']) go(u, u.endsWith('noref') ? { referrerPolicy: 'no-referrer' } : {});
    new Image().src = X + 'sw-page-image';
    const s2 = document.createElement('script'); s2.src = X + 'sw-page-script'; document.head.append(s2);
    navigator.sendBeacon(X + 'sw-page-beacon', 'x');
  } catch (e) { out.sw = String(e); }
  const b = document.createElement('iframe'); document.body.append(b);
  const extra = (w) => Object.getOwnPropertyNames(w).filter((n) => /sonda/i.test(n));
  out.bridge = { window: extra(window), blank: extra(b.contentWindow) };
  delete window.puenteDeSonda; const c = document.createElement('iframe'); document.body.append(c);
  out.afterDelete = { window: extra(window), blank: extra(c.contentWindow) };
  delete c.contentWindow.puenteDeSonda; out.afterFrameDelete = extra(c.contentWindow);
  await wait(3000); return out;
}
</script>`;
const SW = `self.oninstall = () => self.skipWaiting(); self.onactivate = (e) => e.waitUntil(clients.claim().then(() => { const X = 'http://localhost:8080/';
fetch(X + 'sw-own-cors').catch(()=>0); fetch(X + 'sw-own-nocors', { mode: 'no-cors' }).catch(()=>0); fetch(X + 'sw-own-noref', { referrerPolicy: 'no-referrer' }).catch(()=>0); }));
self.onfetch = (e) => { if (e.request.url.includes('sw-page')) e.respondWith(fetch(e.request)); };`;
(async () => {
    http.createServer((q, r) => {
        const cors = { 'Access-Control-Allow-Origin': '*', 'Cache-Control': 'no-store' };
        if (q.url === '/page') { r.writeHead(200, { 'Content-Type': 'text/html' }); return r.end(PAGE); }
        if (q.url === '/sw.js') { r.writeHead(200, { 'Content-Type': 'text/javascript' }); return r.end(SW); }
        if (q.url !== '/favicon.ico') print({ step: 'server', url: q.url, method: q.method, headers: q.headers });
        r.writeHead(200, { ...cors, 'Content-Type': q.url.includes('script') ? 'text/javascript' : q.url.includes('style') ? 'text/css' : 'text/plain' }); r.end('');
    }).listen(8080);
    adb('reverse', 'tcp:8080', 'tcp:8080');
    adb('shell', 'am start -W -n test.sonda/.Sonda'); await sleep(8000);
    const pid = adb('shell', 'pidof test.sonda').trim();
    adb('forward', 'tcp:9444', `localabstract:webview_devtools_remote_${pid}`);
    print({ step: 'version', v: await (await fetch('http://127.0.0.1:9444/json/version')).json() });
    const target = (await (await fetch('http://127.0.0.1:9444/json/list')).json()).find((t) => t.type === 'page');
    const socket = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((ok, bad) => { socket.onopen = ok; socket.onerror = bad; });
    let next = 1; const waiting = new Map(); let types = new Map(), sockets = [];
    socket.onmessage = (event) => {
        const m = JSON.parse(event.data);
        if (m.id) { waiting.get(m.id)?.(m); waiting.delete(m.id); }
        else if (m.method === 'Network.requestWillBeSent') types.set(m.params.request.url, [m.params.type, m.params.request.method, m.params.documentURL]);
        else if (m.method === 'Network.webSocketCreated') sockets.push(m.params.url);
    };
    const send = (method, params = {}) => new Promise((ok) => { const id = next++; const t = setTimeout(() => ok({}), 40000); waiting.set(id, (m) => { clearTimeout(t); ok(m.result || m); }); socket.send(JSON.stringify({ id, method, params })); });
    await send('Network.enable'); await send('Page.enable');
    await send('Page.navigate', { url: 'http://127.0.0.1:8080/page' }); await sleep(3000);
    print({ step: 'page', r: await send('Runtime.evaluate', { expression: 'all()', awaitPromise: true, returnByValue: true }) });
    await send('Runtime.evaluate', { expression: 'a.click()', userGesture: true }); await sleep(2000);
    for (const n of notes()) print({ step: 'note', ...n, type: types.get(n.url)?.[0] });
    let seen = notes().length;
    for (const site of fs.readFileSync('scripts/sonda/sites.txt', 'utf8').split('\n').map((s) => s.trim()).filter(Boolean)) {
        types = new Map(); sockets = [];
        await send('Page.navigate', { url: site }); await sleep(15000);
        await send('Runtime.evaluate', { expression: 'scrollTo(0, 3000)' }); await sleep(5000);
        const all = notes(), mine = all.slice(seen); seen = all.length;
        const rows = mine.map((n) => { const h = Object.fromEntries(Object.entries(n.headers).map(([k, v]) => [k.toLowerCase(), v]));
            return [n.url.slice(0, 300), n.method, n.worker ? 1 : 0, types.get(n.url)?.[0] || '', h.accept || '', (h.referer || '').slice(0, 120), h['content-type'] || '', h['sec-fetch-dest'] || '', h['sec-fetch-mode'] || '', h.origin || '', n.main ? 1 : 0]; });
        for (let i = 0; i < rows.length; i += 20) print({ step: 'site', site, rows: rows.slice(i, i + 20) });
        const unseen = [...types].filter(([u, t]) => /^https?:/.test(u) && !mine.some((n) => n.url === u)).map(([u, t]) => [t[0], t[1], u.slice(0, 200)]);
        print({ step: 'unseen', site, total: types.size, sockets, unseen: unseen.slice(0, 40), count: unseen.length });
    }
    process.exit(0);
})();
