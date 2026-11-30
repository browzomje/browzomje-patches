#!/usr/bin/env python3
"""Exercise release guards against renamed/stale bundles and plugin ordering."""
import importlib.util
import json
from pathlib import Path
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('guard', ROOT / '.github/scripts/check_bundle_version.py')
guard = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guard)
config = json.loads((ROOT / '.releaserc').read_text().replace(chr(92) + chr(10), ''))
plugins = config['plugins']
names = [p if isinstance(p, str) else p[0] for p in plugins]
assert names.index('gradle-semantic-release-plugin') < names.index('@semantic-release/exec') < names.index('@semantic-release/github')
command = plugins[names.index('@semantic-release/exec')][1]['prepareCmd']
assert './gradlew clean :patches:buildAndroid generatePatchesList' in command
assert 'check_bundle_version.py ${nextRelease.version}' in command
assert plugins[names.index('@semantic-release/github')][1]['assets'][0]['path'] == 'patches/build/release/patches.mpp'
assert plugins[names.index('@semantic-release/github')][1]['assets'][0]['name'] == 'patches-${nextRelease.version}.mpp'
with tempfile.TemporaryDirectory() as temp:
    root = Path(temp)
    libs = root / 'patches/build/libs'
    libs.mkdir(parents=True)
    generated = root / 'extensions/extension/build/generated/source/buildConfig/release/app/template/extension/BuildConfig.java'
    generated.parent.mkdir(parents=True)
    (root / 'gradle.properties').write_text('version = 1.21.4-dev.1\n')
    generated.write_text('public static final String PATCHES_VERSION = "1.21.4-dev.1";')
    bundle = libs / 'patches-1.21.4-dev.1.mpp'
    def write(version):
        with zipfile.ZipFile(bundle, 'w') as archive:
            archive.writestr('extensions/extension.mpe', b'dex\n035\0' + version.encode() + b'\0')
    def rejected():
        try:
            guard.verify(root, '1.21.4-dev.1')
        except ValueError:
            return
        raise AssertionError('stale release accepted')
    write('1.21.3')
    rejected()
    write('1.21.4-dev.1')
    guard.verify(root, '1.21.4-dev.1')
    assert (root / 'patches/build/release/patches.mpp').read_bytes() == bundle.read_bytes()
    extra = libs / 'patches-1.21.3.mpp'
    extra.write_bytes(bundle.read_bytes())
    rejected()
    extra.unlink()
    generated.write_text('public static final String PATCHES_VERSION = "1.21.3";')
    rejected()
print('PASS release rebuild ordering, exact asset selection and stale runtime guards')
