# Saved account actions and radial board selection

## Saved account controls

The profile long-press opens the newer account modal (`eb.onViewCreated` on
14.47, `fb.onViewCreated` on 14.46). It builds generic `UserRep` rows rather than
`AccountSwitcherRowView`. The patch decorates only the inactive branch just after
its native Function0 switch callback is assigned. It captures the account model
from the adjacent native callback constructor, and leaves the current-account
check-mark branch unchanged. DEX checks verify the exact row/model registers and
that native branches/instructions are preserved.

The legacy settings account picker is covered as well.

On Pinterest 14.46 and 14.47, the native `AccountSwitcherRowView` binder receives
the saved account model and a current-account boolean. The settings-entry patch
captures these inputs at method entry, verifies the native string ID field, and
schedules decoration with `View.post`. The original method reuses the boolean
parameter register for an object, so a return-site hook is invalid.

Inactive rows retain their native view and click listener. An outer horizontal
layout adds a 48dp switch button followed by a trailing 48dp trash button.
The switch icon is a theme-tinted scalable drawable showing two people and a
bidirectional arrow; trash uses Pinterest's Gestalt icon. The
switch button invokes the same native row `performClick`; the name, avatar and
remaining row area keep their original behavior. Rebinding updates existing
controls instead of nesting wrappers. Current rows retain the native check mark
and do not offer removal; switch away first to remove that saved login.

The trash button opens Pinterest's native Gestalt modal with localized text,
typography, theme colors and rounded action buttons. Native Cancel, Back and
outside dismissal perform no writes. The bridge resolves the native display
state structurally on both versions; it never falls back to an Android AlertDialog.
The production modal regression covers confirm/cancel, dismissal ordering,
localized native display state and failure without account removal. Confirmation removes only the
selected ID from `PREF_MY_USER_USER_ACCOUNTS_4`, matching the native saved-login
removal operation (`mht.h1` on 14.47, `x5s.T` on 14.46). It neither deletes the
remote Pinterest account nor clears the active session. Cancellation, detached
rows, changed row identities, current rows and malformed IDs perform no removal.
The UI removes a row only after a successful local commit; failed commits restore
the previous saved entry and display an error. Empty-list headings are hidden.

`test_account_switcher_actions.py` runs production UI and removal code against
synthetic Android/preferences fixtures. It covers both switch targets, 48dp
controls, confirmation/cancel, exact selected-ID removal, current-account guards,
stale dialogs, rebinds and failed persistence. `CheckSettingsEntryDex` verifies
entry argument registers, the ID contract and unchanged native click binding.

## Add Account list row

The modern profile account modal schedules `AccountSwitcherFooter` at entry,
retaining the fragment and root View before native register reuse. Despite the
historical helper name, the action is now appended directly to the vertical
`account_switcher_modal_container`, after all native account rows. It contributes
its own 56dp height to the normal sheet measurement and scrolls with the list.
It never uses `gestalt_sheet_footer`, overlays rows or changes footer insets.
The row uses native `account_switcher_add_account` text and a 48dp
custom circle-plus icon aligned with the account-avatar area. The outer
circle matches the native 48dp avatar diameter with a thin 1.5dp outline; the
native list inset and 8dp label gap retain avatar/text alignment; the row
itself adds no extra horizontal padding. Repeated
binding does not duplicate it or move existing accounts.

The action opens `SettingsAccountFeatureLocation.SETTINGS_ADD_ACCOUNT` through
native `Navigation.J(ScreenLocation,String,int)` and the existing fragment router.
The inherited router getter is `U8` on 14.47 and `Q8` on 14.46; the transition
class is located structurally by its
`DEFAULT_TRANSITION_WITHOUT_ALPHA_ANIMATION` constant and `getValue(): int`.
Opening this screen does not modify any saved login or current session.
The production JVM regression requires two account rows followed by the new
third row, an untouched footer, idempotent binding and exact native navigation.
DEX checks validate captured registers, native navigation contracts and all
retained modal instructions.

## Quick save selection and destination

Quick save remains an optional, default-off patch.
The flattened application component service provider is `v4` on 14.46 and `s4`
on 14.47. On 14.47 `v4` provides an unrelated object; checking only field existence
cannot establish the service contract. DEX regression now requires a native
consumer to cast `s4.get()` to PinService, and the 14.47 JVM fixture makes the
obsolete provider fail immediately.
A short tap toggles only the native `saved_to_profile` flag through
`PinService.reconcilePinBoards`. The Pin appears in the profile's unorganized
saved Pins, rather than automatically going to the last-used board. Long press
opens the native board picker. Board and section arguments remain null, so
existing board selections are retained. Even a board-only Pin can now be saved
to the profile directly without opening the picker. A subsequent tap removes
only the profile flag, preserving saves in boards. Production binding fixtures
cover this round trip and assert null board/section mutation arguments on 14.46
and 14.47, alongside earlier supported binding generations.

## Radial board regression

Native board menus call `ContextMenuView.m(event, null)`. A callback-only
selection resolver therefore loses the board and reports a missing Pin image.
`RadialSelection` now preserves the event as well as the optional Pin callback.
The exact board in the event wins over a cover or unrelated callback Pin.

Both flattened event generations store the selected grid model in public field
`a`; on 14.46 the `a()` accessor returns an anchor View, while 14.47 returns the
model. Pin callbacks `gcx` and `esu` hold the Pin in field `b`; their similarly
named native callbacks are void actions, not model accessors. Older event
accessors remain a fallback. Only recognized boards/Pins are accepted, and every
menu opening clears its prior selection.

Find the native contracts with local targeted searches:

```sh
rg -n 'account_switcher_toolbar_title' <extraction>/sources
rg -n 'PREF_MY_USER_USER_ACCOUNTS_4' <extraction>/sources
rg -n 'contextMenuView.m|contextMenuView2.m' <extraction>/sources/defpackage/{tt4,etx}.java
```

Cross-check the affected methods in raw DEX because JADX aliases and failed
decompilations can obscure the original parameter/register contracts.
`test_radial_selection.py` exercises null board callbacks, board/cover identity,
selected Pin callbacks, legacy View accessors and cleared/unknown selections.
The DEX verifier also requires the bridge to pass both event and callback.
