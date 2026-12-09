package app.browzomje.patches.pinterest

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.InlineSmaliCompiler
import app.browzomje.patches.shared.Constants.COMPATIBILITY_PINTEREST
import app.browzomje.patches.shared.PatchLog
import app.browzomje.patches.shared.addInstructionsBeforeEveryReturn
import app.browzomje.patches.shared.returnFalseWhen
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "Lapp/browzomje/extension/pinterest/PinterestUtils;"
private const val PATCH_NAME = "Disable ads"

@Suppress("unused")
val pinterestAdsPatch = bytecodePatch(
    name = PATCH_NAME,
    description = "Removes sponsored pins from the home, search, related and board feeds. Also carries the \"Hide product pins\" and \"Hide board modules in search\" filters, the default-on \"Hide sponsored search terms\" filter, and the opt-in \"Hide video pins\" filter and the default-on \"Hide AI-labeled Pins\" filter, all switchable from the Morphe settings screen.",
    default = true
) {
    compatibleWith(COMPATIBILITY_PINTEREST)
    extendWith("extensions/extension.mpe")

    execute {
        if (packageMetadata.versionName in setOf("14.43.0", "14.44.0", "14.45.0", "14.46.0", "14.47.0")) {
            // Resolve the vendor check from the SDK configuration path. Other enums also
            // define META_AUDIENCE_NETWORK, so the field name alone is insufficient.
            val references = ThirdPartyAdConfigFingerprint.originalMethod.implementation!!.instructions
                .mapNotNull { (it as? ReferenceInstruction)?.reference }
            val vendor = references.filterIsInstance<FieldReference>()
                .first { it.name == "META_AUDIENCE_NETWORK" }.type
            val consent = references.filterIsInstance<MethodReference>()
                .filter { it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(vendor) }
                .distinct()
                .single()
            val method = mutableClassDefBy(consent.definingClass).methods.single { candidate ->
                candidate.name == consent.name && candidate.returnType == consent.returnType &&
                    candidate.parameterTypes.map(CharSequence::toString) == listOf(vendor)
            }
            check(method.returnFalseWhen(
                "invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->denyMetaAdsConsent(Ljava/lang/Object;)Z",
            )) { "Meta ads consent check has no free local register" }
            PatchLog.hooked(PATCH_NAME, method, "gate Meta Audience Network consent")
        }
        if (packageMetadata.versionName in setOf("14.39.0", "14.43.0", "14.44.0", "14.45.0", "14.46.0", "14.47.0")) for ((fingerprint, parameter) in listOf(
            RawGridResponseFingerprint to "p2",
            RawGridAppendFingerprint to "p1",
            DynamicGridAppendFingerprint to "p1",
            DynamicGridReplaceFingerprint to "p1",
            DynamicGridInsertFingerprint to "p2",
        )) {
            val target = fingerprint.method
            check(target.implementation!!.registerCount <= 256)
            target.addInstructions(0, """
                invoke-static/range {$parameter .. $parameter}, Lapp/browzomje/extension/pinterest/VideoFeedFilter;->filter(Ljava/util/List;)Ljava/util/List;
                move-result-object $parameter
            """.trimIndent())
            PatchLog.hooked(PATCH_NAME, target, "filter video list before dynamic grid operation captures indices")
        }
        val legacySetter = LegacyFeedItemsFingerprint.methodOrNull
        if (legacySetter != null) {
            check(legacySetter.implementation!!.registerCount <= 256) { "Legacy Feed setter frame too wide" }
            legacySetter.addInstructions(0, """
                invoke-static/range {p1 .. p1}, Lapp/browzomje/extension/pinterest/VideoFeedFilter;->filter(Ljava/util/List;)Ljava/util/List;
                move-result-object p1
            """.trimIndent())
            PatchLog.hooked(PATCH_NAME, legacySetter, "copy video-filtered legacy/search list before ID index rebuild")
        } else {
            PatchLog.warn(PATCH_NAME, "Legacy Feed list setter not found: cached search video filtering unavailable")
        }
        // 1) Costruttori delle risposte di rete: filtrano la prima pagina appena arriva.
        for (fingerprint in listOf(
            PinterestAdsFingerprint,
            PagedResponseConstructorFingerprint,
            ModelListWithBookmarkConstructorFingerprint,
        )) {
            val method = fingerprint.methodOrNull
            if (method == null) {
                PatchLog.warn(
                    PATCH_NAME,
                    "${fingerprint.javaClass.simpleName} not found: that feed path " +
                        "will not be filtered. See pinterest/OBFUSCATION_MAP.md to re-pin it.",
                )
                continue
            }

            val registerCount = method.implementation!!.registerCount
            val p0RegisterIndex = registerCount - (method.parameters.size + 1)

            val exits = method.addInstructionsBeforeEveryReturn(
                "invoke-static/range { v$p0RegisterIndex .. v$p0RegisterIndex }, " +
                    "$EXTENSION_CLASS->filterSponsoredPinsFromFeed(Ljava/lang/Object;)V",
            )
            PatchLog.hooked(PATCH_NAME, method, "feed response constructor, $exits exits")
        }

        // 2) Accessor della lista del feed: rifiltra a ogni lettura.
        //
        //    Senza questo, le pagine caricate scorrendo vengono accodate alla lista già
        //    costruita e non ripassano mai dal filtro: è il motivo per cui, nell'issue #15,
        //    gli annunci "aumentavano man mano che si scorre".
        //
        //    L'accessor si cerca DENTRO la classe Feed appena agganciata, non con un
        //    fingerprint a sé: cercandolo globalmente si finiva su una classe omonima di un
        //    altro package (su 14.28.0 esiste sia w12.d sia un o12.e non correlato).
        val accessor = PinterestAdsFingerprint.classDefOrNull?.methods?.firstOrNull { candidate ->
            candidate.returnType == "Ljava/util/List;" &&
                candidate.parameters.isEmpty() &&
                candidate.implementation != null
        }
        if (accessor == null) {
            PatchLog.warn(
                PATCH_NAME,
                "feed list accessor not found: ads will only be filtered " +
                    "on the first page and may reappear when scrolling (issue #15).",
            )
        } else {
            val accessorRegisterCount = accessor.implementation!!.registerCount
            val accessorInstructions = accessor.implementation!!.instructions.toList()

            // Si inserisce prima di OGNI return-object, partendo dall'ultimo: inserire sposta
            // gli indici successivi, quindi si procede a ritroso per non invalidarli.
            val returnIndices = accessorInstructions
                .mapIndexedNotNull { index, instruction ->
                    if (instruction.opcode == Opcode.RETURN_OBJECT) index else null
                }
                .reversed()

            check(returnIndices.isNotEmpty()) {
                "Feed list accessor has no return-object"
            }

            for (index in returnIndices) {
                val listRegister = (accessorInstructions[index] as OneRegisterInstruction).registerA
                accessor.addInstructions(
                    index,
                    InlineSmaliCompiler.compile(
                        "invoke-static/range { v$listRegister .. v$listRegister }, " +
                            "$EXTENSION_CLASS->filterSponsoredPinsFromList(Ljava/lang/Object;)V",
                        "",
                        accessorRegisterCount,
                        true,
                    ),
                )
            }
            PatchLog.hooked(
                PATCH_NAME,
                accessor,
                "feed list accessor, ${returnIndices.size} exit points",
            )
        }
    }
}
