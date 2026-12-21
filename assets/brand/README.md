# VireoLumaTV identity

The owner approved the circular VireoFlux emblem and rounded reference outline for VireoLumaTV. The VireoLumaTV Browser wordmark and android tv caption remain from the unchanged approved-source.png. The original PNG stays outside the APK.

The generator draws the 390 px ring at (268, 274) on the 1280 × 548 outline. At 640 × 360 the launcher ring has a diameter of 175.5 px at (152.6, 180). The wordmark is shifted right to clear the ring. emblem.properties supplies the shared geometry. Its ring and polygon come from ReinierTutoriales/VireoFlux-TV at commit 6a6cff4742a0422ee82724ae63985e1285f83a18, assets/brand/vireoflux-emblem.svg. The owner approved using this emblem on both applications.

Run python scripts/generate-brand-assets.py to regenerate, or pass --check to verify resource declarations and exported pixels. The build uses JDK image APIs and adds no runtime library.

- Legacy launcher uses a 48 dp vector with a 44 dp black disc and 36 dp emblem.
- Adaptive launcher uses a 65 dp emblem on a 108 dp layer.
- The 26 dp home icon uses the same vector geometry.
- About uses a 1280 × 548 transparent PNG with the reference outline at x=4, y=5, width=1272, height=538 and corner radius=190. Its layout preserves that aspect ratio.
- TV banner is a standalone opaque VectorDrawable, 160 × 90 dp with a 320 × 180 viewport. Android TV owns the card mask. Only About has a transparent rounded outline.

The banner uses the owner’s VireoFlux layout and TV badge at the revision above. The ring supplies the V. The remaining text is “ireoLuma” in Google Sans Flex (OFL, google/fonts commit 1179807583d55291a13604e30b6affd988d08bb4, opsz 24, wdth 100, ROND 0, slnt 0, wght 700). Use the reference text_path with baseline (123.775, 96.75), advance 166.725 and vertical stretch 1.1 times the ratio of the advances of “ireoLuma” and “ireoFlux” to preserve the reference cap height. Only outlines are shipped. About retains its original raster lettering.

Official platform guidance is at https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines. Android builds and startup are checked by CI. Physical TV rendering remains a separate acceptance check.
