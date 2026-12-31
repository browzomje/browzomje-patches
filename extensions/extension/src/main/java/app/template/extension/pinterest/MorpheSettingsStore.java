package app.browzomje.extension.pinterest;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

/** Preferenze runtime di Morphe, lette/scritte dalla schermata impostazioni e da tutte le patch. */
public final class MorpheSettingsStore {

    private static final String TAG = "MorpheSettings";
    static final String PREFS_NAME = "morphe_settings";

    public static final String KEY_ADS_MASTER = "ads_master";
    public static final String KEY_CONTENT_MASTER = "content_master";
    public static final String KEY_BUTTONS_MASTER = "buttons_master";
    public static final String KEY_DOWNLOAD_MASTER = "download_master";
    public static final String KEY_SHARING_MASTER = "sharing_master";
    public static final String KEY_PIN_MASTER = "pin_master";
    public static final String KEY_VIDEO_DOWNLOAD = "video_download";
    public static final String KEY_COPY_LINK = "copy_direct_link";
    public static final String KEY_WALLPAPER = "set_wallpaper";
    public static final String KEY_DISABLE_ADS = "disable_ads";
    public static final String KEY_HIDE_SHOPPING_PINS = "hide_shopping_pins";
    public static final String KEY_HIDE_SEARCH_HISTORY = "hide_search_history";
    public static final String KEY_HIDE_SEARCH_BUTTON = "hide_search_button";
    public static final String KEY_HIDE_CREATE_BUTTON = "hide_create_button";
    public static final String KEY_HIDE_NOTIFICATIONS_BUTTON = "hide_notifications_button";
    public static final String KEY_HIDE_PROFILE_BUTTON = "hide_profile_button";
    public static final String KEY_DISABLE_EMAIL_CONFIRM_DIALOG = "disable_email_confirm_dialog";
    public static final String KEY_VERBOSE_LOGGING = "verbose_logging";
    public static final String KEY_BOARD_DOWNLOAD = "board_download";
    public static final String KEY_HIDE_SEARCH_TERMS = "hide_search_terms";
    public static final String KEY_HIDE_SEARCH_BOARD_MODULES = "hide_search_board_modules";
    public static final String KEY_DISABLE_SCREENSHOT_SHARE = "disable_screenshot_share";
    public static final String KEY_SANITIZE_LINKS = "sanitize_links";
    public static final String KEY_LONG_PRESS_DOWNLOAD = "long_press_download";
    public static final String KEY_SHARE_LINK_ONLY = "share_link_only";
    public static final String KEY_EXTERNAL_BROWSER = "external_browser";
    public static final String KEY_SYSTEM_SHARE_SHEET = "system_share_sheet";
    public static final String KEY_HIDE_LIKE = "hide_like_button";
    public static final String KEY_HIDE_COMMENT_BUTTON = "hide_comment_button";
    public static final String KEY_INFO_REPLACE = "image_info_replace_actions";
    public static final String KEY_IMAGE_INFO = "image_info";
    public static final String KEY_IMAGE_DOWNLOAD_BUTTON = "image_download_button";
    public static final String KEY_HIGH_QUALITY_IMAGES = "high_quality_images";
    public static final String KEY_HIDE_AI_PINS = "hide_ai_pins";
    public static final String KEY_HIDE_VIDEO_PINS = "hide_video_pins";
    public static final String KEY_LIQUID_GLASS = "liquid_glass";
    public static final String KEY_KEEP_HOME_FEED = "keep_home_feed";
    public static final String KEY_HIDE_COMMENTS = "hide_comments";

    /** Individual choices remain stored while the master switch temporarily suspends them. */
    static final String[] AD_FILTER_KEYS = {
        KEY_DISABLE_ADS, KEY_HIDE_SHOPPING_PINS, KEY_HIDE_SEARCH_BOARD_MODULES, KEY_HIDE_SEARCH_TERMS
    };

