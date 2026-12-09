package app.browzomje.patches.pinterest

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// Le tre risposte di rete che portano pin nel feed — e, come si è scoperto per l'issue #30, anche
// i moduli della schermata di ricerca, che viaggiano sulla stessa ModelListWithBookmark.
//
// Sono data class / contenitori con nomi offuscati che cambiano a OGNI versione. Fino a 14.28 i
// nomi erano elencati a mano; non regge: fra 14.28.0 e 14.32.0 tutti e tre sono cambiati, e due
// dei tre nomi vecchi esistono ancora puntando a classi senza alcun rapporto (R8 ricicla i nomi
// corti che si liberano). Un elenco di nomi non fallisce rumorosamente: rischia di agganciare la
// classe sbagliata.
//
// Si trova quindi prima la CLASSE, tramite una stringa che l'app non può rinominare — il
// `toString()` che il compilatore Kotlin genera con il nome ORIGINALE della data class — e poi il
// costruttore per forma, dentro quella classe. Verificato su 14.23.0, 14.28.0 e 14.32.0:
//
//   Feed                    w12.d  -> t22.f
//   PagedResponse           pr1.k0 -> ls1.h0
//   ModelListWithBookmark   vh2.b  -> qi2.c
//
// Vedi pinterest/PATCHING_MEMORY.md per la misura completa.

/** La classe `Feed`, trovata dal suo `toString()`. */
private object FeedClassFingerprint : Fingerprint(
    strings = listOf(", _items count:"),
)

/** La data class `PagedResponse`, trovata dal suo `toString()`. */
private object PagedResponseClassFingerprint : Fingerprint(
    strings = listOf("PagedResponse(bookmark="),
)

/** La data class `ModelListWithBookmark`, trovata dal suo `toString()`. */
private object ModelListWithBookmarkClassFingerprint : Fingerprint(
    strings = listOf("ModelListWithBookmark(models="),
)

/**
 * Il costruttore a quattro parametri di `Feed`: tre stringhe (url di base, bookmark, …) e la lista
 * degli elementi, in un ordine che non si dà per buono. Esiste anche un costruttore a 3 parametri,
 * ma delega a questo, quindi agganciare quello a 4 li copre entrambi.
 *
 * **Perché l'ordine non si vincola.** Fino a 14.32.0 questo fingerprint elencava i parametri per
 * intero — `(String, String, String, List)` — con la nota "la forma è identica su 14.23, 14.28 e
 * 14.32, quindi qui i parametri si possono vincolare per intero senza rischi". Su 14.34.0 la
 * classe è ancora lì, il `toString()` che la identifica è intatto e il costruttore fa esattamente
 * le stesse cose, ma la firma è diventata `(String, List, String, String)`: la lista si è spostata
 * dal quarto posto al secondo. Il fingerprint ha smesso di trovarlo e l'intera patch `Disable ads`
 * è fallita in fase di build.
 *
 * È la stessa lezione già pagata da `ModelListWithBookmark` due versioni fa, e la nota qui sopra è
 * la prova che "questa volta è stabile" non è un'osservazione che si possa fare: **ogni vincolo in
 * più è una cosa in più che si può rompere**. Si chiede quindi solo ciò che rende il costruttore
 * riconoscibile — quattro parametri, esattamente uno dei quali è la lista degli elementi — e
 * niente sull'ordine, che alla patch non serve: l'iniezione usa solo `this`.
 */
object PinterestAdsFingerprint : Fingerprint(
    classFingerprint = FeedClassFingerprint,
    name = "<init>",
    returnType = "V",
    custom = { method, _ ->
        method.parameters.size == 4 &&
            method.parameters.count { it.toString() == "Ljava/util/List;" } == 1
    },
)

/** `PagedResponse(bookmark, models, url)`. Forma invariata su tutte le versioni viste. */
object PagedResponseConstructorFingerprint : Fingerprint(
    classFingerprint = PagedResponseClassFingerprint,
    name = "<init>",
    returnType = "V",
    parameters = listOf(
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Ljava/util/List;",
    ),
)

