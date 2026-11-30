package app.browzomje.extension.pinterest;

import android.os.Environment;
import java.io.File;

/** Shared routing without changing established defaults or queued destinations. */
final class DownloadLocation {
    private DownloadLocation() {}

    // Qualified destinations distinguish a public root from older Download-relative preferences.
    static String fromDocumentId(String documentId) {
        if (documentId == null || !documentId.startsWith("primary:"))
            throw new IllegalArgumentException("Unsupported storage volume");
        String path = documentId.substring(8);
        if (path.equals("Download") || path.equals("Downloads")) return "primary:Download";
        if (path.startsWith("Downloads/")) path = "Download/" + path.substring(10);
        return MorpheSettingsStore.normalizeDownloadFolder("primary:" + path);
    }

    static String fromInput(String value) {
        String path = value.trim();
        if (path.equals("Download") || path.startsWith("Download/")
                || path.equals("Pictures") || path.startsWith("Pictures/")
                || path.equals("DCIM") || path.startsWith("DCIM/"))
            return fromDocumentId("primary:" + path);
        return MorpheSettingsStore.normalizeDownloadFolder(value);
    }

    static String inputText(String destination) {
        return destination.startsWith("primary:") ? destination.substring(8) : destination;
    }

    static String publicRoot(String destination) {
        if (!destination.startsWith("primary:")) return Environment.DIRECTORY_DOWNLOADS;
        String path = destination.substring(8);
        int slash = path.indexOf('/');
        return slash < 0 ? path : path.substring(0, slash);
    }

    static String relativePath(String destination) {
        if (!destination.startsWith("primary:")) return destination;
        int slash = destination.indexOf('/');
        return slash < 0 ? "" : destination.substring(slash + 1);
    }

    static String displayPath(String destination) {
        String relative = relativePath(destination);
        return publicRoot(destination) + (relative.isEmpty() ? "" : "/" + relative);
    }

    static File directory(String destination) {
        return new File(Environment.getExternalStoragePublicDirectory(publicRoot(destination)),
                relativePath(destination));
    }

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
        if (path.startsWith("primary:")) {
            String root = publicRoot(path);
            if (!root.equals("Download") && !root.equals("Pictures") && !root.equals("DCIM")) return false;
            path = relativePath(path);
            if (path.isEmpty()) return true;
        }
        if (path.startsWith("/") || path.contains("\\") || path.matches("(?s).*[\\p{Cntrl}].*")) return false;
        for (String segment : path.split("/", -1))
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) return false;
        return true;
    }

    static File legacyDirectory(File original) {
        String custom = MorpheSettingsStore.downloadFolder();
        return custom.isEmpty() ? original : directory(custom);
    }
}
