package app.browzomje.patches.pinterest.pin_menu.context_menu

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.patch.bytecodePatch
import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val PATCH_NAME = "Download pin from long press"
private const val EXTENSION_CLASS = "Lapp/browzomje/extension/pinterest/PinterestUtils;"

/**
 * Il metodo con cui il menu circolare — quello che compare tenendo premuto un pin — riceve i propri
 * tasti, prima di disporli sull'arco.
 *
 * <p>**Un fingerprint insolitamente solido**, per gli standard di Pinterest: la classe che lo
 * definisce, `ContextMenuView`, ha un nome pulito. Non è offuscata perché viene inflatata per nome
 * dai layout XML, e R8 non può rinominare una classe citata in un file di risorse. Il nome del
 * *metodo* invece è accorciato (`n0` su 14.32.0), quindi non lo si nomina: è l'unico metodo `void`
 * della classe che prende una `List`, e tanto basta.
 *
 * <p>Agganciarsi qui, e non alla disposizione dei tasti, è ciò che rende il tasto aggiunto
 * indistinguibile dagli altri: la lista viene consegnata *prima* che il menu calcoli le posizioni,
 * quindi angolo, dimensione, animazione d'ingresso e selezione al rilascio se ne occupa lui.
 */
internal object ContextMenuItemsFingerprint : Fingerprint(
    definingClass = "Lcom/pinterest/ui/menu/ContextMenuView;",
    returnType = "V",
    parameters = listOf("Ljava/util/List;"),
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
)

private object ContextMenuShowFingerprint : Fingerprint(
    definingClass = "Lcom/pinterest/ui/menu/ContextMenuView;",
    returnType = "V",
    custom = { method, _ ->
        method.name in setOf("n", "m") && method.parameterTypes.map(CharSequence::toString) in setOf(
            listOf("Lq80/d;", "Lde/b;"),
            listOf("Lb90/d;", "Lgp1/c;"),
            listOf("Lbp80;", "Lgcx;"),
            listOf("Lua90;", "Lesu;"),
        )
    },
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
)

private object ComposePinMenu : Fingerprint(
    returnType = "V",
    custom = { method, owner ->
        (owner.type == "Lja3/u0;" && method.parameterTypes.map(CharSequence::toString) ==
            listOf("Landroid/app/Activity;", "Lrd2/z;", "Ll22/e;")) ||
            (owner.type == "Lbbr;" && method.name == "l" && method.parameterTypes.map(CharSequence::toString) ==
                listOf("Landroid/app/Activity;", "Lhb90;", "Lsz3;")) ||
            (owner.type == "Lk1r;" && method.name == "onEventMainThread" &&
                method.parameterTypes.map(CharSequence::toString) == listOf("Lop80;"))
    },
)

private object ComposePinAction : Fingerprint(
    custom = { _, owner -> owner.type in setOf("Lja3/g;", "Lrvq;", "Ln9r;") },
    name = "invokeSuspend",
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
)

private const val COMPOSE_DOWNLOAD = "Lapp/browzomje/extension/pinterest/ComposePinDownload;"

/**
 * Aggiunge un tasto "scarica" al menu circolare che compare tenendo premuto un pin, così l'immagine
 * si salva senza doverlo aprire.
 *
 * <p>Il tasto si comporta come gli altri — si trascina e si rilascia sopra — e non perché lo
 * riproduciamo noi: si accoda alla stessa lista che il menu riceve, e da lì in poi è il menu a
 * disporlo, animarlo e selezionarlo. Anche l'azione passa per la strada normale, perché il menu
 * esegue i propri tasti con un banale `OnClickListener`.
 *
 * <p>L'iniezione è in testa al metodo: la lista va arricchita **prima** che il menu la legga per
 * calcolare le posizioni sull'arco.
 */
