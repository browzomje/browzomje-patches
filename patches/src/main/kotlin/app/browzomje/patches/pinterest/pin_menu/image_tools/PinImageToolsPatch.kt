package app.browzomje.patches.pinterest.pin_menu.image_tools

import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.addInstructionsAfterSuperConstructor
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.Fingerprint
import app.browzomje.patches.shared.returnVoidWhen
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

@Suppress("unused")
val pinImageInfoPatch = bytecodePatch(
    name = "Show pin image information",
    description = "Shows optional image dimensions and format below the image or instead of like/comment actions.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    extendWith("extensions/extension.mpe")
    execute {
        val method = PinModuleUpdateFingerprint.method
        method.addInstructions(0,
            "invoke-static/range { p0 .. p1 }, " +
                "Lapp/browzomje/extension/pinterest/PinImageDetails;->bind(Ljava/lang/Object;Ljava/lang/Object;)V",
        )
        PatchLog.hooked("Show pin image information", method, "bind inline metadata to module Pin")
    }
}

@Suppress("unused")
val highestQualityImagePatch = bytecodePatch(
    name = "Download images in highest available quality",
    description = "Checks for an original image before downloading, with automatic fallback to the largest available app variant.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    dependsOn(pinImageInfoPatch)
    extendWith("extensions/extension.mpe")
    execute {
        val writer = NativeImageWriterFingerprint.method
        val callbackType = writer.parameterTypes.last()
        writer.addInstructions(0,
            "invoke-static/range {p0 .. p4}, " +
                "Lapp/browzomje/extension/pinterest/DownloadFeedback;->nativeCallback(Landroid/content/Context;Ljava/io/InputStream;Ljava/lang/String;ZLjava/lang/Object;)Ljava/lang/Object;\n" +
                "move-result-object p4\ncheck-cast p4, $callbackType",
        )
        PatchLog.hooked("Download images in highest available quality", writer, "native image completion destination")
        val presenter = NativeToastPresenterFingerprint.classDef
        var lookups = 0
        presenter.methods.forEach { method ->
            method.implementation?.instructions?.toList()?.forEachIndexed { at, instruction ->
                val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                if (ref?.toString() == "Landroid/content/res/Resources;->getString(I)Ljava/lang/String;") {
                    val call = instruction as FiveRegisterInstruction
                    check(call.registerCount == 2)
                    method.replaceInstruction(at,
                        "invoke-static {v${call.registerC}, v${call.registerD}}, " +
                            "Lapp/browzomje/extension/pinterest/DownloadFeedback;->getString(Landroid/content/res/Resources;I)Ljava/lang/String;",
                    )
                    lookups++
                }
            }
        }
        check(lookups > 0) { "Missing native toast resource lookup" }
        PatchLog.hooked("Download images in highest available quality", NativeToastPresenterFingerprint.method,
            "image success message destination")
        val storage = NativeImageInsertFingerprint.method
        val inserts = storage.implementation!!.instructions.mapIndexedNotNull { index, instruction ->
            val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            if (ref?.toString() == "Landroid/content/ContentResolver;->insert(Landroid/net/Uri;Landroid/content/ContentValues;)Landroid/net/Uri;") index else null
        }
        check(inserts.size == 1) { "Expected one native image MediaStore insert" }
        val index = inserts.single()
        val call = storage.implementation!!.instructions[index] as FiveRegisterInstruction
        check(call.registerCount == 3)
        storage.replaceInstruction(index,
            "invoke-static {v${call.registerC}, v${call.registerD}, v${call.registerE}}, " +
                "Lapp/browzomje/extension/pinterest/NativeImageStorage;->insert(Landroid/content/ContentResolver;Landroid/net/Uri;Landroid/content/ContentValues;)Landroid/net/Uri;",
        )
        PatchLog.hooked("Download images in highest available quality", storage, "unify native image destination")
        val legacy = NativeImageDirectoryFingerprint.method
        val constructors = legacy.implementation!!.instructions.mapIndexedNotNull { at, instruction ->
            val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            if (ref?.toString() == "Ljava/io/File;-><init>(Ljava/io/File;Ljava/lang/String;)V") at else null
        }
        check(constructors.size == 1) { "Expected one native legacy image directory" }
        val at = constructors.single()
        val receiver = (legacy.implementation!!.instructions[at] as FiveRegisterInstruction).registerC
        legacy.addInstructions(at + 1,
            "invoke-static/range {v$receiver .. v$receiver}, " +
                "Lapp/browzomje/extension/pinterest/NativeImageStorage;->legacyDirectory(Ljava/io/File;)Ljava/io/File;\n" +
                "move-result-object v$receiver",
        )
        PatchLog.hooked("Download images in highest available quality", legacy, "configurable legacy image destination")
        val native = NativeImageDownloadFingerprint.method
        val success = nativeImageSuccessFingerprint(native.definingClass).method
        val gates = success.implementation!!.instructions.mapIndexedNotNull { at, instruction ->
            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            if (instruction.opcode == Opcode.IGET_BOOLEAN && field?.definingClass == native.definingClass) at else null
        }
        check(gates.size == 1) { "Expected one native image success presentation gate" }
        val gate = gates.single()
        val result = (success.implementation!!.instructions[gate] as OneRegisterInstruction).registerA
        // Select the native success/cleanup branch; the other branch schedules a share upsell.
        success.replaceInstruction(gate, "const/4 v$result, 0x1")
        PatchLog.hooked("Download images in highest available quality", success, "native image success without share upsell")
        success.addInstructions(0,"invoke-static/range {p0 .. p0}, Lapp/browzomje/extension/pinterest/DownloadFeedback;->finishAttempt(Ljava/lang/Object;)V")
        mutableClassDefBy(native.definingClass).methods.filter {
            it.returnType=="V" && it.accessFlags and 8 == 0 && it.parameterTypes.map(CharSequence::toString)==listOf("Ljava/lang/Throwable;") && it.implementation!=null
        }.forEach { it.addInstructions(0,"invoke-static/range {p0 .. p0}, Lapp/browzomje/extension/pinterest/DownloadFeedback;->finishAttempt(Ljava/lang/Object;)V") }

        NativeImageDownloadConstructorFingerprint.method.addInstructionsAfterSuperConstructor(
            "invoke-static/range { p0 .. p2 }, " +
                "Lapp/browzomje/extension/pinterest/NativeImageDownload;->capture(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;)V",
        )
        check(native.returnVoidWhen(
            "invoke-static/range { p0 .. p3 }, " +
                "Lapp/browzomje/extension/pinterest/NativeImageDownload;->intercept(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z",
        )) { "Native image download has no free local register" }
        PatchLog.hooked("Download images in highest available quality", native, "shared native image pipeline")
    }
}

