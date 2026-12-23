# VireoBrowserTV identity

- Application label: **VireoBrowserTV**. Repository, identifiers and APK file names use the same name since 2026-12-23.
- Platforms: Android TV, Google TV and compatible TV boxes, API 24+.
- Maintainer: **ReinierTutoriales**.
- Repository: https://github.com/ReinierTutoriales/VireoBrowserTV
- Application namespace and generic installation ID: `com.reiniertutoriales.vireobrowsertv`.
- The FOSS installation ID adds `.foss`.
- Application class: `VireoBrowserTVApp`.
- Local home origin: `https://vireobrowsertv.invalid/appcontent/home/`, served from packaged assets.

The application license is MIT; component notices are in `NOTICE.md` and `licenses/`.
About links to this repository, its license and privacy policy.
The generic variant checks this repository's latest release and verifies signed
checksums and the APK certificate before installation. Google and FOSS variants
do not use the built-in updater.

Installations of `com.reiniertutoriales.vireolumatv` (3.1.12 and earlier) are a different
application for Android: they do not update to this one and their data is not transferred.

Keep the installation ID and release certificate stable to preserve Android update
compatibility. A differently signed installation cannot be updated in place.

The launcher icon uses the ring-and-V emblem; the banner and About use the full approved logo.
All of them are vectors, so they are drawn at the resolution of each screen. The banner is
160 × 90 dp, opaque to every edge. See `assets/brand/README.md`.
Publication screenshots must show an actual build.
See `ASSET_PROVENANCE.md` for the maintainer's artwork declaration.
