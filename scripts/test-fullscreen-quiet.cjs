// Runs fullscreen_quiet.js: what covers the page in fullscreen, and that nothing of it stays afterwards.
const assert = require('node:assert/strict');
const vm = require('node:vm');
const { asset } = require('./injected-asset.cjs');

const own = { page: true };
let change;
const document = { fullscreenElement: null, adoptedStyleSheets: [own], addEventListener: (type, run) => { assert.equal(type, 'fullscreenchange'); change = run; } };
const context = vm.createContext({ document, CSSStyleSheet: class { replaceSync(text) { this.text = text; } } });
context.window = context;
vm.runInContext(asset('fullscreen_quiet.js'), context);
const enter = (element) => { document.fullscreenElement = element; change(); };

enter({});
assert.equal(document.adoptedStyleSheets.length, 2);
assert.equal(document.adoptedStyleSheets[0], own, 'the page keeps its own sheets');
const { text } = document.adoptedStyleSheets[1];
assert.match(text, /html\{visibility:hidden!important\}:fullscreen\{visibility:visible!important\}/);
assert.ok(!/display|animation|transform/.test(text), 'nothing that moves the page or fires its events');
enter({});
assert.equal(document.adoptedStyleSheets.length, 2, 'fullscreen inside fullscreen adds nothing');
enter(null);
assert.deepEqual([...document.adoptedStyleSheets], [own], 'and nothing stays after it');
document.adoptedStyleSheets = [];
enter({}); document.adoptedStyleSheets = [own]; enter(null);
assert.deepEqual([...document.adoptedStyleSheets], [own], 'even when the page changes its sheets meanwhile');
console.log('Fullscreen quiet checks passed');
