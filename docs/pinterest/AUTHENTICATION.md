# Pinterest authentication

## Morphe MicroG 8

The GmsCore support patch targets `app.morphe.android.gms`, used by Morphe MicroG
8.0 and newer. Its package query, signature metadata, account type, service
intents, content authorities and messaging routes use the same namespace. The
runtime Google sign-in guard checks that provider's Identity service. The
credential picker retains the Android sender opt-in and its original arguments.
Repatch the original application after updating this patch; installing a newer
MicroG alone cannot change routes already embedded in an APK. This build does
not route to the legacy `app.revanced.android.gms` provider.

The missing-provider message names Morphe MicroG 8.0+ in every language table.
The patch name remains **GmsCore support for Pinterest** so existing selections
remain usable.

`test_microg_signin.py` runs the production guard and picker bridge with JVM
stubs. It covers the new provider, an absent provider, a legacy-only provider,
Android sender modes, supplied options, finishing activities and launch errors.
`CheckMicroGRouteDex.java` checks real original/patched DEX routes, rejects legacy
routes and checks the framework provider, click guard and picker bridge. Verify
the final manifest separately for the matching query, signature metadata and
messaging namespace. These checks do not prove a completed Google login or push
delivery; those require a configured test account and a separate device run.

## Email/password failure report (#84)

The report concerns Pinterest 14.47.0 with patches 1.23.0. It describes a generic
sign-in error and supplies no authentication error trace. The cause is unresolved.
There is no verified email/password fix in this change.

Native reCAPTCHA initialization checks Play Services availability. The current
GmsCore patch rewrites matching service-package strings globally, including that
check. This is a possible interaction to isolate, not a confirmed cause.

Compare two builds made from the same original APK and patch source, changing
only whether **GmsCore support for Pinterest** is selected. Use an authorized
test account and enter credentials directly on the device. First try the build
with MicroG 8 support and a configured provider; then try the build without
GmsCore support. Record whether each reaches a session and whether the same
error occurs. Preserve existing sessions; no sign-out, data clearing or account
removal is required by these test instructions. An already authenticated session
cannot prove that a new email/password login works.

If only the GmsCore build fails, investigate provider and reCAPTCHA initialization
before changing telemetry or account-recovery hooks. If both fail, isolate the
other selected patches against the unpatched baseline. Keep raw authentication
logs, credentials and account information local. A shared result should contain
only versions, patch selections and a minimal reviewed technical outcome.
