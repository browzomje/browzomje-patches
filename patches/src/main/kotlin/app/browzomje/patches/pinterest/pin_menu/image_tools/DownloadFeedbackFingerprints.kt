package app.browzomje.patches.pinterest.pin_menu.image_tools

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

// Native modern image writer: stable directory format and framework input types.
internal object NativeImageWriterFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("100PINT%s%s"),
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.parameters.size == 5 && method.parameters.take(4).map { it.type } == listOf(
            "Landroid/content/Context;", "Ljava/io/InputStream;", "Ljava/lang/String;", "Z",
        )
    },
)

// Pin image writer success, distinct from generic sharing and export callbacks.
internal fun nativeImageSuccessFingerprint(handlerType: String) = Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/net/Uri;"),
    custom = { method, _ ->
        val fields = method.implementation?.instructions?.mapNotNull {
            (it as? ReferenceInstruction)?.reference as? FieldReference
        }.orEmpty()
        fields.any { it.name == "pin_image_download_success" } &&
            fields.any { it.definingClass == handlerType && it.type == "Z" }
    },
)

// The presenter exposes the public GestaltToast type; no obfuscated owner is pinned.
internal object NativeToastPresenterFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Lcom/pinterest/gestalt/toast/GestaltToast;"),
    custom = { _, classDef ->
        classDef.methods.any { method ->
            method.implementation?.instructions?.any { instruction ->
                val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                ref?.toString() == "Landroid/content/res/Resources;->getString(I)Ljava/lang/String;"
            } == true
        }
    },
)
