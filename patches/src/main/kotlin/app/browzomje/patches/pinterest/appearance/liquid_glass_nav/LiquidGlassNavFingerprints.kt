package app.browzomje.patches.pinterest.appearance.liquid_glass_nav

import app.morphe.patcher.Fingerprint

/** The authenticated main activity: same stable class and method the other hooks use. */
internal object LiquidGlassMainCreateFingerprint : Fingerprint(
    definingClass = "Lcom/pinterest/activityLibrary/activity/task/activity/MainActivity;",
    name = "onCreate", returnType = "V", parameters = listOf("Landroid/os/Bundle;"),
)
