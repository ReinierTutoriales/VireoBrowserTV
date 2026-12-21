# VireoLumaTV identity

The owner approved the circular VireoFlux emblem and rounded reference outline for VireoLumaTV. The VireoLumaTV Browser wordmark and android tv caption remain from the unchanged approved-source.png. The original PNG stays outside the APK.

The exact approved composite lives in app/src/main/res/drawable-xxxhdpi/brand_lockup.png. Its SHA-256 is checked before exporting the TV banner. The generator never redraws its letters or contours. emblem.properties supplies the standalone Android vectors. Its ring and polygon come from ReinierTutoriales/VireoFlux-TV at commit 6a6cff4742a0422ee82724ae63985e1285f83a18, assets/brand/vireoflux-emblem.svg. The owner approved using this emblem on both applications.

Run python scripts/generate-brand-assets.py to regenerate, or pass --check to verify resource declarations and exported pixels. The build uses JDK image APIs and adds no runtime library.

- Legacy launcher uses an 80 dp vector with a centered emblem.
- Adaptive launcher keeps its artwork inside the 66 dp safe circle.
- The 26 dp home icon uses the same vector geometry.
- About uses a 1280 × 548 transparent PNG with the reference outline at x=4, y=5, width=1272, height=538 and corner radius=190. Its layout preserves that aspect ratio.
- TV banner uses a transparent 640 × 360 PNG at xxxhdpi, corresponding to 160 × 90 dp. Alpha preserves the approved rounded outline within the launcher card. Artwork keeps 5% horizontal clearance.

Standalone emblems scale as vectors. The wordmark remains raster artwork and retains the limits of its original resolution. No sharpened or reconstructed lettering is used.

Official platform guidance is at https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines. Android builds and startup are checked by CI. Physical TV rendering remains a separate acceptance check.
