package app.browzomje.patches.pinterest.security.account_lock

import app.morphe.patcher.Fingerprint

/**
 * The authenticated main activity. Same stable, non-obfuscated class and method that the
 * startup-tab patch hooks: the lock is shown once the user is signed in and the app opens.
 */
internal object AccountLockMainCreateFingerprint : Fingerprint(
    definingClass = "Lcom/pinterest/activityLibrary/activity/task/activity/MainActivity;",
    name = "onCreate", returnType = "V", parameters = listOf("Landroid/os/Bundle;"),
)
