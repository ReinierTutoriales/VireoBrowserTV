# Adblock verification

The application uses the Rust engine pinned in `native/adblock-jni/Cargo.lock`
through `RustAdblock` and the JNI bridge in `native/adblock-jni/src/lib.rs`.
The engine and bridge retain their MPL 2.0 terms; see `NOTICE.md`.

Request classification, filter downloads, cache publication, per-tab settings,
redirect resources and page injections must be checked against the current source
and tests. Dated reports under `docs/audit/` describe their recorded source revisions;
they are not a list of changes to apply again.

CI runs unit tests, lint, debug and minified release builds, and APK content audits.
The package audit checks retired resources, namespace residue and agreement between
reviewed source assets and packaged files. It does not measure blocking performance
or determine authorship.

Validate the released APK across Android TV, Google TV and compatible TV boxes: legitimate playback and downloads,
blocking on/off, per-site exceptions, offline startup after list updates, D-pad
focus and renderer recovery. Record device, WebView provider, APK/source SHA,
page conditions, load times and app/renderer memory before comparing results.
Previous device measurements remain evidence only for their measured builds and conditions.

## Rule updates and budgets

HTTP validators track downloaded text, not compiled rules. Each compiled network
or popup cache records the generation of its ordered text and trust flags.
A later HTTP 304 retries a generation that failed to compile. If popup
preparation fails, a working pair of main and popup rules stays active. On
restart a popup cache or empty marker must match the main engine generation;
if it does not, matching local text can rebuild it without network access.
Sub-list composition enforces the same per-list limit as recovery
and shares a combined budget across subscriptions.

The default lists are refreshed daily; Quick fixes alone can be revalidated
after eight hours. No fetch is scheduled in the background. Changing blocking
globally applies to new requests immediately; reloading to clear an existing
document's styles and scriptlets is an explicit choice.

The VIRO2 container keeps the same layout. DAT v10 replaces v9.
The bridge reads the main section into an owned buffer and transfers it
to the engine, which can use aligned data directly. Earlier DAT versions
require rebuilding from saved rules.

## Filter syntax and upstream

- The pinned engine is **adblock-rust 0.13.11**; the APK includes a generated
  license inventory for the Android build graph, with runtime and build entries
  labeled separately. The source version comes from Cargo.lock, not from a
  second version string in the notice.
- [Hostname anchors](https://github.com/brave/adblock-rust/pull/783) now check later
  occurrences after a partial label match. `hostname_boundary.rs` covers both cases.
- The Kotlin bridge uses a separate small engine for popup/popunder requests.
  Mixed document/popup filters keep their explicit document rule in the main
  engine; a popup-only exception never changes document filtering. Brave's
  [native popup type](https://github.com/brave/adblock-rust/pull/759) and
  the [regex-set memory change](https://github.com/brave/adblock-rust/pull/714)
  are development work.
  Neither is present in 0.13.11. Revisit the adapter after a stable update
  preserves the opener, mixed types, popunders, and legitimate links.
- Scoped rules preserve precedence across the main and auxiliary engines.
  The parser routes lines in one pass and shares one redirect/scriptlet
  resource table across the native engines of a generation.
- Chrome WebView does not expose the response-rewriting surface of an extension.
  The bridge returns allow/block/local replacement, not rewritten URLs, modified
  CSP or response headers. It does not apply HTML filters or every uBO scriptlet.
  The dedicated YouTube script is separate; no blanket blocking or speed claim
  follows from a passing build.

## DOM regression coverage

`scripts/test-page-filters.cjs` covers frames moved out of a consumed `DocumentFragment`,
preserving legitimate same-origin frames and skipping inaccessible cross-origin frames.
Clipboard copy/cut checks the selected substring of a focused input or textarea, with
document selection as fallback; partial selections and `excludeMatches` remain covered.
These are deterministic fixtures, not physical WebView validation.

DOM behavior: https://dom.spec.whatwg.org/#concept-node-insert
Text selections: https://html.spec.whatwg.org/multipage/form-control-infrastructure.html#textFieldSelection

## WebView and uBlock Origin review, 2026-11-28

In uBlock Origin 1.77.4 the DOM surveyor queues a scan when work is pending,
deduplicates nodes and queries new names in batches. VireoLumaTV already splits
subtree walks into bounded slices and caches native request verdicts per rule
generation. The local surveyor now reads each changed element once per observer
delivery and schedules a timer only for queued roots or previously unseen names.
Duplicate notifications cannot exhaust the 256-root queue.

In the synthetic regression, 100 attribute records for one element require one
class read instead of 100. The bridge still receives one lookup for the new class
and ID. Initialization and a later delivery containing only known names each go
from one queued timer to zero. The fixture also checks that a duplicate at 256
queued roots avoids a document walk while a 257th distinct root still triggers
the bounded fallback. These counts describe work in the fixture.

uBlock Origin can stop surveying after five minutes and 256 consecutive misses.
VireoLumaTV keeps its observer active so advertisements added later in long-lived
pages can still be found. The extension captures requests through
`webRequest`. Android WebView exposes interception callbacks with different
coverage, including callback delivery only for the initial URL of a redirect.
The extension's network path is therefore outside this port.

The existing async WebView startup, single live tab, renderer recovery and
memory-pressure cache eviction remain the baseline. Measure cold and warm
navigation, renderer and host PSS, and DOM activity on the same WebView provider
before attributing any end-to-end speed or memory change. Speculative loading
would also need an origin policy and a joint app-plus-renderer memory budget.

- [uBlock Origin 1.77.4 DOM surveyor](https://github.com/gorhill/uBlock/blob/1.77.4/src/js/contentscript.js)
- [uBlock Origin 1.77.4 network interception](https://github.com/gorhill/uBlock/blob/1.77.4/src/js/traffic.js)
- [Android WebView interception contract](https://developer.android.com/reference/android/webkit/WebViewClient#shouldInterceptRequest(android.webkit.WebView,%20android.webkit.WebResourceRequest))
- [Android WebView startup](https://developer.android.com/develop/ui/views/layout/webapps/optimize-webview-startup)
- [Android WebView memory](https://developer.android.com/develop/ui/views/layout/webapps/manage-webview-memory)
- [Android WebView speculative loading](https://developer.android.com/develop/ui/views/layout/webapps/speculative-loading)
