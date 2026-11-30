#!/usr/bin/env python3
"""Reject stale release assets or an extension built with the previous version."""
import argparse
from pathlib import Path
import re
import shutil
import zipfile


def verify(root, version):
    if not re.fullmatch(r'\d+\.\d+\.\d+(?:-[a-z]+\.\d+)?', version):
        raise ValueError('Invalid release version')
    properties = (root / 'gradle.properties').read_text()
    if not re.search(r'^version\s*=\s*' + re.escape(version) + r'\s*$', properties, re.M):
        raise ValueError('Gradle version differs from release version')
    assets = sorted(p for p in (root / 'patches/build/libs').glob('*.mpp')
                    if not p.name.endswith(('-sources.mpp', '-javadoc.mpp')))
    expected = root / f'patches/build/libs/patches-{version}.mpp'
    if assets != [expected]:
        raise ValueError('Release directory must contain only the expected bundle')
    with zipfile.ZipFile(expected) as bundle:
        extension = bundle.read('extensions/extension.mpe')
    if not extension.startswith(b'dex\n') or version.encode() + b'\0' not in extension:
        raise ValueError('Extension does not contain the release version')
    generated = root / 'extensions/extension/build/generated/source/buildConfig/release/app/template/extension/BuildConfig.java'
    if f'PATCHES_VERSION = "{version}";' not in generated.read_text():
        raise ValueError('Generated runtime version differs from release version')
    published = root / 'patches/build/release/patches.mpp'
    published.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(expected, published)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('version')
    args = parser.parse_args()
    verify(Path.cwd(), args.version)
    print(f'PASS release bundle and runtime version: {args.version}')
