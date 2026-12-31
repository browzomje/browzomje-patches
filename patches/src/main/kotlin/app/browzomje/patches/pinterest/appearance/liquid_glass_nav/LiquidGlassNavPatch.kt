package app.browzomje.patches.pinterest.appearance.liquid_glass_nav

import app.browzomje.patches.pinterest.morphe_settings.morpheSettingsEntryPatch
import app.browzomje.patches.shared.forceReturn
import app.browzomje.patches.shared.PatchLog
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch

private const val PATCH_NAME = "Liquid glass navigation"
private const val EXTENSION = "Lapp/browzomje/extension/pinterest/LiquidGlassNav;"

/**
 * Replaces the white rounded tiles of the floating bottom navigation with liquid glass (blur, lens
 * refraction and a bright rim over the live feed). The bar is found at runtime by its stable class
 * and resource names, so no obfuscated code is touched. Android 12 and newer; older versions keep
 * the white tiles. See docs/pinterest/LIQUID_GLASS_NAV.md.
 */
@Suppress("unused")
val liquidGlassNavPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Adds an optional Liquid Glass switch to Morphe navigation settings. Off by default. Requires Android 12 or newer.",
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
        val create = LiquidGlassMainCreateFingerprint.method
        create.addInstructions(
            0,
            "invoke-static/range {p0 .. p1}, $EXTENSION->onMainCreate(Ljava/lang/Object;Ljava/lang/Object;)V",
        )
        mutableClassDefBy(EXTENSION).methods.single { it.name == "isAvailable" }
            .forceReturn("const/4 v0, 0x1\nreturn v0")
        PatchLog.hooked(PATCH_NAME, create, "glass tiles for FloatingBottomNavBar, found by name at runtime")
    }
}
