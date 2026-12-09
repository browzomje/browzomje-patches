# Pinterest 14.47.0 compatibility

The new release retains flattened R8 names but moves the Compose long-press
list into a dedicated navigation method. Reusing the 14.46 descriptors or merely
forcing patch application loses several native paths.

## Updated contracts

- Indexed feed mutations: `mqv.y`, `mqv.g0`, `mqv.T`, raw append `dwk.b`, and
  parsed response `yvk`. All five mutations must filter before index capture.
- Radial menu: `ContextMenuView.m(ua90, esu)` receives its selected model in
  callback field `esu.b`. Its native `K1()` callback returns void, so the former
  `gcx.V()` model accessor must not be reused.
- Compose menu: `bbr.l(Activity, hb90, sz3)` receives the list from
  `svu.A(htx)` in register v38. The option interface is `jnb`, icons are `txm`,
  and `n9r.invokeSuspend` dispatches `gtx.REPIN` with option v14 and Pin v7.
- Board rows: `bh5.a` constructs `v8v` with enum `jg5`; native constructor
  range, enum and dead scratch registers retain the 14.46 layout.
- Video models: Pin `rxw`, menu `fdy`, actions `c6l`, story page `rrb0`,
  predicate `hsb0.c`, format `n5g0`, builders `apd.R` and `apd.K`.
- Optional Quick Save: split-button accessor `E1`, application `cqc.q`,
  PinService provider `s4` (14.46 used `v4`), provider interface `q910`, suspension `n7c`, success response `zwt`,
  continuation `cpb`, session `qk`, and native board picker `in8.e`.
  The similarly shaped `cyu` is not a successful NetworkResponse. Picker
  method `f` now has unrelated parameters and must not be invoked.
- Optional bottom tabs return `ho6`. The native Google click method is
  `ka3.fa`, identified by the existing click diagnostic and checked in DEX.
- Explicit feature guards and compatibility lists now include 14.47 without
  removing any previously maintained version.

## Regression coverage

The standalone production-Java fixtures now include 14.47 Quick Save bindings,
native picker invocation, API failures, suspended completions, account isolation,
story-page selection and menu-bound video identity. The synthetic APK matrix
includes a distinct 14.47 Pin/binder and exercises real production patches.

The real-APK DEX inventory adds 14.47 mappings for feed/video, screenshots,
Compose menus, native board rows, Quick Save runtime contracts, Firebase and
radial selection. Existing structural checks cover settings list placement,
native callbacks, startup routing, image storage/feedback, complete-board paging,
and the optional Create and Inbox destinations. Check both the 38-patch default
selection and all 41 patches; a default build alone cannot validate opt-in paths.

Compilation/lint, patch application, signature/DEX verification and Android
observations are separate checks. Runtime downloads, server experiments,
Google sign-in and push require their own fixtures; static success does not
establish those outcomes.

## Validation results

Full Gradle build and Android lint passed. All 36 standalone JVM regression
scripts passed; the Quick Save fixture was rerun after correcting the new picker
method. The synthetic APK matrix passed on 14.44, 14.45, 14.46 and 14.47.
The localization catalog passed with 156 strings, 38 tables and 44 locale tags.

Real 14.47 APKs applied without force with both the default 38-patch selection
and all 41 patches. Complete patch/hook inventories, signatures and all applicable
DEX checks passed, including Quick Save and both optional bottom tabs. The
previous real 14.46 default APK also passed application, signature and DEX checks.

Android observations include in-place installation, feed and profile startup,
native Morphe settings entry, exact app version, all six settings groups, image
metadata, image menu actions and valid downloaded images. A real carousel
first/second/first test passed on the final installed candidate: different page
bytes and an exact match when returning to the first selected page. Visual
search downloaded the same selected second-page bytes. Server-dependent and
account-writing features remain separate manual checks. No publication is
required to reproduce this local compatibility work.


## Account and Quick save controls

Saved account rows retain native switching and offer a trailing removal action
with a native Gestalt confirmation. Add Account occupies a separate final list
row with an avatar-aligned thin circle-plus icon. See ACCOUNT_SWITCHER.md for
navigation, local saved-login guards, localization and regression coverage.

Quick save remains optional. Its 14.47 service provider is `s4`, verified through
a native PinService consumer. Short taps toggle profile membership without
changing board membership; holding Save opens the native board picker.

Validation includes the production JVM regression scripts, Android lint, a
synthetic APK target matrix and original/patched DEX checks on 14.47 and 14.46.
Observed Android scenarios include account controls and cancellation, native Add
Account navigation, profile save/undo, board-picker long press, selected carousel
image downloads and visual-search downloads. Google sign-in, push delivery and
large-board behavior require separate runtime fixtures.
