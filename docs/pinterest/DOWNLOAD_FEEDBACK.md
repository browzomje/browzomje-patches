# Download feedback and closeup image action

On Pinterest 14.44 and 14.45, **Show image download button** adds an image action immediately before Save. It is enabled by default and has a runtime setting under Downloads. It uses free space inside the native Save slot; crowded layouts use a separate row. Native Save, its saved-board selector, Share, and overflow callbacks remain in place. The action uses the current Pin and visible carousel image, and is hidden for video Pins.

An image request acknowledges the tap before metadata resolution or transfer preparation. Handoff to the durable queue keeps the same progress message. Successful saving replaces progress with the actual destination; native fallback callbacks clear their own acknowledgement. All extension messages and settings use the localization catalog.

Board requests form a durable FIFO. Only its head loads board pages, and only one of its files can resolve or transfer at a time. Another board receives a temporary notice below the persistent progress row. Every terminal file result updates that row in place; queueing is never counted as saving. The next board starts after the previous batch reaches a terminal result. Each request retains the folder and quality setting selected when it was queued. Identical pending requests coalesce. An interrupted transfer group resumes before the next board; storage failures retain its manifest rather than abandoning active work.

## Regression coverage

- `test_download_timing.py`: immediate acknowledgement, ownership handoff, native cleanup and stale timers.
- `test_board_queue.py`: FIFO, duplicate requests, per-file progress, restart, destination snapshots and failure recovery.
- `test_board_transfers.py`: concurrent drains cannot resolve or hand off two board files; queued and uncommitted tasks stay idle; direct videos share the transfer slot.
- `test_board_status.py`: one persistent view, independent queue notice expiry, terminal timer isolation and Activity recreation.
- `test_image_download_button.py`: Android keyed-tag rules, weighted Save slots, crowded-row fallback, recycled Pin bindings, selected carousel media and preserved native Save.
- Real APK DEX checks validate public entry points, exact native argument registers and the separate legacy module hook on both supported versions.

## Device checklist

1. Download an image through overflow and the external button. Check immediate acknowledgement, one successful terminal message, the displayed folder and the saved file.
2. Swipe through a multi-image Pin and download a different page. Confirm that the selected page is saved.
3. Check unsaved and already-saved Pins, long board names, large text, narrow windows and landscape. Download must stay reachable; Share, overflow, Save and the board selector must still work.
4. Disable the image action setting, leave and reopen the Pin. Re-enable it and check again. Repeat after restarting the app.
5. Queue two boards. Check intermediate counts, a separate temporary queued notice and one active board at a time. The second must begin only after the first finishes.
6. Background and reopen the app during a batch. Check that current progress returns and the queue retains its order.
7. Check a board with more Pins than initially visible, including sections and direct videos. Compare saved, failed and skipped counts with actual output. Streaming-only videos remain explicitly skipped for external-app handling.

## Cloned application resources (#88)

Success feedback first looks up the native label in the original resource
namespace and then in the active application package. It never reads string ID
zero. If the label is absent or unreadable, it uses the existing localized
`image_download_saved` catalog entry while retaining the actual destination.
Native duplicate suppression identifies the resource by entry name so it also
works when a clone patch renames the resource package.

`test_download_feedback.py` covers original and cloned namespaces, missing and
unreadable labels, preserved callbacks and one terminal confirmation.
`android_download_feedback_smoke.py --sdk <SDK> --output-dir <LOCAL_OUTPUT>` runs
the production helper in a disposable synthetic package using real Android
resources. It checks the missing original namespace, cloned-label lookup,
duplicate suppression and missing-label fallback, then uninstalls its fixture.
It does not read or modify Pinterest sessions. All generated APKs, keys and raw
instrumentation output stay in the supplied local output directory.

Gradle build/lint, all 37 JVM suites and full APK/DEX checks passed on Pinterest
14.47.0 and 14.46.0. The Android fixture passed on an authorized device. Full
Android 17 behavior and the exact third-party clone combination from the report
remain unverified.

The in-place Pinterest 14.47.0 candidate also passed a public-fixture image
download: installed APK digest matched, the resulting image was complete and
Pinterest remained resumed afterwards. This used the original application
package, so it supplements the separate synthetic clone-resource test.
