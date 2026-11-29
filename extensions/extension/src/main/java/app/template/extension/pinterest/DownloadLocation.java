package app.browzomje.extension.pinterest;

import android.os.Environment;
import java.io.File;

/** Shared routing without changing established defaults or queued destinations. */
final class DownloadLocation {
    private DownloadLocation() {}

    static String imageDirectory() {
        String custom = MorpheSettingsStore.downloadFolder();
        return custom.isEmpty() ? "Pinterest/Pins" : custom;
    }

    static String boardDirectory(String folder) {
        return boardDirectory(folder, MorpheSettingsStore.downloadFolder());
    }

    static String boardDirectory(String folder, String custom) {
        return (custom.isEmpty() ? "Pinterest" : custom) + "/" + folder;
    }

    static String videoPath(String filename) {
        String custom = MorpheSettingsStore.downloadFolder();
        return custom.isEmpty() ? filename : custom + "/" + filename;
    }

    /** Old requests retain their original destination after an upgrade or preference change. */
    static String queuedDirectory(String snapshot, String folder) {
        if (snapshot != null && !snapshot.isEmpty() && safeStoredDirectory(snapshot)) return snapshot;
        String legacy = folder == null ? "Pins" : folder.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").replace("..", "_");
        return "Pinterest/" + legacy;
    }

    private static boolean safeStoredDirectory(String path) {
        if (path.startsWith("/") || path.contains("\\") || path.matches("(?s).*[\\p{Cntrl}].*")) return false;
        for (String segment : path.split("/", -1))
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) return false;
        return true;
    }

    static File legacyDirectory(File original) {
        String custom = MorpheSettingsStore.downloadFolder();
        return custom.isEmpty() ? original : new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), custom);
    }
}
