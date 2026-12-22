#!/usr/bin/env python3
"""Generate Android vectors and the About PNG from the approved wordmark and shared emblem."""
import argparse
import hashlib
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent.parent
ANDROID = "http://schemas.android.com/apk/res/android"


def parse(data):
    return dict(line.split("=", 1) for line in data.decode("utf-8").splitlines()
        if line and not line.startswith("#"))


def generate():
    emblem = (ROOT / "assets/brand/emblem.properties").read_bytes()
    if hashlib.sha256(emblem).hexdigest() != "3cf691e5ad73b8d5b31abf5749e0fa71bd7f8efe51d2586889216f8e2483ed20":
        raise SystemExit("Review changes to the approved circular emblem before generating icons")
    properties = parse(emblem)
    c, outer, inner = (int(properties[key]) for key in ("center", "outer", "inner"))
    ring = (f"M{c-outer},{c}a{outer},{outer} 0 1,0 {outer*2},0"
            f"a{outer},{outer} 0 1,0 {-outer*2},0Z"
            f"M{c-inner},{c}a{inner},{inner} 0 1,1 {inner*2},0"
            f"a{inner},{inner} 0 1,1 {-inner*2},0Z")
    points = list(map(int, properties["points"].split(",")))
    mark = "M" + "L".join(f"{x},{y}" for x, y in zip(points[::2], points[1::2])) + "Z"

    def vector(size, diameter, background=""):
        scale = diameter / (2 * outer)
        offset = size / 2 - c * scale
        return (f'<vector xmlns:android="{ANDROID}" android:width="{size}dp" '
                f'android:height="{size}dp" android:viewportWidth="{size}" '
                f'android:viewportHeight="{size}">\n{background}'
                f'    <group android:translateX="{offset:.8f}" android:translateY="{offset:.8f}" '
                f'android:scaleX="{scale:.8f}" android:scaleY="{scale:.8f}">\n'
                + "".join(f'        <path android:fillColor="#{properties["color"]}" '
                          f'android:pathData="{path}"/>\n' for path in (ring, mark))
                + '    </group>\n</vector>\n')

    def banner():
        """640 x 360 TV card: each approved line keeps its scale and position; the ring is 175.5 px."""
        wordmark = parse((ROOT / "assets/brand/wordmark.properties").read_bytes())
        left, top, right, bottom, r = (float(v) for v in wordmark["plate"].split(","))
        plate = (f"M{left+r:g},{top:g}H{right-r:g}A{r:g},{r:g} 0 0,1 {right:g},{top+r:g}V{bottom-r:g}"
                 f"A{r:g},{r:g} 0 0,1 {right-r:g},{bottom:g}H{left+r:g}A{r:g},{r:g} 0 0,1 {left:g},{bottom-r:g}"
                 f"V{top+r:g}A{r:g},{r:g} 0 0,1 {left+r:g},{top:g}Z")

        def group(scale, x, y, content):
            return (f'    <group android:translateX="{x:.8f}" android:translateY="{y:.8f}" '
                    f'android:scaleX="{scale:.8f}" android:scaleY="{scale:.8f}">\n{content}    </group>\n')

        text = (f'<vector xmlns:android="{ANDROID}" xmlns:aapt="http://schemas.android.com/aapt" '
                'android:width="160dp" android:height="90dp" '
                'android:viewportWidth="640" android:viewportHeight="360">\n'
                '    <path android:fillColor="#000000" android:pathData="M0,0H640V360H0Z"/>\n')
        scale = 175.5 / (2 * outer)
        text += group(scale, 152.6 - c * scale, 180 - c * scale, "".join(
            f'        <path android:fillColor="#{properties["color"]}" android:pathData="{path}"/>\n'
            for path in (ring, mark)))
        # Line, center in the lettering crop, center on the card, scale.
        for line, source_x, source_y, target_y, scale in (
                (1, 287.5, 46, 115, 329 / 573), (2, 269, 145.5, 179.5, 59 / 81), (3, 259, 237.5, 244, 50 / 61)):
            content = ""
            if line == 3:
                content = (f'        <path android:pathData="{plate}">\n'
                           '            <aapt:attr name="android:fillColor">\n'
                           f'                <gradient android:startX="{left:g}" android:startY="0" '
                           f'android:endX="{right:g}" android:endY="0" android:type="linear"\n'
                           f'                    android:startColor="#{wordmark["plateStart"]}" '
                           f'android:endColor="#{wordmark["plateEnd"]}"/>\n'
                           '            </aapt:attr>\n        </path>\n')
            content += "".join(f'        <path android:fillColor="#FFFFFF" android:fillType="evenOdd" '
                               f'android:pathData="{glyph}"/>\n' for glyph in wordmark[f"line{line}"].split("|"))
            text += group(scale, 416.5 - source_x * scale, target_y - source_y * scale, content)
        return text + '</vector>\n'

    result = {"drawable/tv_banner_art.xml": banner(),
              "drawable/brand_logo.xml": vector(48, 36,
                  '    <path android:fillColor="#000000" android:pathData="M2,24a22,22 0 1,0 44,0a22,22 0 1,0 -44,0Z"/>\n'),
              "drawable/brand_symbol.xml": vector(26, 26 * outer / c),
              "mipmap-anydpi/tv_banner.xml":
                  f'<layer-list xmlns:android="{ANDROID}">\n'
                  '    <item android:width="160dp" android:height="90dp" android:gravity="fill"\n'
                  '        android:drawable="@drawable/tv_banner_art"/>\n</layer-list>\n',
              "mipmap-anydpi/ic_launcher.xml":
                  f'<inset xmlns:android="{ANDROID}" android:drawable="@drawable/brand_logo"/>\n',
              "values/brand.xml": ('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
                  '    <color name="brand_background">#000000</color>\n'
                  '    <color name="brand_foreground">#80DEEA</color>\n'
                  '    <color name="brand_on_primary">#00363A</color>\n'
                  '    <color name="brand_container">#004F55</color>\n'
                  '    <color name="brand_on_container">#B2EBF2</color>\n'
                  '</resources>\n')}
    # 65 dp diameter on a 108 dp adaptive layer.
    result["drawable/brand_icon_foreground.xml"] = vector(108, 65)
    result["mipmap-anydpi-v26/ic_launcher.xml"] = (
        f'<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="{ANDROID}">\n'
        '    <background android:drawable="@color/brand_background"/>\n'
        '    <foreground android:drawable="@drawable/brand_icon_foreground"/>\n'
        '    <monochrome android:drawable="@drawable/brand_icon_foreground"/>\n</adaptive-icon>\n')
    return {ROOT / "app/src/main/res" / path: text for path, text in result.items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    subprocess.run(["java", "-Djava.awt.headless=true", str(ROOT / "scripts/BrandImages.java"),
                    str(ROOT)] + (["--check"] if args.check else []), check=True)
    stale = []
    for name in ("drawable-xxxhdpi/brand_logo", "drawable-xxxhdpi/brand_symbol", "drawable-nodpi/tv_banner_art"):
        retired = ROOT / f"app/src/main/res/{name}.png"
        if retired.exists():
            if args.check:
                stale.append(str(retired.relative_to(ROOT)))
            else:
                retired.unlink()
    for path, expected in generate().items():
        if args.check:
            if not path.is_file() or path.read_text(encoding="utf-8") != expected:
                stale.append(str(path.relative_to(ROOT)))
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(expected, encoding="utf-8", newline="\n")
    if stale:
        raise SystemExit("Regenerate brand resources: " + ", ".join(stale))


if __name__ == "__main__":
    main()
