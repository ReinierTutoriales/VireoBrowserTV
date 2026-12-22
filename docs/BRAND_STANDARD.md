# VireoLumaTV identity

- Product and application label: **VireoLumaTV**.
- Platforms: Android TV, Google TV and compatible TV boxes, API 24+.
- Maintainer: **ReinierTutoriales**.
- Repository: https://github.com/ReinierTutoriales/VireoLumaTV-browser
- Application namespace and generic installation ID: `com.reiniertutoriales.vireolumatv`.
- The FOSS installation ID adds `.foss`.
- Application class: `VireoLumaTVApp`.
- Local home origin: `https://vireolumatv.invalid/appcontent/home/`, served from packaged assets.

The application license is MIT; component notices are in `NOTICE.md` and `licenses/`.
About links to this repository, its license and privacy policy.
The generic variant checks this repository's latest release and verifies signed
checksums and the APK certificate before installation. Google and FOSS variants
do not use the built-in updater.

Keep the installation ID and release certificate stable to preserve Android update
compatibility. A differently signed installation cannot be updated in place.

The launcher uses the ring-and-V emblem; the banner and About use the full approved artwork.
The full-bleed opaque black banner is a vector (640 × 360 viewport), so its lettering is drawn at the launcher's own size. The wrapper declares 160 × 90 dp and fills the launcher bounds.
Exports retain the original gradients and aspect ratio; see `assets/brand/README.md`.
Publication screenshots must show an actual build.
See `ASSET_PROVENANCE.md` for the maintainer's artwork declaration.
