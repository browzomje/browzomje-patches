package app.browzomje.patches.pinterest.video

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags

/** Builds player tracks from a stable leading signature containing the video ID and formats. */
internal object VideoTracksBuilderFingerprint : Fingerprint(
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.parameters.size == 8 &&
            method.parameters[0].type == "Ljava/lang/String;" &&
            method.parameters[1].type == "Ljava/util/Map;"
    },
)

/** Resolves the companion Pin conversion even when R8 moves the Pin model into the root package. */
internal fun videoPinBuilderFingerprint(pinType: String, tracksType: String) = Fingerprint(
    classFingerprint = VideoTracksBuilderFingerprint,
    custom = { method, _ ->
        AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.parameters.size in 2..3 &&
            method.parameters[1].type == "Ljava/lang/Integer;" &&
            method.returnType == tracksType &&
            method.parameters[0].type == pinType
    },
)