    static final String[] CONTENT_FILTER_KEYS = {
        KEY_HIDE_VIDEO_PINS, KEY_HIDE_AI_PINS, KEY_HIDE_SEARCH_HISTORY, KEY_HIDE_COMMENTS
    };
    static final String[] BUTTON_KEYS = {
        KEY_HIDE_LIKE, KEY_HIDE_COMMENT_BUTTON, KEY_HIDE_SEARCH_BUTTON, KEY_HIDE_CREATE_BUTTON,
        KEY_HIDE_NOTIFICATIONS_BUTTON, KEY_DISABLE_EMAIL_CONFIRM_DIALOG, KEY_INFO_REPLACE
    };
    static final String[] DOWNLOAD_KEYS = {
        KEY_LONG_PRESS_DOWNLOAD, KEY_BOARD_DOWNLOAD, KEY_HIGH_QUALITY_IMAGES,
        KEY_IMAGE_DOWNLOAD_BUTTON, KEY_VIDEO_DOWNLOAD
    };
    static final String[] SHARING_KEYS = {
        KEY_DISABLE_SCREENSHOT_SHARE, KEY_SANITIZE_LINKS, KEY_SHARE_LINK_ONLY,
        KEY_SYSTEM_SHARE_SHEET, KEY_EXTERNAL_BROWSER
    };
    static final String[] PIN_MENU_KEYS = {KEY_IMAGE_INFO, KEY_COPY_LINK, KEY_WALLPAPER};
    static final String[] GROUP_MASTER_KEYS = {
        KEY_ADS_MASTER, KEY_CONTENT_MASTER, KEY_BUTTONS_MASTER,
        KEY_DOWNLOAD_MASTER, KEY_SHARING_MASTER, KEY_PIN_MASTER
    };
    static final String[][] GROUP_MEMBER_KEYS = {
        AD_FILTER_KEYS, CONTENT_FILTER_KEYS, BUTTON_KEYS, DOWNLOAD_KEYS, SHARING_KEYS, PIN_MENU_KEYS
    };

    static String masterOf(String key) {
        for (int i = 0; i < GROUP_MEMBER_KEYS.length; i++)
            for (String child : GROUP_MEMBER_KEYS[i]) if (child.equals(key)) return GROUP_MASTER_KEYS[i];
        return null;
    }

    static boolean selected(String key) {
        return get(key, defaultOf(key));
    }

    static boolean backupValue(String key) {
        return masterOf(key) != null ? selected(key) : effective(key);
    }

    static int activeAdFilters() {
        int active = 0;
        for (String key : AD_FILTER_KEYS) if (effective(key)) active++;
        return active;
    }

    /**
     * Le impostazioni che si esportano e si importano, nell'ordine in cui compaiono a schermo.
     *
     * <p>{@link #KEY_HIDE_PROFILE_BUTTON} non c'è: non è più onorata (vedi
     * {@link #isProfileButtonHidden()}), quindi salvarla in un backup vorrebbe dire promettere
     * qualcosa che al ripristino non succede.
     */
    public static final String[] KEYS = {
        KEY_ADS_MASTER,
        KEY_CONTENT_MASTER,
        KEY_BUTTONS_MASTER,
        KEY_DOWNLOAD_MASTER,
        KEY_SHARING_MASTER,
        KEY_PIN_MASTER,
        KEY_VIDEO_DOWNLOAD,
        KEY_COPY_LINK,
        KEY_WALLPAPER,
        KEY_DISABLE_ADS,
        KEY_KEEP_HOME_FEED,
        KEY_LIQUID_GLASS,
        KEY_HIDE_SHOPPING_PINS,
        KEY_HIDE_VIDEO_PINS,
        KEY_HIDE_AI_PINS,
        KEY_HIDE_SEARCH_BOARD_MODULES,
        KEY_HIDE_SEARCH_TERMS,
        KEY_HIDE_SEARCH_HISTORY,
        KEY_DISABLE_SCREENSHOT_SHARE,
        KEY_SANITIZE_LINKS,
        KEY_SHARE_LINK_ONLY,
        KEY_SYSTEM_SHARE_SHEET,
        KEY_EXTERNAL_BROWSER,
        KEY_DISABLE_EMAIL_CONFIRM_DIALOG,
        KEY_BOARD_DOWNLOAD,
        KEY_LONG_PRESS_DOWNLOAD,
        KEY_IMAGE_INFO,
        KEY_HIDE_LIKE,
        KEY_HIDE_COMMENTS,
        KEY_HIDE_COMMENT_BUTTON,
        KEY_INFO_REPLACE,
        KEY_HIGH_QUALITY_IMAGES,
        KEY_IMAGE_DOWNLOAD_BUTTON,
        KEY_HIDE_SEARCH_BUTTON,
        KEY_HIDE_CREATE_BUTTON,
        KEY_HIDE_NOTIFICATIONS_BUTTON,
        KEY_VERBOSE_LOGGING,
    };

