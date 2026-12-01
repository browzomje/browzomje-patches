# Download folders

Morphe settings → Downloads → Download folder chooses a folder in public `Download`, `Pictures` or `DCIM` on primary storage. The path is read-only and can be copied. **Choose folder** opens the system folder picker; Save applies that selection and Cancel discards it. Long paths use smaller text and wrap when necessary. Older relative paths such as `My Pins` retain their original meaning, `Download/My Pins`. Older saved preferences retain their destinations. Other storage volumes and document providers are currently unsupported. Board downloads keep a subfolder for each board. External video download apps use their own destination settings.

**Use default** restores the established paths:

| Download | Default destination |
| --- | --- |
| Individual images on Android 10 and later | `Download/Pinterest/Pins` |
| Board images and videos | `Download/Pinterest/<board>` |
| Individual direct videos | `Download` |
| Legacy native images on older Android versions | Pinterest's original destination |

Selecting a folder affects new requests. Already queued images and retries keep their recorded destination, including requests created before the option existed. Changing the folder or restoring the default does not move existing files. Applying the recommended preset preserves a folder selected explicitly. Settings export/import includes the folder; older backups leave it unchanged.

After an individual image finishes downloading, its confirmation shows the localized success text on the first line and the destination, for example `Download/Pinterest/Pins`, on the next line. The matching in-progress message is dismissed before the success message appears. Each completed image gets a fresh confirmation, including consecutive downloads to the same folder. Image completion does not open the sharing suggestion; the explicit Share action remains available. The message uses that request's recorded folder. The system download description also includes it. Supported native image saves read the destination from the saved media entry; if Android cannot provide it, the original confirmation is retained. The displayed path is text and does not open a folder.

## Existing gallery albums

Gallery labels alone cannot identify a download destination. For example, `Pictures/100PINT/Pins` and `Download/Pinterest/Pins` have the same final folder name. Older native downloads can also be under `DCIM/100PINT/Pin`. Android computes media bucket names and IDs automatically; a gallery can present these as separate albums.

Use an image's details to check its actual path. To consolidate older downloads, move their images with a file manager into the chosen destination, retaining both files when names conflict. The gallery updates as its media index refreshes. The patch does not perform an automatic migration or infer which existing files are duplicates.

## Regression coverage

`test_download_location.py` runs production preferences and routing to verify exact defaults, explicit selection, reset, Unicode paths, invalid input, queued snapshots and legacy directories. Scheduling tests verify that single and board requests persist a destination before work starts. Native storage tests verify the chosen MediaStore path and metadata preservation. Backup tests cover roundtrip, old backups and invalid payloads. Synthetic APK and real DEX checks validate both native storage hooks.

Run the opt-in Android provider smoke test on an authorized device with API 29 or later:

```bash
python3 tests/pinterest/android_download_location_smoke.py --serial DEVICE --sdk ANDROID_SDK
```

It builds a separate fixture app from the production routing code, inserts tiny owned images, checks their actual MediaStore paths and contents, and removes its rows and test package. It does not access Pinterest accounts or existing media. Use `--adb-server-port` when testing through a separate ADB server. All generated files remain in the ignored build directory.

The folder picker preserves the selected public root. Pictures and DCIM native images use the Images collection; Download images use the Downloads collection. Both queued downloads and completion messages retain the request’s captured root after settings change. Existing files are never moved.

## Completion feedback

Single-image requests acknowledge the tap immediately, before metadata lookup
or transfer preparation. The durable queue adopts that acknowledgement and
replaces it with the actual saved destination after validation. Consecutive
completions remain independently deliverable.
Direct MP4 downloads record the selected directory and report completion after
DownloadManager finishes and the saved file passes its MP4 header check. External
downloader apps continue to manage their own destination and notifications.

On Pinterest 14.44.0 and 14.45.0, board downloads request every page through the
native authenticated service, include section Pins, and reject repeated bookmarks
and failed pages. The board is bound to the menu selection instead of inferred
from the most recent feed. Older targets retain the previous loaded-Pins mode.
Images and direct videos contribute to one batch status with saved, failed and
unsupported-streaming counts and the captured destination. Enqueueing is not
reported as saving. Pin history remains separate from the batch status.

Content filters preserve Pins explicitly marked by Pinterest as owned by the
viewer, including saved AI, video and product Pins. Missing ownership metadata
does not bypass filters on recommendations.