// Public non-obfuscated lifecycle contract. Every closeup module calls this base implementation.
private object PinModuleUpdateFingerprint : Fingerprint(
    definingClass = "Lcom/pinterest/activity/pin/view/modules/PinCloseupBaseModule;",
    name = "updatePin",
    returnType = "V",
    custom = { method, _ -> method.parameters.size == 1 },
)

private object NativeImageDownloadFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Lkotlin/jvm/functions/Function1;", "Lkotlin/jvm/functions/Function0;"),
    custom = { method, _ ->
        method.implementation?.instructions?.any { instruction ->
            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            field?.name == "PIN_DOWNLOAD_BUTTON"
        } == true
    },
)

private object NativeImageDownloadConstructorFingerprint : Fingerprint(
    name = "<init>",
    custom = { method, classDef ->
        method.parameters.take(2).map { it.type } == listOf("Ljava/lang/String;", "Ljava/lang/String;") &&
            classDef.methods.any { candidate ->
                candidate.returnType == "V" && candidate.parameters.map { it.type } == listOf(
                    "Landroid/content/Context;", "Lkotlin/jvm/functions/Function1;", "Lkotlin/jvm/functions/Function0;",
                ) && candidate.implementation?.instructions?.any { instruction ->
                    val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
                    field?.name == "PIN_DOWNLOAD_BUTTON"
                } == true
            }
    },
)

// The native writer's failure diagnostic and Images collection survive obfuscation.
private object NativeImageInsertFingerprint : Fingerprint(
    strings = listOf("Device failed to resolve "),
    custom = { method, _ ->
        method.implementation?.instructions?.any { instruction ->
            val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
            field?.definingClass == "Landroid/provider/MediaStore\$Images\$Media;"
        } == true
    },
)

private object NativeImageDirectoryFingerprint : Fingerprint(
    strings = listOf("100PINT%s%s"),
    custom = { method, _ ->
        method.parameters.isEmpty() && method.implementation?.instructions?.any { instruction ->
            val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            ref?.toString() == "Ljava/io/File;-><init>(Ljava/io/File;Ljava/lang/String;)V"
        } == true
    },
)
