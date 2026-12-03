# Pinterest 14.46.0 compatibility

Pinterest 14.46.0 changes R8 obfuscation from package-scoped symbols to mostly
root-package symbols. Package-prefix checks therefore miss valid targets even
when a patch reports success. Support retains 14.39.0, 14.43.0, 14.44.0 and 14.45.0.

## Ported paths

- Resolve the Pin descriptor from `PinCloseupBaseModule.updatePin`, rather than
  requiring an API model package. Reuse it for video capture and Save/image actions.
- Include all five indexed feed mutations plus the legacy list setter. On 14.46,
  append/replace/insert are `tbv.y`, `tbv.g0`, `tbv.T`; raw append is `jjk.b`.
- Bind the radial selection from the callback supplied to `ContextMenuView.m`,
  rather than its analytics/event argument. Keep the older `n` contracts.
- The Compose list is built inside the native long-press event handler on 14.46.
  Supply the native option interface and icon class to the extension as class
  tokens, and preserve native option dispatch when the added option is absent.
- Restore complete-board paging, menu-bound board identity, native icons and the
  shared saved-Pin capability gate. Recheck the changed enum and scratch registers.
- Resolve settings row types from the external-link row's resource and common
  interface. Restrict header selection to those row types: unrelated notification
  constructors can otherwise win the repeated-constructor count on 14.45.
- Preserve automatic Home refresh suppression and active-Home reselection by
  following presenter field types rather than a package prefix.
- The legacy screenshot funnel is now an instance method. Its receiver remains
  the fragment passed to the extension. The SBA gate receives the effect argument.
- Update optional Quick Save native service, continuation, response, account and
  board-picker contracts. Keep unrelated Retrofit overloads and failed writes on
  their native/fallback paths. Update the optional Create and Inbox tab contracts.
- Retain Firebase certificate repair and the microG identity/messaging routes,
  including the renamed native Google click handler.

## Verification

The full Gradle build and Android lint passed. All 31 standalone JVM regression
scripts passed. Synthetic real-patch APK checks passed on 14.44, 14.45 and 14.46;
the newest fixture declares a root-package Pin and renamed binder.

Both real 14.45 and 14.46 originals were patched without force. APK signatures,
patch inventory, and DEX checks cover Home refresh, screenshot gates, startup,
feed filtering, video capture, download feedback, board paging, image actions,
settings rows, radial and Compose selection, Firebase and microG. Optional
Quick Save, Create and Messages were also applied and checked together; the
complete inventory contains 41 patches.

New checks cover settings header/list placement and branch preservation,
screenshot receivers/effects and native fallback, native bottom-tab destinations,
and runtime-supplied Compose option classes. Existing video/Quick Save checks
now validate flattened symbols and actual native contracts. Missing screenshot
hooks now fail the patch-log inventory. The release workflows already discover
standalone `test_*.py` scripts automatically.

Android smoke coverage: an in-place update with the existing signing identity;
exact installed APK digest; cold launch and feed; image closeup and download
control; native account-settings entry into Morphe; a verified downloaded JPEG;
no video-only action on an image Pin; no fatal app exception during the run.
No device-specific data or captured content is included here.

Real direct-video downloads, selected carousel bytes, full-board pagination,
Quick Save writes, optional-tab rendering and Google sign-in/push remain separate
device scenarios. Static checks do not establish those runtime outcomes.
