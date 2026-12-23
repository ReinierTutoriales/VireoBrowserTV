#!/usr/bin/env python3
"""Record exact Android Rust dependencies and retain their upstream notice files."""
import argparse
import hashlib
import json
import subprocess
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MANIFEST = ROOT / 'native/adblock-jni/Cargo.toml'
OUTPUT = ROOT / 'licenses/rust-crates.txt'
TARGETS = {
    'armeabi-v7a': 'armv7-linux-androideabi',
    'arm64-v8a': 'aarch64-linux-android',
    'x86_64': 'x86_64-linux-android',
}


def inventory():
    packages, runtime, build, texts = {}, defaultdict(set), defaultdict(set), {}
    for abi, target in TARGETS.items():
        graph = json.loads(subprocess.check_output([
            'cargo', 'metadata', '--format-version', '1', '--locked', '--manifest-path',
            str(MANIFEST), '--filter-platform', target,
        ], text=True))
        by_id = {p['id']: p for p in graph['packages']}
        nodes = {n['id']: n for n in graph['resolve']['nodes']}
        visited = set()

        def visit(key, is_runtime):
            package = by_id[key]
            is_runtime = is_runtime and all('proc-macro' not in t['kind'] for t in package['targets'])
            if (key, is_runtime) in visited:
                return
            visited.add((key, is_runtime))
            if package['source'] is not None:
                packages[key] = package
                (runtime if is_runtime else build)[key].add(abi)
            for dep in nodes[key]['deps']:
                kinds = [entry['kind'] for entry in dep['dep_kinds']]
                if any(kind != 'dev' for kind in kinds):
                    visit(dep['pkg'], is_runtime and None in kinds)

        visit(graph['resolve']['root'], True)

    rows = []
    for key, p in sorted(packages.items(), key=lambda entry: (entry[1]['name'], entry[1]['version'])):
        root = Path(p['manifest_path']).parent
        notices = {f for f in root.iterdir() if f.is_file() and f.name.upper().startswith(
            ('LICENSE', 'LICENCE', 'COPYRIGHT', 'NOTICE', 'UNLICENSE', 'COPYING'))}
        if p['license_file']:
            notices.add(root / p['license_file'])
        refs = []
        for file in sorted(notices, key=lambda path: (path.name, str(path.relative_to(root)))):
            body = file.read_text(encoding='utf-8').strip()
            digest = hashlib.sha256(body.encode()).hexdigest()[:16]
            texts.setdefault(digest, body)
            refs.append(f'{file.name}: {digest}')
        scopes = []
        if runtime[key]:
            scopes.append('runtime ' + ', '.join(sorted(runtime[key])))
        if build[key]:
            scopes.append('build ' + ', '.join(sorted(build[key])))
        rows.append(f"{p['name']} {p['version']} — {p['license'] or p['license_file']} — "
                    f"{p.get('repository') or 'https://crates.io/crates/' + p['name']} — "
                    f"{'; '.join(scopes)} — {', '.join(refs) or 'See declared license and upstream package'}")
    return (
        'Rust dependency notices for VireoBrowserTV\n'
        'Generated from Cargo.lock and Cargo metadata for the three Android ABIs.\n'
        'Build-only entries are not reported as runtime-linked code.\n\n'
        + '\n'.join(rows)
        + '\n\nUpstream notices (identical texts shown once)\n'
        + ''.join(f'\n--- {digest} ---\n{body}\n' for digest, body in sorted(texts.items()))
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--check', action='store_true')
    args = parser.parse_args()
    generated = inventory()
    if args.check:
        if OUTPUT.read_text(encoding='utf-8') != generated:
            raise SystemExit('Rust notices are stale; run scripts/generate-rust-notices.py')
    else:
        OUTPUT.write_text(generated, encoding='utf-8')


if __name__ == '__main__':
    main()
