package app.browzomje.patches.pinterest.morphe_settings

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** Legacy package used only by the 14.44 account-switch fallback. R8 flattens it on 14.46. */
internal const val SETTINGS_ROW_PACKAGE = "Lcom/pinterest/feature/settings/menu/model/"

/** The native external-link row is identified by its stable resource field. */
internal object SettingsExternalLinkRow : Fingerprint(
    name = "<init>",
    parameters = listOf("Ljava/lang/String;"),
    custom = { method, _ -> method.implementation?.instructions?.any {
        ((it as? ReferenceInstruction)?.reference as? com.android.tools.smali.dexlib2.iface.reference.FieldReference)
            ?.name == "settings_menu_teen_safety_resources"
    } == true },
)

/**
 * Il metodo che costruisce l'ArrayList delle voci della schermata "Impostazioni account".
 *
 * È una classe sintetica generata da Kotlin che accorpa decine di lambda in un solo `Function1`:
 * su 14.23/14.24 era `…settings.claimredesign.e1`, su 14.28 è
 * `…settings.linkedcreatoraccountstatus.g`. Cambia sia il nome sia il **package**, quindi
 * ancorarsi al nome è inutile.
 *
 * Ci si ancora invece alla forma: `Object invoke(Object)` che costruisce molte righe del
 * menu, including repeated section headers and the exact external-link row resolved from
 * its resource field. The latter remains stable when R8 removes the original package.
 */
internal fun settingsMenuListBuilder(externalRow: String, rowTypes: Set<String>) = Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    custom = { method, _ -> method.buildsSettingsMenu(externalRow, rowTypes) }
)

/** Numero minimo di righe delle Impostazioni costruite perché il metodo sia "quello giusto". */
private const val MIN_SETTINGS_ROWS = 5

private fun Method.buildsSettingsMenu(externalRow: String, rowTypes: Set<String>): Boolean {
    val instructions = implementation?.instructions ?: return false

    var rowConstructions = 0
    var hasSectionHeader = false
    var hasExternalLink = false

    for (instruction in instructions) {
        if (instruction.opcode != Opcode.INVOKE_DIRECT) continue
        val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference ?: continue
        if (reference.name != "<init>" || reference.definingClass !in rowTypes) continue

        rowConstructions++
        when (reference.parameterTypes.map { it.toString() }) {
            listOf("I") -> hasSectionHeader = true
            listOf("Ljava/lang/String;") -> if (reference.definingClass == externalRow) hasExternalLink = true
        }
    }

    return rowConstructions >= MIN_SETTINGS_ROWS && hasSectionHeader && hasExternalLink
}

/**
 * Il metodo di binding di una riga della schermata "Impostazioni account" (`tr1.p.v1(m1)` su
 * 14.45.0, `yn1.o.…(n1)` su 14.44.0). Estende `ConstraintLayout`, ha un solo parametro dal
 * common interface of the external-link row, plus GestaltListAction and GestaltIcon fields.
 */
internal fun settingsMenuRowBinder(rowInterface: String) = Fingerprint(
    returnType = "V",
    custom = { method, classDef ->
        classDef.superclass == "Landroidx/constraintlayout/widget/ConstraintLayout;" &&
            classDef.type != "Lcom/pinterest/feature/settings/shared/view/SettingsListActionItemView;" &&
            method.parameterTypes.size == 1 &&
            method.parameterTypes[0].toString() == rowInterface &&
            classDef.fields.any { it.type == "Lcom/pinterest/gestalt/listAction/GestaltListAction;" } &&
            classDef.fields.any { it.type == "Lcom/pinterest/gestalt/iconcomponent/GestaltIcon;" }
    },
)
