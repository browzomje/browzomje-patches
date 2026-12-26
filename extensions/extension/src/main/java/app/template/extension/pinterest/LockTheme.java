package app.browzomje.extension.pinterest;

import android.content.Context;
import android.content.res.Configuration;

/** Pinterest's light and dark palettes for the lock screen: warm neutrals and Pinterest red. */
final class LockTheme {
    final boolean dark;
    final int background;
    final int text;
    final int secondary;
    final int key;
    final int keyPressed;
    final int dotEmpty;
    final int accent;
    final int onAccent;
    final int error;

    private LockTheme(boolean dark) {
        this.dark = dark;
        background = dark ? 0xFF111111 : 0xFFFFFFFF;
        text = dark ? 0xFFFFFFFF : 0xFF111111;
        secondary = dark ? 0xFFB9B9B1 : 0xFF62625B;
        key = dark ? 0xFF2A2A27 : 0xFFEFEFEA;
        keyPressed = dark ? 0xFF3D3D39 : 0xFFE1E1DB;
        dotEmpty = dark ? 0xFF5A5A55 : 0xFFCDCDC9;
        accent = 0xFFE60023;
        onAccent = 0xFFFFFFFF;
        error = dark ? 0xFFFF6B7A : 0xFFE60023;
    }

    /** Follows the app's current day/night setting, which includes Pinterest's own theme override. */
    static LockTheme of(Context context) {
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return new LockTheme(night == Configuration.UI_MODE_NIGHT_YES);
    }

    static LockTheme dark() { return new LockTheme(true); }
}
