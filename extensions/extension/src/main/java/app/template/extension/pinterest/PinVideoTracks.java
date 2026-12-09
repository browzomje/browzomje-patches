package app.browzomje.extension.pinterest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

final class PinVideoTracks {
    interface VideoPage {
        boolean hasVideo(Object page) throws ReflectiveOperationException;
    }

    interface TrackUrlMatcher {
        boolean matches(String url);
    }

    private PinVideoTracks() {}

    static Integer soleStoryVideoPage(Object story) {
        Object pages = AdDetector.fieldValueBySerializedName(story, "pages");
        Object preview = AdDetector.fieldValueBySerializedName(story, "pages_preview");
        return soleVideoPage(pages, preview, PinVideoTracks::hasVideoBlock);
    }

    private static boolean hasVideoBlock(Object page) throws ReflectiveOperationException {
        Class<?> pageType = page.getClass();
        // Use the closeup player's predicate for the page's actual native model.
        String owner;
        switch (pageType.getName()) {
            case "com.pinterest.api.model.kl0":
                owner = "com.pinterest.api.model.vl0";
                break;
            case "rrb0":
                owner = "hsb0";
                break;
            case "b2b0":
                owner = "t2b0";
                break;
            default:
                throw new IllegalArgumentException("Unrecognized story page model");
        }
        Class<?> pageTypes = Class.forName(owner, false, pageType.getClassLoader());
        return Boolean.TRUE.equals(pageTypes.getMethod("c", pageType).invoke(null, page));
    }

    static String trackUrl(Object spec, TrackUrlMatcher matcher) {
        if (spec == null) return null;
        Object url = AdDetector.fieldValueBySerializedName(spec, "url");
        if (url instanceof String && matcher.matches((String) url)) return (String) url;

        for (Class<?> type = spec.getClass(); type != null && type != Object.class;
                type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getType() != String.class) continue;
                try {
                    field.setAccessible(true);
                    Object value = field.get(spec);
                    if (value instanceof String && matcher.matches((String) value)) return (String) value;
                } catch (IllegalAccessException | RuntimeException ignored) {
                    // Continue through the remaining fields when an older model is inaccessible.
                }
            }
        }
        return null;
    }

    static Integer soleVideoPage(Object pages, Object preview, VideoPage video) {
        Object displayed = pages == null ? preview : pages;
        if (!(displayed instanceof List<?>)) return null;
        Integer match = null;
        int index = 0;
        try {
            for (Object page : (List<?>) displayed) {
                if (video.hasVideo(page)) {
                    if (match != null) return null;
                    match = index;
                }
                index++;
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
        return match;
    }

    static String selectedMenuMp4(Object menu, Map<String, String> tracks, Map<String, Integer> storyPages) {
        if (menu == null) return null;
        Class<?> menuType = menu.getClass();
        // Both native menus store the analytics Pin ID in j and GridActionsViewParams in g.
        String actionsType;
        switch (menuType.getName()) {
            case "g61.w":
                actionsType = "o61.k";
                break;
            case "fdy":
                actionsType = "c6l";
                break;
            case "mwx":
                actionsType = "qsk";
                break;
            default:
                return null;
        }
        try {
            String pinId = (String) menuType.getDeclaredField("j").get(menu);
            Object actions = menuType.getDeclaredField("g").get(menu);
            if (actions == null || !actions.getClass().getName().equals(actionsType)) return null;
            boolean isVideo = actions.getClass().getDeclaredField("l").getBoolean(actions);
            boolean isStory = actions.getClass().getDeclaredField("m").getBoolean(actions);
            Integer page = pinId == null ? null : storyPages.get(pinId);
            if (!isStory && isVideo && page == null) page = 0;
            String selected = selectedMp4(tracks, pinId, page);
            MorpheLog.d(MorpheLog.VIDEO, "native video selection: story=" + isStory
                    + ", hasKnownPage=" + (page != null) + ", hasDirectTrack=" + (selected != null));
            return selected;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
    }

    static String selectedMp4(Map<String, String> tracks, String pinId, Integer page) {
        if (pinId == null || !pinId.matches("[0-9]+")) return null;
        String exact = tracks.get(pinId);
        if (exact != null || page == null) return exact;
        return tracks.get(pinId + "-" + page);
    }
}
