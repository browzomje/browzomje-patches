package app.browzomje.patches.pinterest.morphe_settings

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.InlineSmaliCompiler
import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.inputRegisterCount
import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "Lapp/browzomje/extension/pinterest/PinterestUtils;"
private const val RUNTIME_NAMES_CLASS = "Lapp/browzomje/extension/pinterest/MorpheRuntimeNames;"
private const val PATCH_NAME = "Morphe settings entry"

/**
 * Aggiunge una voce "Morphe" alla lista (un `java.util.ArrayList` mutabile) delle Impostazioni
 * account, subito sotto l'header "Impostazioni"/"Account".
 *
 * La riga riusa la classe che Pinterest impiega per i link esterni (quella di "Teen safety
 * resources"), il cui costruttore prende l'URL da aprire: cliccandola l'app fa
 * `Uri.parse(url)` → `new Intent(ACTION_VIEW)` → `startActivity`, un Intent generico che
 * risolve verso il nostro intent-filter `morphe://` (vedi MorpheSettingsResourcePatch).
 *
 * Il nome di quella classe è offuscato e cambia a ogni versione (`i1` su 14.24, `j1` su 14.28):
 * lo si ricava qui dal dex e lo si deposita in `MorpheRuntimeNames` lato extension, così a
 * runtime non c'è nessun nome hardcodato. Vedi pinterest/OBFUSCATION_MAP.md.
 */
