package app.browzomje.extension.pinterest;

import android.content.Context;
import android.content.res.Resources;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Decorate only the success message belonging to the currently completed image. */
public final class DownloadFeedback {
    private static Runnable lastSuccess;
    private static final java.util.Map<Object,String> ATTEMPTS=new java.util.WeakHashMap<>();
    private static final ThreadLocal<Completion> CURRENT = new ThreadLocal<>();
    // Main-thread state, keyed by durable request rather than the Pin or destination.
    private static final java.util.Map<String, Runnable> PROGRESS = new java.util.HashMap<>();
    private static final java.util.Set<String> FINISHED = new java.util.LinkedHashSet<>();

    private DownloadFeedback() {}

    private static final class Completion {
        final String directory;
        boolean requested;
        Completion(String directory) { this.directory = directory; }
    }

    public static String attempt(Context context,Object owner) {
        String key="attempt_"+java.util.UUID.randomUUID();
        synchronized(ATTEMPTS){String old=ATTEMPTS.put(owner,key);if(old!=null)new Handler(Looper.getMainLooper()).post(()->finishProgress(old));}
        started(context,key);
        new Handler(Looper.getMainLooper()).postDelayed(()->{
            synchronized(ATTEMPTS){if(!key.equals(ATTEMPTS.get(owner)))return;ATTEMPTS.remove(owner);}
            finishProgress(key);
        },30000);
        return key;
    }
    public static void finishAttempt(Object owner){
        String key;synchronized(ATTEMPTS){key=ATTEMPTS.remove(owner);}
        if(key!=null)new Handler(Looper.getMainLooper()).post(()->finishProgress(key));
    }
    static void forgetAttempt(Object owner){synchronized(ATTEMPTS){ATTEMPTS.remove(owner);}}
    static void started(Context context,String key){started(context,key,null);}
    static void started(Context context,String key,String preparation) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if(FINISHED.contains(key)||PROGRESS.containsKey(key))return;
            if(preparation!=null){Runnable owned=PROGRESS.remove(preparation);FINISHED.add(preparation);if(owned!=null){PROGRESS.put(key,owned);return;}}
            dismissLastSuccess();
            String text=MorpheStrings.get("download_image_started");
            Runnable cancel=PinterestReflection.showCancelableToast(context,TextUtils.htmlEncode(text),5000,true);
            if(cancel==null){android.widget.Toast toast=android.widget.Toast.makeText(context.getApplicationContext(),text,android.widget.Toast.LENGTH_LONG);toast.show();cancel=toast::cancel;}
            PROGRESS.put(key,cancel);
        });
    }

    private static void finishProgress(String key) {
        Runnable cancel = PROGRESS.remove(key);
        if (cancel != null) cancel.run();
        FINISHED.add(key);
        while (FINISHED.size() > 128) FINISHED.remove(FINISHED.iterator().next());
    }

    static void failed(Context context, String key, String message) {
        new Handler(Looper.getMainLooper()).post(() -> {
            finishProgress(key);
            PinterestUtils.showNativeToast(context, message);
        });
    }

    static void completed(Context context, String key, String directory, Runnable callback) {
        finishProgress(key);
        Completion completion = new Completion(DownloadLocation.displayPath(directory));
        try {
            scoped(completion, () -> {
                if (callback != null) callback.run();
            });
        } finally {
            // Resource lookup does not prove that the native UI accepted a toast.
            // Own the terminal presentation even when a callback also requests one.
            showSuccess(context, completion.directory);
        }
    }

    private static void dismissLastSuccess() {
        if (lastSuccess != null) lastSuccess.run();
        lastSuccess = null;
    }

    private static void showSuccess(Context context, String directory) {
        dismissLastSuccess();
        Resources resources = context.getResources();
        String title = successTitle(context);
        String plain = directory == null ? title : title + "\n" + directory;
        String rich = directory == null ? TextUtils.htmlEncode(title) : html(title, directory);
        lastSuccess = PinterestReflection.showCancelableToast(context, rich, 5000, true);
        if (lastSuccess == null) {
            android.widget.Toast toast = android.widget.Toast.makeText(
                    context.getApplicationContext(), plain, android.widget.Toast.LENGTH_LONG);
            toast.show();
            lastSuccess = toast::cancel;
        }
    }

    private static String successTitle(Context context) {
        Resources resources = context.getResources();
        // Clone patches can rename the resource table as well as the application package.
        for (String packageName : new String[] { "com.pinterest", context.getPackageName() }) {
            int id = resources.getIdentifier("pin_image_download_success", "string", packageName);
            if (id == 0) continue;
            try {
                return resources.getString(id);
            } catch (Resources.NotFoundException unavailable) {
                // A missing success label must never turn a completed download into a crash.
            }
        }
        return MorpheStrings.get(MorpheStrings.IMAGE_DOWNLOAD_SAVED);
    }

    private static void scoped(Completion completion, Runnable callback) {
        Completion previous = CURRENT.get();
        CURRENT.set(completion);
        try {
            callback.run();
        } finally {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }

    /** Replacement for resource lookup in the native toast presenter, never globally. */
    public static String getString(Resources resources, int id) {
        String text = resources.getString(id);
        Completion completion = CURRENT.get();
        if (completion != null
                && "pin_image_download_success".equals(resources.getResourceEntryName(id))) {
            completion.requested = true;
            return ""; // Keep native callbacks and cleanup, present one owned confirmation afterwards.
        }
        return text;
    }

    private static String html(String title, String directory) {
        // The native text-toast model uses Html.fromHtml, which collapses plain newlines.
        return TextUtils.htmlEncode(title) + "<br>" + TextUtils.htmlEncode(directory);
    }

    /** Preserve the native writer's success/error contract and inspect its actual saved URI. */
    public static Object nativeCallback(Context context, Object callback) {
        if (!MorpheSettingsStore.effective(MorpheSettingsStore.KEY_DOWNLOAD_MASTER)) return callback;
        if (callback == null) return null;
        try {
            Class<?> contract = callbackContract(callback.getClass());
            if (contract == null) return callback;
            return Proxy.newProxyInstance(contract.getClassLoader(), new Class<?>[] { contract },
                    (proxy, method, args) -> {
                        Completion previous = CURRENT.get();
                        boolean success = method.getReturnType() == void.class
                                && method.getParameterTypes().length == 1
                                && method.getParameterTypes()[0] == Uri.class;
                        Completion completed = success ? new Completion(directory(context, (Uri) args[0])) : null;
                        if (success) CURRENT.set(completed);
                        try {
                            return method.invoke(callback, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        } finally {
                            if (success) {
                                if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
                                if (completed.requested) new Handler(Looper.getMainLooper()).post(
                                        () -> showSuccess(context, completed.directory));
                            }
                        }
                    });
        } catch (RuntimeException unavailable) {
            return callback;
        }
    }

    // Mirror the writer's argument range so high parameter registers need no scratch register.
    public static Object nativeCallback(Context context, java.io.InputStream input, String filename,
            boolean gif, Object callback) {
        return nativeCallback(context, callback);
    }

    private static Class<?> callbackContract(Class<?> type) {
        for (Class<?> contract : type.getInterfaces()) {
            boolean uri = false, error = false;
            for (Method method : contract.getMethods()) {
                if (method.getReturnType() != void.class || method.getParameterTypes().length != 1) continue;
                uri |= method.getParameterTypes()[0] == Uri.class;
                error |= method.getParameterTypes()[0] == Throwable.class;
            }
            if (uri && error) return contract;
        }
        return type.getSuperclass() == null ? null : callbackContract(type.getSuperclass());
    }

    private static String directory(Context context, Uri uri) {
        if (uri == null) return null;
        try {
            if ("content".equals(uri.getScheme())) {
                try (Cursor cursor = context.getContentResolver().query(uri,
                        new String[] { "relative_path" }, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        String path = cursor.getString(0);
                        if (path != null && !path.isEmpty()) return path.replaceAll("/+$", "");
                    }
                }
            } else if ("file".equals(uri.getScheme())) {
                java.io.File parent = new java.io.File(uri.getPath()).getParentFile();
                String root = Environment.getExternalStorageDirectory().getAbsolutePath() + "/";
                if (parent != null && parent.getAbsolutePath().startsWith(root)) {
                    return parent.getAbsolutePath().substring(root.length());
                }
            }
        } catch (RuntimeException unavailable) {
            // Never guess from the current setting or expose a provider URI as a folder.
        }
        return null;
    }
}
