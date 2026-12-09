package app.browzomje.patches.pinterest.board.download_board

import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.addReturnValueTransform
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import com.android.tools.smali.dexlib2.AccessFlags
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val EXTENSION_CLASS = "Lapp/browzomje/extension/pinterest/PinterestUtils;"
private const val PATCH_NAME = "Download board"

/**
 * Aggiunge una voce di download al menu "…" della bacheca, quello in alto a destra che apre il
 * foglio "Opzioni" con "Unisci bacheche" e "Archivia bacheca".
 *
 * Il menu della bacheca è l'unico punto in cui il contesto è certo: se è aperto, siamo dentro
 * una bacheca. Il menu del pin invece dichiara la schermata di provenienza, e aprendo un pin
 * dichiara di solito `RELATED_PINS` anche quando lo si apre da una bacheca.
 *
 * Il menu è immutabile — intestazione, voci e callback vanno tutti al costruttore — quindi se ne
 * intercetta il valore di ritorno e lo si sostituisce con una copia che ha una riga in più e una
 * callback che riconosce quella riga. Vedi `BoardMenuDecorator` lato extension.
 *
 * I pin da scaricare li raccoglie l'hook già esistente sulle risposte del feed (vedi
 * `BoardDownloadHandler`): nessuna patch tocca la rete.
 */
