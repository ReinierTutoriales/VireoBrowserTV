# VireoLumaTV identity

The owner approved the circular VireoFlux emblem and rounded reference outline for VireoLumaTV. The VireoLumaTV Browser wordmark and android tv caption remain from the unchanged approved-source.png. The original PNG stays outside the APK.

The generator draws the 390 px ring at (268, 274) on the 1280 × 548 outline. The 640 × 360 unit banner uses the same 0.45 scale as VireoFlux, with the 175.5 px ring at (152.6, 180). The wordmark is shifted right to clear the ring. emblem.properties supplies the shared geometry. Its ring and polygon come from ReinierTutoriales/VireoFlux-TV at commit 6a6cff4742a0422ee82724ae63985e1285f83a18, assets/brand/vireoflux-emblem.svg. The owner approved using this emblem on both applications.

Run python scripts/generate-brand-assets.py to regenerate, or pass --check to verify resource declarations and exported pixels. The build uses JDK image APIs and adds no runtime library.

- Legacy launcher uses a 48 dp vector with a 44 dp black disc and 36 dp emblem.
- Adaptive launcher uses a 65 dp emblem on a 108 dp layer.
- The 26 dp home icon uses the same vector geometry.
- About uses a 1280 × 548 transparent PNG with the reference outline at x=4, y=5, width=1272, height=538 and corner radius=190. Its layout preserves that aspect ratio.
- TV banner uses an opaque vector with a 640 × 360 viewport in a 160 × 90 dp layer-list wrapper. The launcher masks the full black canvas. Each lettering line keeps the scale and position of the approved artwork. The visible artwork spans 516 × 178 units at (65, 91), measured with the same green-channel threshold as the VireoFlux reference.

Emblems and the banner scale as vectors. wordmark.properties holds the lettering as outlines fitted to approved-source.png (owner request, 2026-12-22: the raster lettering showed grain and jagged edges in the launcher). Fitting tolerance is below one source pixel except where the artwork itself was irregular: the dots are exact circles and both letters d share the bowl of the a. About keeps the raster wordmark and its original resolution limits.

Official platform guidance is at https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines. Android builds and startup are checked by CI. Physical TV rendering remains a separate acceptance check.
