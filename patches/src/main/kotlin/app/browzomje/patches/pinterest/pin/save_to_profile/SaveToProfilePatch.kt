package app.browzomje.patches.pinterest.pin.save_to_profile

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.bytecodePatch
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.addInstructionsBeforeEveryReturnUsingParameters

private const val PATCH_NAME = "Quick save to profile"
private const val EXTENSION = "Lapp/browzomje/extension/pinterest/QuickSave;"

private fun closeupSaveButton(pinType: String) = Fingerprint(
    returnType = "V",
    custom = { method, cls ->
        method.parameterTypes.map { it.toString() }.let { parameters ->
            parameters.size == 2 && parameters[0] == "I" &&
                parameters[1] == pinType &&
                cls.fields.any { it.type == "Lcom/pinterest/gestalt/button/view/GestaltButton;" } &&
                cls.fields.any { it.type == "Lcom/pinterest/gestalt/splitButton/view/GestaltSplitButton;" }
        }
    },
)

private object CloseupModule : Fingerprint(
    definingClass = "Lcom/pinterest/activity/pin/view/modules/PinCloseupBaseModule;",
    name = "updatePin",
    returnType = "V",
    custom = { method, _ -> method.parameters.size == 1 },
)

private object RadialShow : Fingerprint(
    definingClass = "Lcom/pinterest/ui/menu/ContextMenuView;",
    returnType = "V",

    custom = { method, _ -> method.parameters.size == 2 && method.name in setOf("n", "m") },
)

@Suppress("unused")
val saveToProfilePatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Tap Save to add or remove a Pin from your profile. Press and hold Save on an open Pin to choose a board.",
    default = false,
) {
    compatibleWith(Compatibility(
        name = "Pinterest",
        packageName = "com.pinterest",
        apkFileType = ApkFileType.APK,
        targets = listOf(AppTarget(version = "14.44.0"), AppTarget(version = "14.45.0"), AppTarget(version = "14.46.0"), AppTarget(version = "14.47.0")),
    ))
    extendWith("extensions/extension.mpe")

    execute {
        val closeup = closeupSaveButton(app.browzomje.patches.pinterest.PinModelType.type).method
        check(closeup.addInstructionsBeforeEveryReturnUsingParameters(
            "invoke-static/range { p0 .. p2 }, $EXTENSION->bindButton(Ljava/lang/Object;ILjava/lang/Object;)V",
        ) > 0) { "Close-up Save button binding not found" }
        PatchLog.hooked(PATCH_NAME, closeup, "bind profile toggle and board picker")

        val module = CloseupModule.method
        module.addInstructions(
            0,
            "invoke-static/range { p0 .. p1 }, $EXTENSION->bindModule(Ljava/lang/Object;Ljava/lang/Object;)V",
        )
        PatchLog.hooked(PATCH_NAME, module, "bind profile toggle to legacy close-up modules")

        val radial = RadialShow.method
        val latest = packageMetadata.versionName in setOf("14.46.0", "14.47.0")
        val lastParameter = if (latest) "p2" else "p1"
        val signature = if (latest) "Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;"
            else "Ljava/lang/Object;Ljava/lang/Object;"
        radial.addInstructions(
            0,
            "invoke-static/range { p0 .. $lastParameter }, $EXTENSION->bindRadial($signature)V",
        )
        PatchLog.hooked(PATCH_NAME, radial, "bind profile toggle to radial pin")
    }
}
