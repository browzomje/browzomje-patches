package app.browzomje.extension.pinterest;

import java.lang.reflect.*;
import java.util.*;

/** Read-only paging through the application's authenticated board service. */
public final class NativeBoardPager {
    private static volatile Object service;
    private static volatile Method request;
    private static final ThreadLocal<Boolean> READING = new ThreadLocal<>();
    private NativeBoardPager() {}
    static boolean available(){return service!=null&&request!=null;}
    public static boolean reading() { return Boolean.TRUE.equals(READING.get()); }

    public static void capture(Object candidate) {
        if (candidate == null) return;
        for (Class<?> contract : candidate.getClass().getInterfaces()) {
            for (Method method : contract.getMethods()) {
                if (method.getParameterTypes().length == 1 && method.getParameterTypes()[0] == String.class
                        && method.getGenericReturnType().toString().contains("com.pinterest.legacy.feeds.DynamicFeed")) {
                    request = method;
                    service = candidate;
                    BoardDownloadQueue.serviceReady();
                    return;
                }
            }
        }
    }

    static boolean enabled() { return false; }

    static String nativeFields() { return "pin.id,pin.type,pin.images,pin.board,pin.videos,pin.story_pin_data,pin.is_owned_by_viewer"; }

    static List<?> all(String id) throws Exception {
        Object owner = service;
        Method call = request;
        if (owner == null || call == null || id == null || !id.matches("[0-9]+"))
            throw new IllegalStateException("Board service unavailable");
        LinkedHashMap<String,Object> pins = new LinkedHashMap<>();
        Set<String> bookmarks = new HashSet<>();
        String bookmark = "";
        READING.set(true);
        try {
            for (int page = 0; page < 1000; page++) {
                String url = "boards/" + id + "/pins/?page_size=100&filter_section_pins=false&filter_stories=false&fields="
                        + android.net.Uri.encode(nativeFields())
                        + (bookmark.isEmpty() ? "" : "&bookmark=" + android.net.Uri.encode(bookmark));
                Object stream = call.invoke(owner, url);
                Method blocking = null;
                for (Method m : call.getReturnType().getDeclaredMethods()) {
                    if (m.getReturnType() == Object.class && m.getParameterTypes().length == 0
                            && Modifier.isFinal(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())) {
                        if (blocking != null) throw new IllegalStateException("Ambiguous blocking API");
                        blocking = m;
                    }
                }
                if (blocking == null) throw new IllegalStateException("Missing blocking API");
                Object feed = blocking.invoke(stream);
                if (feed == null || !feed.getClass().getName().equals("com.pinterest.legacy.feeds.DynamicFeed"))
                    throw new IllegalStateException("Unexpected board response");
                List<?> items = null;
                for (Method m : feed.getClass().getDeclaredMethods()) {
                    if (m.getParameterTypes().length == 0 && m.getReturnType() == List.class) items = (List<?>) m.invoke(feed);
                }
                if (items == null) throw new IllegalStateException("Missing board items");
                MorpheLog.i(MorpheLog.BOARD,"board paging page " + (page+1) + ": " + items.size() + " models");
                for (Object pin : items) {
                    Object key = AdDetector.fieldValueBySerializedName(pin, "id");
                    if (key instanceof String && AdDetector.isCandidateModel(pin.getClass())) pins.put((String) key,pin);
                }
                String next = null;
                for (Field f : feed.getClass().getDeclaredFields()) {
                    if (f.getType() == String.class && Modifier.isFinal(f.getModifiers()) && !Modifier.isStatic(f.getModifiers())) {
                        if (next != null) throw new IllegalStateException("Ambiguous bookmark");
                        f.setAccessible(true); next = (String) f.get(feed);
                    }
                }
                if (next == null || next.isEmpty() || next.equals("-end-")) return new ArrayList<>(pins.values());
                if (!bookmarks.add(next)) throw new IllegalStateException("Repeated board bookmark");
                bookmark = next;
            }
            throw new IllegalStateException("Board page limit exceeded");
        } finally { READING.remove(); }
    }
}
