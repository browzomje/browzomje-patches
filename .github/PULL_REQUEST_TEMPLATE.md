## Summary

<!-- Briefly describe what this PR changes and link any related issue (e.g. Fixes #123). -->

## Type of change

- [ ] Bug fix
- [ ] New patch or setting
- [ ] App version update / fingerprint update
- [ ] Documentation / CI / tests

## Target app and version

- App & exact version(s): <!-- e.g. Pinterest 14.47.0 -->
- Original APK checked (not pre-patched): <!-- Yes / No -->

## Screenshots / recordings (if UI changed)

Please resize large phone screenshots using `<img width="280" ... />` instead of raw `![image](url)` so the thread stays readable:

```html
<!-- Example -->
<img width="280" alt="Liquid Glass toggle" src="https://github.com/user-attachments/assets/example-id" />
```

## Contributor checklist (see `AGENTS.md`)

- [ ] New user-facing features expose a control in `MorpheSettingsActivity`, gated by `isAvailable()` (and `SDK_INT` if API-gated).
- [ ] Optional/experimental features are opt-in (`default = false`, excluded from `applyRecommended()`), and apply live without restart when feasible.
- [ ] All user-visible strings are added to every `extensions/extension/src/main/l10n/*.json` catalog (no hardcoded UI text in Java).
- [ ] New settings are searchable in both the active language and English (panel items added to `SettingsGroups.ENTRIES`).
- [ ] Guarded newer Android APIs are annotated with `@TargetApi(...)` (no Lint `NewApi` errors) and no unconditional per-frame `OnPreDrawListener` loops are used.
- [ ] No account IDs, usernames, tokens, PINs, credentials, device logs, or APKs are logged or committed.
- [ ] Commits use neutral English Conventional Commit messages.

## Verification

- [ ] `./gradlew build` (includes Android Lint)
- [ ] Standalone JVM tests (`tests/pinterest/test_*.py`)
- [ ] Localization check (`scripts/pinterest_l10n.py` / `tests/pinterest/check_settings_locales.py`)
- [ ] Patched original APK(s) + DEX checks (`Check*Dex.java`) — versions:
- [ ] Tested on Android device — behavior tested / skipped:
