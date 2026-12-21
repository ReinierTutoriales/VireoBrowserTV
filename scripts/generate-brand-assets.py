#!/usr/bin/env python3
"""Export Android artwork from the unchanged approved PNG using the JDK image APIs."""
import argparse
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parent.parent
ANDROID = "http://schemas.android.com/apk/res/android"


def generate():
    def legacy(image, width, height):
        return (f'<?xml version="1.0" encoding="utf-8"?>\n'
                f'<layer-list xmlns:android="{ANDROID}">\n'
                f'    <item android:width="{width}dp" android:height="{height}dp" android:gravity="fill">\n'
                f'        <bitmap android:src="@drawable/{image}" android:filter="true" android:gravity="fill"/>\n'
                '    </item>\n</layer-list>\n')

    result = {"mipmap-anydpi/ic_launcher.xml": legacy("brand_logo", 80, 80),
              "values/brand.xml": ('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
                  '    <color name="brand_background">#000000</color>\n'
                  '    <color name="brand_foreground">#80DEEA</color>\n'
                  '    <color name="brand_on_primary">#00363A</color>\n'
                  '    <color name="brand_container">#004F55</color>\n'
                  '    <color name="brand_on_container">#B2EBF2</color>\n'
                  '</resources>\n')}
    margin = "12.962963%"
    result["drawable/brand_icon_foreground.xml"] = (
        f'<?xml version="1.0" encoding="utf-8"?>\n'
        f'<inset xmlns:android="{ANDROID}" '
        f'android:insetLeft="{margin}" android:insetTop="{margin}" '
        f'android:insetRight="{margin}" android:insetBottom="{margin}">\n'
        '    <bitmap android:src="@drawable/brand_logo" android:filter="true" android:gravity="fill"/>\n'
        '</inset>\n')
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