    static final String KEY_STARTUP_TAB = "startup_tab";

    static boolean validStartupTab(String tab) {
        return "HOME".equals(tab) || "PROFILE".equals(tab) || "SEARCH".equals(tab);
    }

    static String startupTab() {
        SharedPreferences sp = prefs();
        String tab = sp == null ? "HOME" : sp.getString(KEY_STARTUP_TAB, "HOME");
        return validStartupTab(tab) ? tab : "HOME";
    }

    static void setStartupTab(String tab) {
        if (!validStartupTab(tab)) throw new IllegalArgumentException("Invalid startup tab");
        SharedPreferences sp = prefs();
        if (sp != null) sp.edit().putString(KEY_STARTUP_TAB, tab).apply();
    }

    static final String KEY_MENU_FILTER = "hidden_pin_menu_actions";

    static String menuFilter() {
        SharedPreferences sp = prefs();
        return sp == null ? "" : sp.getString(KEY_MENU_FILTER, PinMenuFilter.encode(PinMenuFilter.recommended()));
    }

    static void setMenuFilter(String value) {
        SharedPreferences sp = prefs();
        if (sp != null) sp.edit().putString(KEY_MENU_FILTER, value).apply();
    }

    // Keep the user-entered text local, outside the settings backup.
    static final String KEY_DOWNLOAD_FOLDER = "download_folder";

    /** Empty preserves the established destination for each download type. */
    static String downloadFolder() {
        SharedPreferences sp = prefs();
        try {
            return normalizeDownloadFolder(sp == null ? "" : sp.getString(KEY_DOWNLOAD_FOLDER, ""));
        } catch (IllegalArgumentException | ClassCastException error) {
            return "";
        }
    }

    static String normalizeDownloadFolder(String value) {
        if (value == null) throw new IllegalArgumentException("Missing download folder");
        String path = value.trim();
        if (path.isEmpty()) return "";
        if (path.startsWith("/") || path.endsWith("/") || path.contains("\\")
                || path.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 200)
            throw new IllegalArgumentException("Invalid download folder");
        String checked = path;
        if (path.startsWith("primary:")) {
            int slash = path.indexOf('/');
            String root = slash < 0 ? path.substring(8) : path.substring(8, slash);
            if (!root.equals("Download") && !root.equals("Pictures") && !root.equals("DCIM"))
                throw new IllegalArgumentException("Unsupported public directory");
            checked = slash < 0 ? "" : path.substring(slash + 1);
            if (checked.isEmpty()) return path;
        }
        for (String segment : checked.split("/", -1)) {
            if (segment.isEmpty() || segment.startsWith(".")
                    || !segment.equals(segment.trim()) || segment.matches("(?s).*[:*?\"<>|\\p{Cntrl}].*"))
                throw new IllegalArgumentException("Invalid download folder");
        }
        return path;
    }

    static void setDownloadFolder(String value) throws java.io.IOException {
        String path = normalizeDownloadFolder(value);
        SharedPreferences sp = prefs();
        if (sp == null || !sp.edit().putString(KEY_DOWNLOAD_FOLDER, path).commit())
            throw new java.io.IOException("Could not persist download folder");
    }

    private static final String KEY_MUTED_PIN_WORDS = "muted_pin_words";

    static String mutedPinWords() {
        return effective(KEY_CONTENT_MASTER) ? selectedMutedPinWords() : "";
    }

    static String selectedMutedPinWords() {
        SharedPreferences sp = prefs();
        return sp == null ? "" : sp.getString(KEY_MUTED_PIN_WORDS, "");
    }

    static void setMutedPinWords(String value) {
        SharedPreferences sp = prefs();
        if (sp != null) sp.edit().putString(KEY_MUTED_PIN_WORDS, value).apply();
    }

    private MorpheSettingsStore() {}

