#!/usr/bin/env python3
"""Choose a local test version from the latest fetched main release and saved APK names."""
import argparse
from pathlib import Path
import re
import subprocess


def next_version(released, names):
    match = re.fullmatch(r'(\d+)\.(\d+)\.(\d+)', released)
    if not match:
        raise ValueError('Main must contain a stable release version')
    major, minor, patch = map(int, match.groups())
    base = f'{major}.{minor}.{patch+1}'
    pattern = re.compile(r'pinterest_\d+\.\d+\.\d+_patches_' + re.escape(base) + r'-test\.(\d+)(?:_microg)?\.apk')
    revisions = [int(m[1]) for name in names if (m := pattern.fullmatch(name))]
    return f'{base}-test.{max(revisions, default=0)+1}'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo', type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument('--artifacts', type=Path, required=True)
    parser.add_argument('--base-ref', default='origin/main')
    args = parser.parse_args()
    properties = subprocess.run(['git', '-C', str(args.repo), 'show', f'{args.base_ref}:gradle.properties'],
                                check=True, capture_output=True, text=True).stdout
    released = re.search(r'^version\s*=\s*(\S+)\s*$', properties, re.M)
    if not released:
        raise ValueError('Release version missing from main')
    print(next_version(released[1], [p.name for p in args.artifacts.glob('*.apk')]))


if __name__ == '__main__':
    main()
