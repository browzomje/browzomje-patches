# Account lock

Opt-in patch (`default = false`), Pinterest 14.46.0 and 14.47.0 only. It depends on
"Morphe settings entry", which installs the saved-account row hooks.

## Look and input

The lock copies Pinterest's own look: the app's launcher icon, warm-grey round keys, a red confirm key and
the app's light or dark palette (`LockTheme`, taken from the app's current day/night setting, so Pinterest's
own theme override is followed). The system keyboard is not used. `PinPadView` is a number pad with PIN
dots, 4 to 12 digits, confirmed with the red key; long-press backspace clears. The same pad is used to set a
PIN in Morphe settings. The loading screen uses the same palette. Passwords set before this change can
contain letters and cannot be typed on the pad; set each account's PIN again.

## Behavior

- Once per app process, a full-screen lock covers the main UI. It is shown from
  `MainActivity.onCreate` (stable class and method, the same anchor as the startup-tab
  patch), posted to the main looper so Pinterest finishes its own start-up first.
- Each saved account can have one PIN, set in Morphe settings > Security > Account lock. Multiple
  accounts may share the same PIN, and each account is always verified individually on the lock
  screen (never unlocking other accounts automatically).
- On launch, Pinterest opens directly into the last active account if it has no PIN or its session
  is still open; otherwise the lock screen targets that specific account with its avatar and name.
- A **Switch account** button on the lock screen highlights the currently selected account and lets
  the user pick another saved account, prompting for a PIN only if the chosen account has one and
  its session has expired.
- A PIN must have 4 to 12 digits.
- Lock activation is automatic: if no account has a PIN, Pinterest opens without locking; if at
  least one account has a PIN, the lock is active.
- The lock returns after a fresh `MainActivity` launch (including manual account switches inside
  Pinterest) and after the app has been in the background for the configured timeout (`0`, `1`,
  `5`, `15`, `60`, or `180` minutes; default `5`).
- The **Account lock** row under **Security** uses a cogwheel icon to open the account sheet directly
  so unlocked accounts can set their own PIN. The timeout picker uses a top-left back arrow.
- Tapping a locked account opens **Change PIN** / **Disable PIN** directly when that account's
  authenticated session is still open within the configured timeout; otherwise it verifies that
  account's current PIN first. All PIN dialogs are marked `FLAG_SECURE`.
- While the lock is on, every activity window of the app is marked `FLAG_SECURE` (applied on create, on
  start, and when the switch or the PIN list changes in settings): the app shows blank in the recents list
  and cannot be screenshotted or screen-recorded. Turning the lock off removes the flag again. Dialog
  windows that Pinterest opens itself are separate windows and are not covered.
- Back minimizes the app instead of dismissing the lock. The lock window is `FLAG_SECURE`.
- After five wrong attempts the lock waits 30 s, doubling per failure up to 15 min. The
  counter is persisted, so restarting the app does not reset it. The same lockout applies when
  verifying a PIN to disable the lock or to open actions for an existing account PIN.
- The lock fails closed: any failure while setting up the lock UI keeps `unlocked = false` and
  moves the task back / finishes the activity rather than opening the app unlocked.
- The app is only unlocked after `AccountSwitchBridge` confirms the target account is already
  active or its native switch row closed the picker (or triggered `MainActivity` recreation). If
  switching fails or times out, the app remains locked with an error message.
- Diagnostics logs under channel `account-lock` never include account IDs or usernames.

## Storage

Separate preference file `morphe_account_lock`, not part of Morphe settings export/import, so
hashes never leave the device through a backup. Each account stores
`algorithm$iterations$salt$hash` (PBKDF2-HMAC-SHA256, 60,000 iterations, random 16-byte salt).
Plaintext passwords are never stored. Matching hashes every stored entry even after a hit.

This is an app-level privacy lock. It does not encrypt Pinterest's session data, and anyone with
root access or a way to clear app data can get around it. Forgotten passwords are recovered
by clearing the app's data, which also removes the saved logins.

## Account names

The saved-login store has no name format this patch can rely on, so `AccountNames` reads the
visible name from each account row of Pinterest's own picker and keeps it next to the id in the
lock's preferences. The active account's row is not reported by the hooks, so it is matched by
elimination (the single unclaimed `UserRep` row and the single saved id no other row used). Names
therefore appear after the picker has been opened once, which the lock does itself after unlocking.

## Account switching

No tokens or session files are touched. `AccountSwitchBridge`:

1. opens Pinterest's native account picker by long-pressing the bottom-bar profile tab,
   found structurally (long-clickable, visible, lower 40% of the screen, resource entry name
   containing "profile"). The row listener is armed before the long press, because the picker
   can bind its rows while the press is still being handled;
2. waits for the native row of the wanted account to bind (`AccountSwitcherActions` reports every
   saved-account row through `rowListener`), then 250 ms later performs that row's own click
   (falling back to a clickable child or close ancestor). If the picker is still open 2 s later it
   is closed;
3. if no inactive row for the account appears within 3.5 s, the account is already active. The picker
   is closed with the Back key sent to the picker's own window root (taken from a bound row after it is
   attached; at bind time a row's root is only the detached content view, which ignores Back). Nothing is
   ever tapped or clicked to close it, so no account can be selected by accident.

The lock dialog is shown synchronously from `MainActivity.onCreate`, so the home screen is never drawn first.

While the switch runs, a full-screen "Loading" screen replaces the lock, so neither the picker nor the
app is visible. A sheet-style picker has its own window above the loading screen, so the same cover is
added to that window before its first frame (rows bind before the window draws). The screen is removed
once the picker is closed or the switch was requested (with a 12 s safety timeout) and is shown again
for 2.5 s if the main activity is re-created by the switch.

The profile tab is found by its resource id `profile_menu_view` even when the floating bar is hidden (pin
pages and similar); only if that is missing does the structural search run. The picker is always opened,
because a remembered "active account" can be stale after a manual switch; once the picker has shown
other accounts and nothing new binds for 1 s, the wanted account is the active one and the picker is closed.

If the profile tab cannot be found (for example when the profile button is hidden), the app stays
locked and shows an error on the lock screen. Each step is shown on the `account-lock` line of the
Morphe settings Diagnostics screen without account IDs or usernames.

## Verification status

| Check | Status |
| --- | --- |
| `tests/pinterest/test_account_lock_store.py` (JVM, production store code) | Passes |
| `tests/pinterest/test_account_switcher_actions.py` after the `rowListener` change | Passes |
| Kotlin patch and Android UI classes compiled in this repository's Gradle build | Not run |
| Patch applied to an original 14.46.0 / 14.47.0 APK, DEX checked | Not run |
| Device: lock shown on cold start, no content flash before the lock | Not run |
| Device: profile-tab long press opens the picker on each supported version | Not run |
| Device: each password lands on the right account, including the already-active one | Not run |

Per AGENTS.md, treat the last four as unverified until recorded here. The profile-tab search
is the most likely part to need a version-specific adjustment.

## Localization

All user-visible strings for the lock screen, PIN prompts, settings row, dialogs, and loading cover
are stored in `extensions/extension/src/main/l10n/*.json` under `account_lock_*` keys (38 tables)
and resolved via `MorpheStrings.get(...)`. The top-level settings row is searchable in both the
active locale and English through `MorpheSettingsActivity`.