    /**
     * Cache delle SharedPreferences. Il filtro pubblicità gira su ogni pagina del feed:
     * ricavare l'Application via reflection a ogni pin costerebbe troppo.
     */
    private static volatile SharedPreferences cachedPrefs;

    // Application corrente senza doverla passare esplicitamente dal bytecode:
    // ActivityThread.currentApplication() è API interna stabile, usata comunemente da
    // strumenti di instrumentation per questo stesso scopo.
    static Application appContext() {
        try {
            Class<?> activityThreadClass = Class.forName("android.app.ActivityThread");
            Object app = activityThreadClass.getMethod("currentApplication").invoke(null);
            return (Application) app;
        } catch (Throwable t) {
            Log.e(TAG, "could not get the current Application", t);
            return null;
        }
    }

    private static SharedPreferences prefs() {
        SharedPreferences cached = cachedPrefs;
        if (cached != null) {
            return cached;
        }
        Application app = appContext();
        if (app == null) {
            return null;
        }
        cached = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        cachedPrefs = cached;
        return cached;
    }

    public static boolean get(String key, boolean defaultValue) {
        SharedPreferences sp = prefs();
        return sp != null ? sp.getBoolean(key, defaultValue) : defaultValue;
    }

    public static void set(String key, boolean value) {
        SharedPreferences sp = prefs();
        if (sp != null) {
            SharedPreferences.Editor edit = sp.edit().putBoolean(key, value);
            if (KEY_IMAGE_INFO.equals(key) && !value) edit.putBoolean(KEY_INFO_REPLACE, false);
            if (KEY_INFO_REPLACE.equals(key) && value && !selected(KEY_IMAGE_INFO))
                edit.putBoolean(KEY_INFO_REPLACE, false);
            edit.apply();
            Log.i(MorpheLog.TAG, "[settings] " + key + " = " + value);
        } else {
            Log.e(MorpheLog.TAG, "[settings] could not save " + key
                    + ": SharedPreferences not available");
        }
    }

    /** Persist a validated backup in one transaction before reporting success. */
    static void restore(java.util.Map<String, Boolean> values, String filter, String startup, String folder)
            throws java.io.IOException {
        SharedPreferences sp = prefs();
        if (sp == null) throw new java.io.IOException("SharedPreferences not available");
        SharedPreferences.Editor edit = sp.edit();
        for (java.util.Map.Entry<String, Boolean> value : values.entrySet())
            edit.putBoolean(value.getKey(), value.getValue());
        boolean info = values.containsKey(KEY_IMAGE_INFO)
                ? values.get(KEY_IMAGE_INFO) : selected(KEY_IMAGE_INFO);
        if (!info) edit.putBoolean(KEY_INFO_REPLACE, false);
        if (filter != null) edit.putString(KEY_MENU_FILTER, filter);
        if (startup != null) edit.putString(KEY_STARTUP_TAB, startup);
        if (folder != null) edit.putString(KEY_DOWNLOAD_FOLDER, normalizeDownloadFolder(folder));
        if (!edit.commit()) throw new java.io.IOException("could not persist imported settings");
    }

    /**
     * Valore predefinito di una chiave, cioè quello che vale finché l'utente non tocca il
     * relativo interruttore.
     *
     * <p>Sta tutto qui, in un punto solo, perché lo stesso default serve sia ai metodi
     * {@code is…()} sia all'esportazione, che deve scrivere nel file il valore effettivo anche
     * delle opzioni mai toccate.
     */
    static boolean defaultOf(String key) {
        return !KEY_LIQUID_GLASS.equals(key) && !KEY_KEEP_HOME_FEED.equals(key) && !KEY_HIDE_VIDEO_PINS.equals(key)
                && !KEY_HIDE_SEARCH_BUTTON.equals(key) && !KEY_HIDE_SEARCH_HISTORY.equals(key)
                && java.util.Arrays.asList(KEYS).contains(key);
    }

    /** Apply the creator's complete preset atomically; preserve unrelated app preferences. */
    static void applyRecommended() {
        SharedPreferences sp = prefs();
        if (sp == null) return;
        SharedPreferences.Editor edit = sp.edit();
        for (String key : KEYS) edit.putBoolean(key, defaultOf(key));
        edit.putString(KEY_MENU_FILTER, PinMenuFilter.encode(PinMenuFilter.recommended()));
        edit.putString(KEY_STARTUP_TAB, "HOME");
        edit.commit();
    }

