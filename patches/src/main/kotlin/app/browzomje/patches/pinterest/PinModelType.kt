package app.browzomje.patches.pinterest

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.BytecodePatchContext

private object PinModuleUpdate : Fingerprint(
    definingClass = "Lcom/pinterest/activity/pin/view/modules/PinCloseupBaseModule;",
    name = "updatePin",
    returnType = "V",
    custom = { method, _ -> method.parameterTypes.size == 1 },
)

/** Resolve the Pin model through its public UI consumer, including flattened R8 names. */
internal object PinModelType {
    context(patchContext: BytecodePatchContext)
    val type: String
        get() = PinModuleUpdate.originalMethod.parameterTypes.single().toString()
}
