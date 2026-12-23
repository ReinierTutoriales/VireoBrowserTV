# VireoBrowserTV identity

The owner approved this logo on 2026-12-23 for the three Vireo applications: a ring around a folded V with a play mark, followed by the rest of the name in white letters drawn with one round stroke. The emblem is the letter V, so the lettering is "ireoBrowser", with "TV" on the line below in four strokes of different colours. Letter size, stroke and margins are the same in the three applications. The application label is VireoBrowserTV. It replaces the VireoLumaTV Browser artwork, which remains in the Git history.

Run `python scripts/generate-brand-assets.py` to regenerate every resource, or pass `--check` to verify them. It needs only Python. The letters are the `LETTERS` table of the script; no font is used.

- `vireobrowser-logo.svg`: 1280 × 480 card with transparent rounded corners, used in the README.
- About: the same card as a vector, 480 × 180 dp.
- TV banner: 160 × 90 dp vector (320 × 180 viewport), opaque to every edge so that the launcher applies its own mask. The name and "TV" take three lines so that the emblem is 144 of the 180 units high.
- Adaptive launcher: 70 dp ring on a 108 dp layer. Android TV never clips the inner 72 dp. The monochrome layer has the same silhouette in one colour.
- Legacy launcher: 47 dp ring on a 48 dp vector. The home favicon is 26 dp. Both leave out the facets and the inner line, which blur at that size.

Gradients in vectors need API 24, the minimum of this application.

Official platform guidance is at https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines. Physical TV rendering remains a separate acceptance check.