    /** @return il valore in vigore per questa chiave, salvato o predefinito che sia. */
    public static boolean effective(String key) {
        boolean value = selected(key);
        String master = masterOf(key);
        if (master != null && !selected(master)) return false;
        // Also guard legacy/imported preferences that bypass individual toggle writes.
        return value && (!KEY_INFO_REPLACE.equals(key) || effective(KEY_IMAGE_INFO));
    }

    static boolean isToggleEnabled(String key) {
        if (KEY_INFO_REPLACE.equals(key)) return selected(KEY_IMAGE_INFO);
        if (KEY_HIDE_COMMENT_BUTTON.equals(key) && isCommentsHidden()) return false;
        if (KEY_HIDE_LIKE.equals(key) || KEY_HIDE_COMMENT_BUTTON.equals(key))
            return !effective(KEY_INFO_REPLACE);
        return true;
    }

    public static boolean isAdsDisabled() {
        return effective(KEY_DISABLE_ADS);
    }

    /**
     * Pin di catalogo dei negozi (nome del commerciante + titolo del prodotto).
     *
     * <p>Resta un interruttore a sé rispetto a {@link #isAdsDisabled()} anche se entrambi sono
     * accesi per default: quei pin non sono annunci — Pinterest non li marca come promossi e non
     * ci mette l'etichetta "Promoted" — quindi chi usa Pinterest per comprare deve poterli
     * riavere senza rinunciare al blocco della pubblicità vera.
     */
    public static boolean isShoppingPinsHidden() {
        return effective(KEY_HIDE_SHOPPING_PINS);
    }

    public static boolean isSearchHistoryHidden() {
        return effective(KEY_HIDE_SEARCH_HISTORY);
    }

    /**
     * Carosello sponsorizzato e bacheche in evidenza nella schermata di ricerca (issue #30).
     *
     * <p>Interruttore separato da {@link #isAdsDisabled()} perché tocca solo la ricerca e perché
     * la regola sulle bacheche in evidenza è euristica: chi la trovasse troppo aggressiva deve
     * poterla spegnere senza rinunciare al blocco della pubblicità.
     */
    public static boolean isSearchBoardModulesHidden() {
        return effective(KEY_HIDE_SEARCH_BOARD_MODULES);
    }

    /**
     * Pannello "Share screenshot" che Pinterest apre dopo uno screenshot, e la rilevazione che lo
     * precede (issue #32).
     */
    public static boolean isScreenshotShareDisabled() {
        return effective(KEY_DISABLE_SCREENSHOT_SHARE);
    }

    /**
     * Ripulitura dei link che escono dall'app: parametri di tracciamento tolti dalla query e short
     * link {@code pin.it} risolti nel link canonico del pin.
     *
     * <p>È un interruttore e non una scelta fatta una volta per tutte in fase di patch perché
     * risolvere uno short link costa una richiesta di rete mentre l'utente aspetta: chi ha una
     * connessione lenta e preferisce la condivisione istantanea deve poterlo spegnere. Vedi
     * {@link UrlSanitizer}.
     */
    public static boolean isLinkSanitizerEnabled() {
        return effective(KEY_SANITIZE_LINKS);
    }

    /**
     * Condivide il solo link, senza la frase promozionale che Pinterest ci antepone ("Take a
     * look at this Pin! ➡️").
     *
     * <p>Interruttore separato da {@link #isLinkSanitizerEnabled()} perché è una decisione diversa:
     * quello toglie il tracciamento, questo toglie del testo che qualcuno potrebbe volere. Vedi
     * {@link UrlSanitizer#stripToUrls(String)}.
     */
    public static boolean isShareLinkOnlyEnabled() {
        return effective(KEY_SHARE_LINK_ONLY);
    }

