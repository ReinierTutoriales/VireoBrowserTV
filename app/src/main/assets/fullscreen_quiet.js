// While something is in fullscreen the rest of its page is covered but keeps being drawn: one moving
// ad behind a film makes the TV redraw the whole screen 60 times a second. Hidden, it costs nothing;
// sizes and positions do not change, so the page finds everything in place when it comes back.
(function () {
    'use strict';
    var shared = __VIREO_SHARED__;
    // A constructed sheet: pages can forbid style elements in their security policy.
    if (shared.quiet || !('fullscreenElement' in document) || !('adoptedStyleSheets' in document)) return;
    shared.quiet = true;
    // Inherited, so what the player shows or hides inside itself stays as it was. Dialogs and popovers
    // can be above the fullscreen element. One rule each: an unknown selector drops its whole rule.
    var css = 'html{visibility:hidden!important}:fullscreen{visibility:visible!important}' +
        'dialog:modal{visibility:visible!important}:popover-open{visibility:visible!important}';
    var sheet = null;
    function others() { return Array.from(document.adoptedStyleSheets).filter(function (one) { return one !== sheet; }); }
    document.addEventListener('fullscreenchange', function () {
        try {
            if (document.fullscreenElement) {
                if (!sheet) { sheet = new CSSStyleSheet(); sheet.replaceSync(css); }
                document.adoptedStyleSheets = others().concat(sheet);
            } else if (sheet) document.adoptedStyleSheets = others();
        } catch (_) {}
    }, true);
})();
