# VireoLumaTV identity

The owner approved this logo on 2026-12-22 for the three Vireo applications: a ring around a folded V with a play mark, the application name in white and "Android TV" in cyan, in Google Sans Flex Bold. It replaces the VireoLumaTV Browser artwork, which remains in the Git history.

Run `python scripts/generate-brand-assets.py` to regenerate every resource, or pass `--check` to verify them. It needs only Python. `lettering.json` holds the outlines of the letters; `--font` rebuilds it from the pinned Google Sans Flex file with fontTools and uharfbuzz. The font is under the SIL Open Font License 1.1 and is not packaged in the application.

- `vireoluma-logo.svg`: 1280 × 480 card with transparent rounded corners, used in the README.
- About: the same card as a vector, 480 × 180 dp.
- TV banner: 160 × 90 dp vector (320 × 180 viewport), opaque to every edge so that the launcher applies its own mask. The name takes two lines so that the emblem is 140 of the 180 units high.
- Adaptive launcher: 70 dp ring on a 108 dp layer. Android TV never clips the inner 72 dp. The monochrome layer has the same silhouette in one colour.
- Legacy launcher: 47 dp ring on a 48 dp vector. The home favicon is 26 dp. Both leave out the facets and the inner line, which blur at that size.

Gradients in vectors need API 24, the minimum of this application.

"Android TV" is a trademark of Google. Its [brand guidelines](https://developer.android.com/distribute/tools/promote/brand) ask for prior approval to use it to market a product.

Official platform guidance is at https://developer.android.com/design/ui/tv/guides/system/tv-app-icon-guidelines. Physical TV rendering remains a separate acceptance check.