    /**
     * Apre i link del tasto "Visita il sito" nel browser predefinito del telefono invece che nel
     * browser interno di Pinterest (issue #35).
     *
     * <p>Acceso per default: un browser esterno vede solo il sito, mentre quello interno gira
     * dentro Pinterest, che può osservare la navigazione — è la stessa ragione per cui è acceso
     * {@link #isLinkSanitizerEnabled()}. Resta un interruttore perché il browser interno ha una
     * cosa che quello esterno non ha, il tasto "Salva" del pin, e chi lo usa deve poterlo
     * riavere. Vedi {@link ExternalBrowser}.
     */
    public static boolean isExternalBrowserEnabled() {
        return effective(KEY_EXTERNAL_BROWSER);
    }

    /**
     * Sostituisce il foglio di condivisione interno di Pinterest con quello di sistema
     * (issue #38).
     *
     * <p>Acceso per default: il foglio di sistema arriva a tutte le app installate, mentre quello
     * interno mostra una manciata di app scelte da Pinterest e mette in cima i contatti, cioè
     * invita a condividere <em>dentro</em> Pinterest. È un interruttore perché chi usa i messaggi
     * diretti dell'app perderebbe la strada più breve per mandare un pin a un contatto. Vedi
     * {@link SystemShareSheet}.
     */
    public static boolean isSystemShareSheetEnabled() {
        return effective(KEY_SYSTEM_SHARE_SHEET);
    }

    /**
     * Nasconde la sezione commenti del pin e la sua anteprima, "Visualizza tutti" compreso
     * (issue #36).
     *
     * <p>Attiva nel preset del creatore; le preferenze esplicite già salvate prevalgono sul default.
     */
    public static boolean isCommentsHidden() {
        return effective(KEY_HIDE_COMMENTS);
    }

    public static boolean isSearchButtonHidden() {
        return effective(KEY_HIDE_SEARCH_BUTTON);
    }

    public static boolean isCreateButtonHidden() {
        return effective(KEY_HIDE_CREATE_BUTTON);
    }

    public static boolean isNotificationsButtonHidden() {
        return effective(KEY_HIDE_NOTIFICATIONS_BUTTON);
    }

    /**
     * Sempre false: il tasto Profilo non è nascondibile, vedi {@link #isNavTabHidden(int)}.
     * Ignora anche una preferenza a true salvata da una versione precedente della patch.
     */
    public static boolean isProfileButtonHidden() {
        return false;
    }

    public static boolean isEmailConfirmDialogDisabled() {
        return effective(KEY_DISABLE_EMAIL_CONFIRM_DIALOG);
    }

    /**
     * Voce di download nel menu "…" della bacheca. Quando è attiva, i pin delle bacheche
     * visitate vengono tenuti in memoria per poterli scaricare in blocco.
     */
    /** Tasto "scarica" nel menu circolare che compare tenendo premuto un pin. */
    public static boolean isLongPressDownloadEnabled() {
        return effective(KEY_LONG_PRESS_DOWNLOAD);
    }

    public static boolean isBoardDownloadEnabled() {
        return effective(KEY_BOARD_DOWNLOAD);
    }

    /**
     * Log dettagliato in logcat ({@code adb logcat -s Morphe:V}). Acceso per default finché le
     * patch sono in collaudo su 14.28.0: senza, quando qualcosa non funziona non si capisce
     * quale hook non sia scattato.
     */
    public static boolean isVerboseLoggingEnabled() {
        return effective(KEY_VERBOSE_LOGGING);
    }

    /**
     * @param tabOrdinal ordinale nell'enum dei tab di Pinterest: 1=CREATE, 2=NOTIFICATIONS,
     *     3=PROFILE, 4=SEARCH.
     * @return true se quel tasto della barra di navigazione va nascosto.
     *
     * <p>HOME (0) e PROFILE (3) non sono nascondibili: la schermata Morphe si raggiunge solo da
     * Profilo → Impostazioni → Morphe, quindi nascondere Profilo chiuderebbe fuori dall'opzione
     * stessa per rimetterlo, lasciando come sola via d'uscita
     * {@code adb shell am start -d morphe://settings}. HOME resta l'unico modo garantito di
     * tornare al feed.
     */
    public static boolean isNavTabHidden(int tabOrdinal) {
        switch (tabOrdinal) {
            case 1:
                return isCreateButtonHidden();
            case 2:
                return isNotificationsButtonHidden();
            case 4:
                return isSearchButtonHidden();
            default:
                return false;
        }
    }
}
