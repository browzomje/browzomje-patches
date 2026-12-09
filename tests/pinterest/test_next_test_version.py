#!/usr/bin/env python3
"""Ensure local test counters follow the main release, variants and app versions."""
import importlib.util
from pathlib import Path
spec=importlib.util.spec_from_file_location('next_version',Path(__file__).resolve().parents[2]/'tools/next_test_version.py')
module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
assert module.next_version('1.22.1',[])=='1.22.2-test.1'
assert module.next_version('1.22.1',['pinterest_14.47.0_patches_1.22.2-test.11_microg.apk','pinterest_14.46.0_patches_1.22.2-test.9.apk','pinterest_14.47.0_patches_1.22.2-test.100.apk.bak'])=='1.22.2-test.12'
assert module.next_version('1.23.0',['pinterest_14.47.0_patches_1.22.2-test.99.apk'])=='1.23.1-test.1'
for bad in ['1.23.0-test.1','unknown','1.2']:
 try:module.next_version(bad,[])
 except ValueError:pass
 else:raise AssertionError('Invalid release accepted')
print('PASS local test version advances from main, resets after release and ignores unrelated artifacts')
