# Pinterest release regressions

Pull requests to both release branches and the release workflow run:

- A strict `npm ci` dependency resolution. PR validation also runs `npm ls --all`.
- The standalone JVM suite, including the complete QuickSave class against synthetic 14.44/14.45 APIs, account isolation, and native image storage routing.
- A real patch application to two synthetic APKs. These contain deliberately minimal signatures and instruction bodies, use unrelated owner names, and include no upstream source or private data. Required hooks must all apply without force. The CLI download is pinned by SHA-256.

Run the synthetic integration locally after building the bundle:

```bash
python3 tests/pinterest/check_patch_targets.py BUNDLE.mpp MORPHE_CLI.jar
```

Set `ANDROID_HOME` or `ANDROID_SDK_ROOT` to an SDK containing aapt and an Android platform. The synthetic fixtures verify fingerprint and injection contracts; they do not replace checks against the real application or Android runtime testing.

For a release candidate, apply defaults plus **Quick save to profile** to each original, including the previous supported version. Then run:

```bash
bash tests/pinterest/verify_apk.sh --quick-save VERSION ORIGINAL.apk PATCHED.apk PATCH.log MORPHE_CLI.jar APKSIGNER
```

Add `--firebase-registration` and `--microg` only when those options were selected. The extra DEX check validates runtime reflection symbols, required hook argument registers, the branch-free saved-menu transformation, and the native MediaStore insert. It also compares the native account-switch implementation and coroutine package against the original. These checks intentionally fail when a future original changes a required contract.

## Android coverage

Verify close-up Save/removal, the split button, a long press opening the native board picker, and the radial Save action on reversible public fixtures. Confirm the fixture's membership is restored. Check image downloads from the native overflow and long-press surfaces, including a path without a cached close-up Pin. Both image paths should create new files in `Download/Pinterest/Pins`; existing files are not moved. Board subfolders remain separate.

For account switching, check both profile long press and Settings, verify the selected account in the picker after each operation, and restore the original account. A toast or a refreshed Home feed alone is not evidence of a successful switch. Repeat on the reported Android release and account experiment when available. Preserved DEX and a passing test on another Android release do not establish that an account-dependent report is fixed.


## Local test version numbering

After fetching main, run `python3 tools/next_test_version.py --artifacts <apk-directory>`
to choose the next local test version from `origin/main:gradle.properties`.
The script advances the patch version and increments the largest existing test
revision across app versions and variants. A new stable release resets the test
counter under the next patch version. It reads release metadata and artifact
names only; it does not modify tracked release files or publish anything.
Pass its output as `MORPHE_BUILD_VERSION` to the local build wrapper. Use the same
explicit version when checking the candidate against a previous app version.
