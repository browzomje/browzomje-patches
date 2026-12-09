package app.browzomje.patches.pinterest.pin_menu.image_tools

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.*
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.addInstructionsBeforeEveryReturnUsingParameters

private fun imageActionBinder(pinType: String) = Fingerprint(
    returnType="V",
    custom={method,owner ->
        method.parameterTypes.map(CharSequence::toString).let { it.size==2&&it[0]=="I"&&it[1] == pinType } &&
            owner.fields.any { it.type=="Lcom/pinterest/gestalt/button/view/GestaltButton;" } &&
            owner.fields.any { it.type=="Lcom/pinterest/gestalt/splitButton/view/GestaltSplitButton;" }
    },
)
private object ImageActionModule : Fingerprint(
    definingClass="Lcom/pinterest/activity/pin/view/modules/PinCloseupBaseModule;",name="updatePin",returnType="V",
    custom={method,_->method.parameterTypes.size==1},
)
@Suppress("unused")
val imageDownloadButtonPatch=bytecodePatch(
    name="Show image download button",
    description="Adds an image download action before Save, with a separate row when space is limited.",default=true,
){
    compatibleWith(Compatibility(name="Pinterest",packageName="com.pinterest",apkFileType=ApkFileType.APK,
        targets=listOf(AppTarget(version="14.44.0"),AppTarget(version="14.45.0"),AppTarget(version="14.46.0"),AppTarget(version="14.47.0"))))
    dependsOn(highestQualityImagePatch)
    extendWith("extensions/extension.mpe")
    execute{
        mutableClassDefBy("Lapp/browzomje/extension/pinterest/ImageDownloadButton;").methods.single { it.name=="available" }
            .replaceInstruction(0,"const/4 v0, 0x1")
        val binder=imageActionBinder(app.browzomje.patches.pinterest.PinModelType.type).method
        check(binder.addInstructionsBeforeEveryReturnUsingParameters(
            "invoke-static/range {p0 .. p2}, Lapp/browzomje/extension/pinterest/ImageDownloadButton;->bindButton(Ljava/lang/Object;ILjava/lang/Object;)V")>0)
        PatchLog.hooked("Show image download button",binder,"bind responsive image download action")
        ImageActionModule.method.addInstructions(0,
            "invoke-static/range {p0 .. p1}, Lapp/browzomje/extension/pinterest/ImageDownloadButton;->bindModule(Ljava/lang/Object;Ljava/lang/Object;)V")
    }
}
