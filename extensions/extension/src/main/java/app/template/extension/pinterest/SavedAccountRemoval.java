package app.browzomje.extension.pinterest;

/** Local saved-login removal only; never remote account deletion or active-session logout. */
final class SavedAccountRemoval {
    interface Store { boolean contains(String id); boolean remove(String id); }
    private SavedAccountRemoval() {}

    static boolean remove(Store store, String id, boolean current, boolean confirmed) {
        return confirmed && !current && store != null && id != null
                && id.matches("[0-9]+") && store.contains(id) && store.remove(id);
    }
}