/**
 * `ModelListWithBookmark(models, bookmark[, …])`.
 *
 * Qui i parametri **non** si vincolano per intero, ed è una lezione pagata: su 14.32.0 il
 * costruttore ha guadagnato un terzo parametro (`(List, String)` → `(List, String, hj)`). Un
 * fingerprint che ne pretendeva esattamente due sarebbe fallito pur avendo trovato la classe
 * giusta. Si chiede quindi solo ciò che serve a riconoscerlo: il primo parametro è la lista dei
 * modelli, che è anche l'unica cosa che la patch usa davvero.
 */
object ModelListWithBookmarkConstructorFingerprint : Fingerprint(
    classFingerprint = ModelListWithBookmarkClassFingerprint,
    name = "<init>",
    returnType = "V",
    custom = { method, _ ->
        method.parameters.firstOrNull()?.type == "Ljava/util/List;"
    },
)

// Search and restored legacy PinFeed use a separate path from the modern response wrappers.
// Replace a copy before Feed installs its list and rebuilds its ID index (never mutate adapter data).
object LegacyFeedItemsFingerprint : Fingerprint(
    definingClass = "Lcom/pinterest/legacy/feeds/Feed;",
    returnType = "V",
    parameters = listOf("Ljava/util/List;"),
)

// Filter input before queued operations capture lists and indices. These obfuscated
// entry points are verified separately on 14.39.0, 14.43.0 and 14.44.0.
object DynamicGridAppendFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/util/List;", "Z"),
    custom = { method, owner ->
        (owner.type == "Ltu1/g0;" && method.name == "A") ||
            (owner.type == "Lsw1/l0;" && method.name == "z") ||
            (owner.type == "Ldx1/o0;" && method.name == "y") ||
            (owner.type == "Lu12/i0;" && method.name == "w") ||
            (owner.type in setOf("Ltbv;", "Lmqv;") && method.name == "y")
    },
)
object DynamicGridReplaceFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Ljava/util/List;", "Z"),
    custom = { method, owner ->
        (method.name == "j0" && owner.type in setOf("Ltu1/g0;", "Lsw1/l0;")) ||
            (method.name == "g0" && owner.type in setOf("Ldx1/o0;", "Lu12/i0;", "Ltbv;", "Lmqv;"))
    },
)
object DynamicGridInsertFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("I", "Ljava/util/List;"),
    custom = { method, owner ->
        (owner.type == "Ltu1/g0;" && method.name == "Y") ||
            (owner.type == "Lsw1/l0;" && method.name == "X") ||
            (method.name == "U" && owner.type in setOf("Ldx1/o0;", "Lu12/i0;")) ||
            (owner.type in setOf("Ltbv;", "Lmqv;") && method.name == "T")
    },
)

object RawGridAppendFingerprint : Fingerprint(
    name = "b", returnType = "V",
    parameters = listOf("Ljava/util/List;"),
    custom = { _, owner -> owner.type in setOf("Ltu1/p;", "Lsw1/r;", "Ldx1/s;", "Lu12/p;", "Ljjk;", "Ldwk;") },
)

private object RawGridResponseClassFingerprint : Fingerprint(
    name = "toString", returnType = "Ljava/lang/String;",
    strings = listOf("ParsedResponse(responseItems="),
)

// GraphQL ParsedResponse: filter before pagination test and diff callback capture.
object RawGridResponseFingerprint : Fingerprint(
    name = "<init>", returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Ljava/util/List;", "Z"),
    classFingerprint = RawGridResponseClassFingerprint,
)

internal object ThirdPartyAdConfigFingerprint : Fingerprint(
    custom = { method, _ ->
        val refs = method.implementation?.instructions
            ?.mapNotNull { (it as? ReferenceInstruction)?.reference }.orEmpty()
        refs.any { it is FieldReference && it.name == "META_AUDIENCE_NETWORK" && it.type == it.definingClass } &&
            refs.any {
                it is StringReference && it.string == "android_ads_3p_config_consent" ||
                    it is MethodReference && it.name == "getThirdPartyAdConfigForSdksSuspend"
            }
    },
)
