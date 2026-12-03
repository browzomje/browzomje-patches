package app.browzomje.patches.pinterest.screenshot.hide_screenshot_share

import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.inputRegisterCount
import app.browzomje.patches.shared.returnVoidWhen
import com.android.tools.smali.dexlib2.AccessFlags

private const val EXTENSION_CLASS = "Lapp/browzomje/extension/pinterest/PinterestUtils;"
private const val PATCH_NAME = "Hide screenshot share menu"

/** Input register at the given offset, counting the receiver for instance methods. */
private fun MutableMethod.inputRegister(offset: Int): Int =
    implementation!!.registerCount - inputRegisterCount() + offset

@Suppress("unused")
val hideScreenshotSharePatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Removes the panel Pinterest opens after a screenshot, and stops it watching for screenshots where possible.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    extendWith("extensions/extension.mpe")

    execute {
        var hooked = 0

        // The first input is the closeup fragment in both legacy layouts.
        LegacyScreenshotFunnelFingerprint.methodOrNull?.let { method ->
            val register = method.inputRegister(0)
            val injected = method.returnVoidWhen(
                "invoke-static/range { v$register .. v$register }, " +
                    "$EXTENSION_CLASS->blockLegacyScreenshotFlow(Ljava/lang/Object;)Z",
            )
            if (injected) {
                PatchLog.hooked(PATCH_NAME, method, "legacy closeup funnel")
                hooked++
            } else {
                PatchLog.warn(
                    PATCH_NAME,
                    "legacy funnel found (${method.definingClass}->${method.name}) but its " +
                        "register frame has no room for the check: left untouched.",
                )
            }
        } ?: PatchLog.warn(
            PATCH_NAME,
            "legacy screenshot funnel not found: on the old closeup the panel will still " +
                "appear. Anchor: the \"has_api\" literal, see pinterest/PATCHING_MEMORY.md.",
        )

        // The second declared parameter is the effect passed to the processor.
        SbaScreenshotProcessorFingerprint.methodOrNull?.let { method ->
            val receiver = if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
            val register = method.inputRegister(receiver + 1)
            val injected = method.returnVoidWhen(
                "invoke-static/range { v$register .. v$register }, " +
                    "$EXTENSION_CLASS->blockScreenshotEffect(Ljava/lang/Object;)Z",
            )
            if (injected) {
                PatchLog.hooked(PATCH_NAME, method, "SBA effect processor")
                hooked++
            } else {
                PatchLog.warn(
                    PATCH_NAME,
                    "SBA processor found (${method.definingClass}->${method.name}) but its " +
                        "register frame has no room for the check: left untouched.",
                )
            }
        } ?: PatchLog.warn(
            PATCH_NAME,
            "SBA screenshot processor not found: on the new closeup the panel will still " +
                "appear. Anchor: \"sg_android_closeup_screenshot_api_14\".",
        )

        // The generic observer gate needs no screen-specific argument.
        GenericScreenshotObserverFingerprint.methodOrNull?.let { method ->
            val injected = method.returnVoidWhen(
                "invoke-static { }, $EXTENSION_CLASS->blockScreenshotObserver()Z",
            )
            if (injected) {
                PatchLog.hooked(PATCH_NAME, method, "generic screenshot observer")
                hooked++
            } else {
                PatchLog.warn(
                    PATCH_NAME,
                    "generic observer found (${method.definingClass}->${method.name}) but its " +
                        "register frame has no room for the check: left untouched.",
                )
            }
        } ?: PatchLog.warn(
            PATCH_NAME,
            "generic screenshot observer not found: screenshots taken outside an open pin " +
                "will still bring up the panel. Anchor: \"sg_android_new_screenshot_api_14\".",
        )

        check(hooked > 0) {
            "No screenshot paths were hooked. " +
                "See pinterest/PATCHING_MEMORY.md."
        }
    }
}
