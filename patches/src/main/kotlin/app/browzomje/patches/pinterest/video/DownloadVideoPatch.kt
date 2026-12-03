package app.browzomje.patches.pinterest.video

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.addInstructionsAfterSuperConstructor
import app.browzomje.patches.pinterest.OverflowMenuBuilderFingerprint
import app.browzomje.patches.pinterest.PinModelType

private const val EXTENSION_CLASS = "Lapp/browzomje/extension/pinterest/PinterestUtils;"
private const val PATCH_NAME = "Download video"

@Suppress("unused")
val downloadVideoPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Adds a \"Download video\" option to the pin menu, saving the clip to the Downloads folder.",
    default = true
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    extendWith("extensions/extension.mpe")

    execute {
        val tracksBuilder = VideoTracksBuilderFingerprint.method
        val pinBuilder = videoPinBuilderFingerprint(PinModelType.type, tracksBuilder.returnType).method
        pinBuilder.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $EXTENSION_CLASS->setCurrentVideoPin(Ljava/lang/Object;)V",
        )
        PatchLog.hooked(PATCH_NAME, pinBuilder, "video pin capture")

        tracksBuilder.addInstructions(
            0,
            "invoke-static/range { p0 .. p1 }, $EXTENSION_CLASS->setCurrentVideoTracks(Ljava/lang/String;Ljava/util/Map;)V",
        )
        PatchLog.hooked(PATCH_NAME, tracksBuilder, "video formats capture")

        val menuMethod = OverflowMenuBuilderFingerprint.method
        val at = menuMethod.addInstructionsAfterSuperConstructor(
            "invoke-static/range { p0 .. p0 }, $EXTENSION_CLASS->addDownloadVideoOption(Ljava/lang/Object;)V",
        )
        PatchLog.hooked(PATCH_NAME, menuMethod, "pin menu option, after super at $at")
    }
}
