const fs = require('node:fs');
const assert = require('node:assert/strict');
const html = fs.readFileSync('app/src/main/assets/pages/home/index.html', 'utf8');
const warning = fs.readFileSync('app/src/main/assets/pages/warning-certificate.html', 'utf8');
assert.equal((warning.match(/<button\b/gi) ?? []).length, 1, 'TLS warning must offer only Back');
const vm = require('node:vm');
const back = warning.match(/id="back" autofocus data-home="\{\{homeUrl\}\}" onclick="([^"]+)"/);
assert.ok(back, 'TLS warning Back needs an internal fallback');
const config = fs.readFileSync('app/src/main/java/com/reiniertutoriales/vireobrowsertv/Config.kt', 'utf8');
const home = config.match(/const val HOME_PAGE_URL = "([^"]+)"/)[1];
for (const [length, expected] of [[1, [home]], [2, ['back']]]) {
    const destinations = [];
    vm.runInNewContext(`(function () { ${back[1]} }).call({ dataset: { home } })`, {
        home, history: { length, back: () => destinations.push('back') },
        location: { replace: url => destinations.push(url) },
    });
    assert.deepEqual(destinations, expected);
}
assert.doesNotMatch(warning, /VireoCertificate|trustCertificateOnce|id="proceed"/i);
const webviewRoot = 'app/src/main/java/com/reiniertutoriales/vireobrowsertv/webengine/webview/';
const client = fs.readFileSync(webviewRoot + 'BrowserWebViewClient.kt', 'utf8');
assert.match(client, /override fun onReceivedSslError[^\n]*\{\s*handler\.cancel\(\)/,
    'Certificate errors must cancel before updating UI or state');
assert.doesNotMatch(client, /handler\.proceed\(\)/);
assert.doesNotMatch(fs.readFileSync(webviewRoot + 'BrowserWebView.kt', 'utf8'),
    /VireoCertificate|approveCertificate/);
const engine = fs.readFileSync(webviewRoot + 'WebViewPageEngine.kt', 'utf8');
assert.doesNotMatch(engine, /shownCertificateError|approveCertificate/,
    'The address bar must not use the removed certificate approval state');

// Native Home keeps only a history/storage document in WebView: no DOM UI or startup request.
assert.match(html, /<body><\/body>/);
assert.doesNotMatch(html, /<(script|iframe|form|input|button|img|svg|link)\b/i);
assert.doesNotMatch(html, /\bon\w+\s*=|fetch\(|XMLHttpRequest|@import|url\s*\(/i);
const csp = html.match(/http-equiv="Content-Security-Policy" content="([^"]*)"/)[1];
assert.match(csp, /default-src 'none'/);
assert.match(csp, /form-action 'none'/);
assert.match(csp, /base-uri 'none'/);
// Both app-owned documents retain the black, system-font presentation.
for (const page of [html, warning]) {
    assert.match(page, /name="color-scheme" content="dark"/);
    assert.doesNotMatch(page, /prefers-color-scheme|color-scheme[^;<>]*light/);
    const body = Array.from(page.match(/<style[^>]*>([\s\S]*?)<\/style>/i)[1].matchAll(/([^{}]+)\{([^{}]*)\}/g)).find(match => match[1].trim() === 'body')[2];
    assert.match(body, /background:\s*#000(?:000)?\s*;/);
    assert.match(body, /sans-serif/);
}
assert.equal(fs.existsSync('app/src/main/assets/pages/home/home.js'), false);
console.log('Home document passed: no DOM UI, script, remote asset or network connection; native behavior covered by Android tests');
