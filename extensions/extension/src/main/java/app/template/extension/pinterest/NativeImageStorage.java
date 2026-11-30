package app.browzomje.extension.pinterest;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

/** Keep native image downloads in the same directory as the download queue. */
public final class NativeImageStorage {
    private NativeImageStorage() {}

    public static java.io.File legacyDirectory(java.io.File original) {
        return DownloadLocation.legacyDirectory(original);
    }

    public static Uri insert(ContentResolver resolver, Uri collection, ContentValues values) {
        String path = values.getAsString(MediaStore.MediaColumns.RELATIVE_PATH);
        if (Build.VERSION.SDK_INT >= 29 && path != null
                && path.replaceAll("/+$", "").equals(Environment.DIRECTORY_PICTURES + "/100PINT/Pins")) {
            // The Images collection rejects Download as a top-level directory.
            // Copy the values so native retry/cleanup state is never changed in place.
            values = new ContentValues(values);
            String destination = DownloadLocation.imageDirectory();
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    DownloadLocation.displayPath(destination));
            collection = DownloadLocation.publicRoot(destination).equals(Environment.DIRECTORY_DOWNLOADS)
                    ? MediaStore.Downloads.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        }
        return resolver.insert(collection, values);
    }
}