@Suppress("unused")
val contextMenuDownloadPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Adds a download action to the long-press pin menu, including the list layout on Pinterest 14.45.0.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    extendWith("extensions/extension.mpe")

    execute {
        val method = ContextMenuItemsFingerprint.methodOrNull
        if (method == null) {
            PatchLog.warn(
                PATCH_NAME,
                "ContextMenuView's item list method not found: no download button is added.",
            )
            return@execute
        }

        // p0 è il menu, p1 la lista dei tasti. Si scrivono per nome: in testa al metodo sono
        // certamente ancora i parametri, e calcolarne l'indice è il modo di sbagliare in silenzio.
        val bindsSelection = packageMetadata.versionName in setOf("14.44.0", "14.45.0", "14.46.0", "14.47.0")
        val addItem = if (bindsSelection) "addBoundContextMenuDownloadItem" else "addContextMenuDownloadItem"
        if (bindsSelection) {
            val show = ContextMenuShowFingerprint.method
            val latest = packageMetadata.versionName in setOf("14.46.0", "14.47.0")
            val lastParameter = if (latest) "p2" else "p1"
            val signature = if (latest) "Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;"
                else "Ljava/lang/Object;Ljava/lang/Object;"
            show.addInstructions(
                0,
                "invoke-static/range { p0 .. $lastParameter }, " +
                    "$EXTENSION_CLASS->bindContextMenuDownloadSelection($signature)V",
            )
            PatchLog.hooked(PATCH_NAME, show, "bind the native long-press selection")
        }
        method.addInstructions(
            0,
            "invoke-static/range { p0 .. p1 }, " +
                "$EXTENSION_CLASS->$addItem(Ljava/lang/Object;Ljava/util/List;)V",
        )
        PatchLog.hooked(PATCH_NAME, method, "long-press menu items")

        if (packageMetadata.versionName in setOf("14.45.0", "14.46.0", "14.47.0")) {
            val latest = packageMetadata.versionName in setOf("14.46.0", "14.47.0")
            val newest = packageMetadata.versionName == "14.47.0"
            val compose = ComposePinMenu.method
            val code = compose.implementation!!.instructions
            val nativeOptions = code.indexOfFirst {
                it.opcode == Opcode.INVOKE_VIRTUAL && (it as? ReferenceInstruction)?.reference.toString() ==
                    (if (newest) "Lsvu;->A(Lhtx;)Ljava/util/ArrayList;" else if (latest) "Luut;->v(Lmcx;)Ljava/util/ArrayList;" else "Lh82/a;->q(Lia3/s0;)Ljava/util/ArrayList;")
            }
            check(nativeOptions >= 0 && code[nativeOptions + 1].opcode == Opcode.MOVE_RESULT_OBJECT)
            val listRegister = (code[nativeOptions + 1] as OneRegisterInstruction).registerA
            compose.addInstructions(nativeOptions + 2, """
                invoke-static/range {v$listRegister .. v$listRegister}, $COMPOSE_DOWNLOAD->append(Ljava/util/ArrayList;)V
            """.trimIndent())
            compose.addInstructions(0, """
                const-class v0, ${if (newest) "Ljnb;" else if (latest) "Lwib;" else "Lia3/z;"}
                const-class v1, ${if (newest) "Ltxm;" else if (latest) "Lilm;" else "Ld52/o0;"}
                invoke-static {v0, v1}, $COMPOSE_DOWNLOAD->configure(Ljava/lang/Class;Ljava/lang/Class;)V
            """.trimIndent())
            PatchLog.hooked(PATCH_NAME, compose, "Compose long-press download item")

            val action = ComposePinAction.method
            val actionCode = action.implementation!!.instructions
            val repin = actionCode.indexOfFirst {
                it.opcode == Opcode.SGET_OBJECT && (it as? ReferenceInstruction)?.reference.toString() ==
                    (if (newest) "Lgtx;->REPIN:Lgtx;" else if (latest) "Llcx;->REPIN:Llcx;" else "Lia3/r0;->REPIN:Lia3/r0;")
            }
            val decision = repin + if (latest) 1 else 2
            check(repin >= 0 && actionCode[decision].opcode == Opcode.IF_NE)
            val pin = actionCode[repin - 4] as TwoRegisterInstruction
            check(pin.opcode == Opcode.IGET_OBJECT && (pin as ReferenceInstruction).reference.toString() ==
                (if (newest) "Lbd;->a:Lrxw;" else if (latest) "Lcd;->a:Lihw;" else "Lia3/a;->a:Lcom/pinterest/api/model/uu;"))
            val option = actionCode[decision] as TwoRegisterInstruction
            val scratch = (actionCode[repin] as OneRegisterInstruction).registerA
            check(option.registerB == scratch)
            val unit = actionCode.filter {
                it.opcode == Opcode.SGET_OBJECT && (it as? ReferenceInstruction)?.reference.toString() ==
                    "Lkotlin/Unit;->a:Lkotlin/Unit;"
            }.first() as ReferenceInstruction
            action.addInstructionsWithLabels(repin, """
                invoke-static {v${option.registerA}, v${pin.registerA}}, $COMPOSE_DOWNLOAD->download(Ljava/lang/Object;Ljava/lang/Object;)Z
                move-result v$scratch
                if-eqz v$scratch, :morphe_native_option
                sget-object v$scratch, ${unit.reference}
                return-object v$scratch
            """.trimIndent(), ExternalLabel("morphe_native_option", actionCode[repin]))
            PatchLog.hooked(PATCH_NAME, action, "Compose long-press selected pin")
        }
    }
}
