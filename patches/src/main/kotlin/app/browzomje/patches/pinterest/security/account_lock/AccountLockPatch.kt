package app.browzomje.patches.pinterest.security.account_lock

import app.browzomje.patches.pinterest.morphe_settings.morpheSettingsEntryPatch
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.forceReturn
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch

private const val PATCH_NAME = "Account lock"
private const val EXTENSION = "Lapp/browzomje/extension/pinterest/AccountLock;"

/**
 * Launch lock screen where the password picks the account.
 *
 * Needs the saved-account row hooks installed by "Morphe settings entry" (14.46.0 and 14.47.0
 * only), because the account switch is performed through Pinterest's own account rows. See
 * docs/pinterest/ACCOUNT_LOCK.md.
 */
@Suppress("unused")
val accountLockPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Shows a lock screen on launch. Each saved account gets its own password, and the password you type opens that account. Passwords are set in Morphe settings.",
    default = false,
) {
    compatibleWith(
        Compatibility(
            name = "Pinterest",
            packageName = "com.pinterest",
            apkFileType = ApkFileType.APK,
            targets = listOf(AppTarget(version = "14.46.0"), AppTarget(version = "14.47.0")),
        )
    )
    dependsOn(morpheSettingsEntryPatch)
    extendWith("extensions/extension.mpe")

    execute {
        check(packageMetadata.versionName in setOf("14.46.0", "14.47.0")) {
            "$PATCH_NAME needs the saved-account row hooks that exist on 14.46.0 and 14.47.0"
        }
        val create = AccountLockMainCreateFingerprint.method
        // Same entry-time capture as the startup-tab patch: p0 is the activity, p1 the saved state.
        create.addInstructions(
            0,
            "invoke-static/range {p0 .. p1}, $EXTENSION->onMainCreate(Ljava/lang/Object;Ljava/lang/Object;)V",
        )
        // The settings row only appears when this patch is part of the build.
        mutableClassDefBy(EXTENSION).methods.single { it.name == "isAvailable" }
            .forceReturn("const/4 v0, 0x1\nreturn v0")
        PatchLog.hooked(PATCH_NAME, create, "lock screen before the main UI; account switch via native rows")
    }
}
