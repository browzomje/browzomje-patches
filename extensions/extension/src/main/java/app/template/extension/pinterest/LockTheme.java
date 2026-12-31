package app.browzomje.extension.pinterest;

import android.content.Context;
import android.content.res.Configuration;

/** Pure-black dark palette and crisp light palette matching Pinterest and Morphe settings. */
final class LockTheme {
    final boolean dark;
    final int background;
    final int surface;
    final int border;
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
        background = dark ? 0xFF000000 : 0xFFFFFFFF;
        surface = dark ? 0xFF101010 : 0xFFF7F7F7;
        border = dark ? 0xFF262626 : 0xFFE2E2E2;
        text = dark ? 0xFFFFFFFF : 0xFF111111;
        secondary = dark ? 0xFFA0A0A0 : 0xFF62625B;
        key = dark ? 0xFF1E1E1E : 0xFFEFEFEA;
        keyPressed = dark ? 0xFF333333 : 0xFFDCDCD6;
        dotEmpty = dark ? 0xFF4A4A4A : 0xFFCDCDC9;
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