@Suppress("unused")
val downloadBoardPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Adds an option to the board's \"…\" menu to bulk download the images and videos of the loaded pins.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    extendWith("extensions/extension.mpe")

    execute {
        if (packageMetadata.versionName in setOf("14.44.0", "14.45.0", "14.46.0", "14.47.0")) {
            val service = classDefByOrNull { owner -> owner.methods.any { method ->
                method.parameterTypes.map(CharSequence::toString) == List(3) { "Ljava/lang/String;" } &&
                method.annotations.any { annotation -> annotation.elements.any { element ->
                    (element.value as? StringEncodedValue)?.value == "boards/{boardId}/pins/"
                } }
            } }
            checkNotNull(service) { "Missing native board paging service" }
            val fieldsEnum = classDefByOrNull { owner -> AccessFlags.ENUM.isSet(owner.accessFlags) && owner.fields.any { it.name == "BOARD_PIN_FEED" } }
            checkNotNull(fieldsEnum) { "Missing native board field selection" }
            val fieldsFactory = classDefByOrNull { owner -> owner.methods.any {
                it.returnType == "Ljava/lang/String;" && it.parameterTypes.map(CharSequence::toString) == listOf(fieldsEnum.type)
                    && AccessFlags.STATIC.isSet(it.accessFlags)
            } }
            checkNotNull(fieldsFactory) { "Missing native board fields factory" }
            val factory = fieldsFactory.methods.single { it.returnType == "Ljava/lang/String;" &&
                it.parameterTypes.map(CharSequence::toString) == listOf(fieldsEnum.type) && AccessFlags.STATIC.isSet(it.accessFlags) }
            val enabled = mutableClassDefBy("Lapp/browzomje/extension/pinterest/NativeBoardPager;").methods.single { it.name == "enabled" }
            enabled.removeInstructions(0, enabled.implementation!!.instructions.size)
            enabled.addInstructions(0, "const/4 v0, 0x1\nreturn v0")
            val fieldsMethod = mutableClassDefBy("Lapp/browzomje/extension/pinterest/NativeBoardPager;").methods.single { it.name == "nativeFields" }
            fieldsMethod.removeInstructions(0, fieldsMethod.implementation!!.instructions.size)
            fieldsMethod.addInstructions(0, """
                sget-object v0, ${fieldsEnum.type}->BOARD_PIN_FEED:${fieldsEnum.type}
                invoke-static {v0}, ${fieldsFactory.type}->${factory.name}(${fieldsEnum.type})Ljava/lang/String;
                move-result-object v0
                return-object v0
            """.trimIndent())
            val owners = mutableListOf<com.android.tools.smali.dexlib2.iface.ClassDef>()
            classDefForEach { owner -> if (owner.methods.any { it.name == "<init>" && service.type in it.parameterTypes }) owners.add(owner) }
            check(owners.isNotEmpty()) { "Missing board service consumers" }
            owners.forEach { owner ->
                mutableClassDefBy(owner).methods.filter { it.name == "<init>" && service.type in it.parameterTypes }.forEach { ctor ->
                    // The service parameter is already initialized; capture before native register reuse.
                    var register = 1
                    ctor.parameterTypes.forEach { parameter ->
                        if (parameter == service.type) ctor.addInstructions(0,
                            "invoke-static/range {p$register .. p$register}, Lapp/browzomje/extension/pinterest/NativeBoardPager;->capture(Ljava/lang/Object;)V")
                        register += if (parameter == "J" || parameter == "D") 2 else 1
                    }
                }
            }
            PatchLog.info(PATCH_NAME, "native board paging service captured")
        }

        // 1) L'enum delle voci del menu bacheca, riconosciuto dai nomi delle sue costanti:
        //    è il punto fisso da cui si arriva a tutto il resto.
        val optionsEnum = classDefByOrNull { it.isBoardOptionsEnum() }
        checkNotNull(optionsEnum) {
            "Board menu options enum not found (expected constants: Edit, Merge, " +
                "Archive, Unarchive, PreviewBoard). See pinterest/OBFUSCATION_MAP.md."
        }
        PatchLog.info(PATCH_NAME, "board menu options enum: ${optionsEnum.type}")

        // 2) Il builder che quell'enum lo consuma.
        val builderClass = classDefByOrNull { classDef ->
            classDef.methods.any { it.isBoardOptionsMenuBuilder(optionsEnum.type) }
        }
        checkNotNull(builderClass) {
            "Board menu builder not found: no static method " +
                "(List, Function1, …) using ${optionsEnum.type}."
        }

        val method = mutableClassDefBy(builderClass).methods
            .first { it.isBoardOptionsMenuBuilder(optionsEnum.type) }

        if (packageMetadata.versionName in setOf("14.44.0", "14.45.0", "14.46.0", "14.47.0")) {
            fun hasField(owner: com.android.tools.smali.dexlib2.iface.ClassDef, name: String) = owner.fields.any { field ->
                field.annotations.any { annotation -> annotation.elements.any { (it.value as? StringEncodedValue)?.value == name } }
            }
            val boardModel = classDefByOrNull { hasField(it,"pin_count") && hasField(it,"sectionless_pin_count") }
            checkNotNull(boardModel) { "Missing board identity model" }
            val consumers = mutableListOf<com.android.tools.smali.dexlib2.iface.ClassDef>()
            classDefForEach { owner -> if (owner.methods.any { m -> m.implementation?.instructions?.any {
                val ref=(it as? ReferenceInstruction)?.reference as? MethodReference
                ref?.definingClass==builderClass.type && ref.name==method.name
            } == true }) consumers.add(owner) }
            var bound = 0
            consumers.forEach { owner -> mutableClassDefBy(owner).methods.forEach { consumer ->
                val code=consumer.implementation?.instructions?.toList() ?: return@forEach
                val captures=mutableSetOf<Int>()
                code.forEachIndexed { index, instruction ->
                    val ref=(instruction as? ReferenceInstruction)?.reference as? MethodReference
                    if(ref?.definingClass==builderClass.type && ref.name==method.name) {
                        val capture=(index-1 downTo maxOf(0,index-40)).firstOrNull { at ->
                            val candidate=code[at];val target=(candidate as? ReferenceInstruction)?.reference
                            (candidate.opcode==Opcode.IGET_OBJECT && (target as? FieldReference)?.type==boardModel.type) ||
                                (candidate.opcode==Opcode.CHECK_CAST && (target as? TypeReference)?.type==boardModel.type)
                        }
                        if(capture!=null)captures.add(capture)
                    }
                }
                captures.sortedDescending().forEach { at ->
                    val register=(code[at] as OneRegisterInstruction).registerA
                    consumer.addInstructions(at+1,"invoke-static/range {v$register .. v$register}, Lapp/browzomje/extension/pinterest/BoardSelection;->bind(Ljava/lang/Object;)V")
                    bound++
                }
            } }
            check(bound>0) { "Missing menu-bound board identity" }
            PatchLog.info(PATCH_NAME,"menu-bound board identity captured")
        }

        if (packageMetadata.versionName in setOf("14.45.0", "14.46.0", "14.47.0")) {
            val latest = packageMetadata.versionName in setOf("14.46.0", "14.47.0")
            val newest = packageMetadata.versionName == "14.47.0"
            val icon = if (newest) "Ltxm;" else if (latest) "Lilm;" else "Ld52/o0;"
            val row = if (newest) "Lv8v;-><init>(IILmeg0;Ljava/lang/String;Ljava/lang/String;Lvxg;Ljava/lang/Integer;Ljava/lang/String;Lnpj;Ltxm;I)V"
                else if (latest) "Lbuu;-><init>(IILsnf0;Ljava/lang/String;Ljava/lang/String;Lfqg;Ljava/lang/Integer;Ljava/lang/String;Liej;Lilm;I)V"
                else "Lt93/y;-><init>(IILt93/b0;Ljava/lang/String;Ljava/lang/String;Lt93/u;Ljava/lang/Integer;Ljava/lang/String;Ll72/t;Ld52/o0;I)V"
            val enumRegister = if (latest) 4 else 3
            val scratch = if (latest) 7 else 5
            val instructions = method.implementation!!.instructions
            val rowConstructor = instructions.indices.single { index ->
                val instruction = instructions[index]
                val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                instruction.opcode == Opcode.INVOKE_DIRECT_RANGE && ref?.toString() ==
                    row
            }
            val range = instructions[rowConstructor] as RegisterRangeInstruction
            check(range.startRegister == 9 && range.registerCount == 12 && optionsEnum.type == (if (newest) "Ljg5;" else if (latest) "Lve5;" else "Ldy0/a;"))
            // The BoardOption is v3 (14.45) or v4 (14.46); v5/v7 is dead after the title is copied to v10.
            // Clear the constructor's default-icon bit after supplying the native Gestalt icon.
            method.addInstructions(rowConstructor, """
                const-class v$scratch, $icon
                invoke-static {v$enumRegister, v$scratch}, Lapp/browzomje/extension/pinterest/BoardMenuRowFactory;->boardOptionIcon(Ljava/lang/Enum;Ljava/lang/Class;)Ljava/lang/Object;
                move-result-object v19
                check-cast v19, $icon
                move/from16 v$scratch, v20
                and-int/lit16 v$scratch, v$scratch, -0x1001
                move/from16 v20, v$scratch
            """.trimIndent())
            PatchLog.hooked(PATCH_NAME, method, "native board option icons")
        }

        val exits = method.addReturnValueTransform(
            "$EXTENSION_CLASS->decorateBoardOptionsMenu(Ljava/lang/Object;)Ljava/lang/Object;",
        )
        PatchLog.hooked(PATCH_NAME, method, "board menu option, $exits exits")
    }
}