@Suppress("unused")
val morpheSettingsEntryPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Adds the \"Morphe\" item to the Account Settings list to open the toggle screen.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    dependsOn(morpheSettingsManifestPatch, morpheSettingsLabelPatch)
    extendWith("extensions/extension.mpe")

    execute {
        if (packageMetadata.versionName in setOf("14.46.0", "14.47.0")) {
            val accountRow = Fingerprint(
                definingClass = "Lcom/pinterest/feature/account/view/AccountSwitcherRowView;",
                returnType = "V",
                custom = { candidate, _ -> candidate.parameterTypes.size == 2 &&
                    candidate.parameterTypes[0].startsWith("L") && candidate.parameterTypes[1] == "Z" },
            ).method
            val accountModel = checkNotNull(classDefByOrNull { it.type == accountRow.parameterTypes[0].toString() })
            check(accountModel.fields.any { it.name == "a" && it.type == "Ljava/lang/String;" })
            // The native binder reuses p2 for a Gestalt object. Capture all inputs
            // at entry; View.post applies decoration after native binding/attachment.
            accountRow.addInstructions(0,
                "invoke-static/range { p0 .. p2 }, Lapp/browzomje/extension/pinterest/AccountSwitcherActions;->bind(Ljava/lang/Object;Ljava/lang/Object;Z)V",
            )
            PatchLog.hooked(PATCH_NAME, accountRow, "saved account row actions; native switch preserved")

            val accountModal = Fingerprint(
                name = "onViewCreated", returnType = "V",
                parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
                strings = listOf("accountSwitcherUiManager"),
            ).method
            val modalCode = accountModal.implementation!!.instructions
            val setterIndex = modalCode.indices.single { index ->
                val ref = (modalCode[index] as? ReferenceInstruction)?.reference as? MethodReference
                ref?.definingClass == "Lcom/pinterest/ui/components/users/UserRep;" &&
                    ref.returnType == "V" && ref.parameterTypes.map(CharSequence::toString) == listOf("Lkotlin/jvm/functions/Function0;")
            }
            val setter = modalCode[setterIndex] as FiveRegisterInstruction
            val constructor = modalCode[setterIndex - 1] as RegisterRangeInstruction
            val ref = (constructor as ReferenceInstruction).reference as MethodReference
            check(constructor.opcode == Opcode.INVOKE_DIRECT_RANGE && constructor.registerCount == 6 &&
                ref.name == "<init>" && ref.parameterTypes.map(CharSequence::toString) ==
                    List(4) { "Ljava/lang/Object;" } + "B")
            val modelRegister = constructor.startRegister + 3
            check(setter.registerC <= 15 && modelRegister <= 15)
            accountModal.addInstructions(setterIndex + 1,
                "invoke-static { v${setter.registerC}, v$modelRegister }, " +
                    "Lapp/browzomje/extension/pinterest/AccountSwitcherActions;->bindInactive(Ljava/lang/Object;Ljava/lang/Object;)V",
            )
            PatchLog.hooked(PATCH_NAME, accountModal, "saved account modal actions; native switch preserved")
            val transitionTypes = mutableListOf<String>()
            classDefForEach { owner ->
                if (owner.fields.any { it.name == "DEFAULT_TRANSITION_WITHOUT_ALPHA_ANIMATION" } &&
                    owner.methods.any { it.name == "getValue" && it.returnType == "I" && it.parameterTypes.isEmpty() }) transitionTypes.add(owner.type)
            }
            val transitionType = transitionTypes.single()
            val getter = if (packageMetadata.versionName == "14.47.0") "U8" else "Q8"
            accountModal.addInstructions(0, """
                const-string v0, "$getter"
                const-class v1, $transitionType
                invoke-static {v0, v1}, Lapp/browzomje/extension/pinterest/AccountSwitcherFooter;->configure(Ljava/lang/String;Ljava/lang/Class;)V
                invoke-static/range {p0 .. p1}, Lapp/browzomje/extension/pinterest/AccountSwitcherFooter;->schedule(Ljava/lang/Object;Ljava/lang/Object;)V
            """.trimIndent())
            PatchLog.hooked(PATCH_NAME, accountModal, "fixed add-account footer with native navigation")

        }
        val externalRow = SettingsExternalLinkRow.classDef
        val externalRowType = externalRow.type
        val rowTypes = mutableSetOf<String>()
        val rowInterface = externalRow.interfaces.single()
        classDefForEach { if (rowInterface in it.interfaces) rowTypes.add(it.type) }
        val method = settingsMenuListBuilder(externalRowType, rowTypes).method
        val instructions = method.implementation!!.instructions
        PatchLog.hooked(PATCH_NAME, method, "Settings list builder")

        // 1) Ancora: la costruzione del primo header di sezione, `new <header>(int)`.
        //    Corrisponde a `arrayList.add(new Header(settings_main_header_settings|account))`,
        //    l'header "Impostazioni"/"Account", SEMPRE presente. Il vecchio ancoraggio su
        //    "Support" era una sezione condizionale: per certi account non veniva costruita e
        //    la voce Morphe non compariva.
        //
        //    Attenzione: NON basta prendere il primo `<init>(int)` del package. Ci sono altre
        //    righe con quella firma — su 14.28.0 il primo in ordine di programma è uno
        //    spaziatore costruito dentro un `if`, e ancorandosi lì la voce Morphe compariva
        //    solo per alcuni account. L'header si distingue perché è l'unica classe usata per
        //    PIÙ sezioni ("Impostazioni", "Login", "Supporto", …): si sceglie quindi la classe
        //    `<init>(int)` costruita più volte nel metodo, e di quella la prima occorrenza.
        val intConstructorCounts = instructions
            .mapNotNull { it.settingsRowConstructorWithParameters(listOf("I"), externalRowType, rowTypes) }
            .groupingBy { it }
            .eachCount()
        check(intConstructorCounts.isNotEmpty()) {
            "No Settings row with (int) constructor in builder"
        }

        val headerClass = intConstructorCounts.maxByOrNull { it.value }!!
        if (headerClass.value < 2) {
            PatchLog.warn(
                PATCH_NAME,
                "candidate section header (${headerClass.key}) appears only once: " +
                    "it might be a spacer inside a conditional block and the Morphe " +
                    "option might not appear for all accounts.",
            )
        }
        PatchLog.info(
            PATCH_NAME,
            "section header: ${headerClass.key} (${headerClass.value} sections)",
        )

        val anchorIndex = instructions.indexOfFirst {
            it.settingsRowConstructorWithParameters(listOf("I"), externalRowType, rowTypes) == headerClass.key
        }
        check(anchorIndex != -1) { "Settings section header not found in builder" }

        // 2) Dalla ancora, la prima `List.add(Object)`: aggiunge l'header stesso, e il suo
        //    registro receiver è la lista in cui accodare anche la nostra voce.
        val addIndex = instructions.withIndex().drop(anchorIndex + 1).first { (_, instruction) ->
            (instruction.opcode == Opcode.INVOKE_VIRTUAL || instruction.opcode == Opcode.INVOKE_INTERFACE) &&
                instruction is ReferenceInstruction &&
                (instruction.reference as? MethodReference)?.let {
                    it.name == "add" && it.parameterTypes.size == 1
                } == true
        }.index

        val listRegister = (instructions[addIndex] as FiveRegisterInstruction).registerC
        val registerCount = method.implementation!!.registerCount

        // 3) Il nome offuscato della classe della riga "link esterno": è l'unico costruttore
        //    del package delle righe che prende una sola String (l'URL di destinazione).
        val rowClassType = instructions
            .firstNotNullOfOrNull { it.settingsRowConstructorWithParameters(listOf("Ljava/lang/String;"), externalRowType, rowTypes) }
        check(rowClassType != null) {
            "Settings \"external link\" row not found: without it the Morphe " +
                "entry cannot be built. See pinterest/OBFUSCATION_MAP.md."
        }

        // Da descrittore JVM (Lcom/pinterest/...;) a nome per Class.forName (com.pinterest....).
        val rowClassName = rowClassType.removePrefix("L").removeSuffix(";").replace('/', '.')
        PatchLog.info(PATCH_NAME, "row class resolved from dex: $rowClassName")

        val rowBinder = settingsMenuRowBinder(externalRow.interfaces.single()).method
        check(rowBinder.inputRegisterCount() == 2)
        rowBinder.addInstructions(
            0,
            "invoke-static/range {p0 .. p0}, " +
                "Lapp/browzomje/extension/pinterest/AccountMenuIcons;->schedule(Landroid/view/View;)V",
        )
        PatchLog.hooked(PATCH_NAME, rowBinder, "bind icons on native account settings rows")

        if (packageMetadata.versionName == "14.44.0") {
            val switchRow = instructions.indexOfFirst { instruction ->
                val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
                instruction.opcode == Opcode.SGET_OBJECT &&
                    field?.definingClass == "${SETTINGS_ROW_PACKAGE}k1;" &&
                    field.type == field.definingClass
            }
            check(switchRow > addIndex && switchRow + 1 < instructions.size)
            val branch = instructions[switchRow - 1]
            val append = instructions[switchRow + 1]
            check(branch.opcode == Opcode.IF_EQZ &&
                (branch as OffsetInstruction).codeOffset ==
                    branch.codeUnits + instructions[switchRow].codeUnits + append.codeUnits &&
                (append as? FiveRegisterInstruction)?.registerC == listRegister &&
                (append as? ReferenceInstruction)?.reference.toString() ==
                    "Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z"
            ) { "Unexpected native account switch row guard" }
            method.replaceInstruction(switchRow - 1, "nop")
            PatchLog.hooked(PATCH_NAME, method, "show native account switcher in account settings")
        }

        // 4) L'iniezione della voce e rimozione dell'header "Accedi":
        //    ATTENZIONE all'ordine: si inserisce prima al return (più avanti nel metodo),
        //    poi a addIndex + 1, poi in testa (punto 5), così nessun indice precedente si sposta.
        val returnIndex = instructions.withIndex().drop(addIndex + 1).first { (_, instruction) ->
            instruction.opcode == Opcode.RETURN_OBJECT
        }.index
        val returnRegister = (instructions[returnIndex] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA
        val returnHook = InlineSmaliCompiler.compile(
            """
            invoke-static/range { v$returnRegister .. v$returnRegister }, $EXTENSION_CLASS->removeLoginHeader(Ljava/lang/Object;)V
            return-object v$returnRegister
            """.trimIndent(),
            "",
            registerCount,
            true,
        )
        method.replaceInstruction(returnIndex, returnHook[0])
        method.addInstructions(returnIndex + 1, returnHook.drop(1))

        method.addInstructions(
            addIndex + 1,
            InlineSmaliCompiler.compile(
                "invoke-static/range { v$listRegister .. v$listRegister }, " +
                    "$EXTENSION_CLASS->appendMorpheSettingsEntry(Ljava/lang/Object;)V",
                "",
                registerCount,
                true,
            ),
        )

        // 5) Comunicazione del nome risolto all'extension, iniettata IN TESTA al metodo: è
        //    l'unico punto in cui un registro basso è certamente libero, perché non c'è nessuna
        //    istruzione prima che possa averci messo qualcosa di vivo. Al punto 4, in mezzo al
        //    metodo, non avremmo potuto: lì tutti i registri bassi possono contenere valori vivi
        //    e servirebbe un'analisi di liveness per sceglierne uno.
        method.addInstructions(
            0,
            InlineSmaliCompiler.compile(
                """
                const-string v0, "$rowClassName"
                invoke-static { v0 }, $RUNTIME_NAMES_CLASS->setSettingsRowClass(Ljava/lang/String;)V
                """.trimIndent(),
                "",
                registerCount,
                true,
            ),
        )
    }
}

/**
 * @return il descrittore della classe costruita, se l'istruzione è un `invoke-direct` su un
 *     `<init>` del package delle righe delle Impostazioni con esattamente quei parametri.
 */
private fun com.android.tools.smali.dexlib2.iface.instruction.Instruction.settingsRowConstructorWithParameters(
    parameters: List<String>,
    externalRowType: String,
    rowTypes: Set<String>,
): String? {
    if (opcode != Opcode.INVOKE_DIRECT) return null
    val reference = (this as? ReferenceInstruction)?.reference as? MethodReference ?: return null
    if (reference.name != "<init>" || reference.definingClass !in rowTypes) return null
    if (parameters == listOf("Ljava/lang/String;") &&
        reference.definingClass != externalRowType) return null
    if (reference.parameterTypes.map { it.toString() } != parameters) return null
    return reference.definingClass
}
