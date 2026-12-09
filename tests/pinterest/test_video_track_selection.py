"""Check native story page selection and video format metadata across model layouts."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
EXTENSION = ROOT / "extensions/extension/src/main/java/app/template/extension/pinterest"
TEST = """
package app.browzomje.extension.pinterest;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;
import java.util.Map;

public class VideoTrackSelectionTest {
    @Retention(RetentionPolicy.RUNTIME)
    public @interface WireName {
        String value();
    }

    private static class Story {
        @WireName("pages") private final List<?> a;
        @WireName("pages_preview") private final List<?> b;

        Story(List<?> pages, List<?> preview) {
            a = pages;
            b = preview;
        }
    }

    private static class VideoFormat {
        private final String unrelatedPreview = "https://example.test/preview.mp4";
        @WireName("url") private final String fieldWithObfuscatedName;

        VideoFormat(String url) {
            fieldWithObfuscatedName = url;
        }
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> tracks = Map.of("123-0", "standard", "456", "known",
            "456-0", "page-zero", "1234-0", "another-pin", "321-1", "another-page");
        PinVideoTracks.VideoPage video = "video"::equals;
        check(Integer.valueOf(0).equals(PinVideoTracks.soleVideoPage(List.of("video"), null, video)),
            "single story page");
        check(Integer.valueOf(1).equals(PinVideoTracks.soleVideoPage(List.of("image", "video"), null, video)),
            "single video among images");
        check(PinVideoTracks.soleVideoPage(List.of("video", "video"), List.of("video"), video) == null,
            "full story overrides preview and does not pick one of multiple videos");
        check("standard".equals(PinVideoTracks.selectedMp4(tracks, "123", 0)), "single video uses page zero");
        check("known".equals(PinVideoTracks.selectedMp4(tracks, "456", 0)), "exact Pin match wins");
        check(PinVideoTracks.selectedMp4(tracks, "123", null) == null, "story has no unique page");
        check(PinVideoTracks.selectedMp4(tracks, "32", 0) == null, "do not match prefixes");
        check(PinVideoTracks.selectedMp4(tracks, "321", 0) == null, "do not choose another page");
        check("another-page".equals(PinVideoTracks.selectedMp4(tracks, "321", 1)), "match known page");
        check(PinVideoTracks.selectedMp4(tracks, null, 0) == null, "missing selection");
        for (String pageModel : List.of("com.pinterest.api.model.kl0", "b2b0", "rrb0")) {
            var constructor = Class.forName(pageModel).getConstructor(boolean.class);
            Object image = constructor.newInstance(false);
            Object clip = constructor.newInstance(true);
            check(Integer.valueOf(1).equals(PinVideoTracks.soleStoryVideoPage(
                new Story(List.of(image, clip), List.of(clip)))), "choose the native video page: " + pageModel);
            check(Integer.valueOf(0).equals(PinVideoTracks.soleStoryVideoPage(
                new Story(null, List.of(clip)))), "preview used when full story is unavailable: " + pageModel);
            check(PinVideoTracks.soleStoryVideoPage(new Story(List.of(clip, clip), List.of(clip))) == null,
                "multiple native video pages remain ambiguous: " + pageModel);
            check(PinVideoTracks.soleStoryVideoPage(new Story(List.of(new Object(), clip), null)) == null,
                "unknown model cannot identify a unique page: " + pageModel);
        }

        for (String menuModel : List.of("g61.w", "mwx", "fdy")) {
            var menuType = Class.forName(menuModel);
            var actionsType = menuType.getField("g").getType();
            var createActions = actionsType.getConstructor(boolean.class, boolean.class);
            var createMenu = menuType.getConstructor(String.class, actionsType);
            Object standard = createMenu.newInstance("123", createActions.newInstance(true, false));
            Object story = createMenu.newInstance("321", createActions.newInstance(true, true));
            Object image = createMenu.newInstance("123", createActions.newInstance(false, false));
            check("standard".equals(PinVideoTracks.selectedMenuMp4(standard, tracks, Map.of())),
                "native video menu resolves page zero: " + menuModel);
            check("another-page".equals(PinVideoTracks.selectedMenuMp4(story, tracks, Map.of("321", 1))),
                "native story menu resolves its exact unique video page: " + menuModel);
            check(PinVideoTracks.selectedMenuMp4(story, tracks, Map.of()) == null,
                "story without a unique page cannot pick an indexed track: " + menuModel);
            check(PinVideoTracks.selectedMenuMp4(image, tracks, Map.of()) == null,
                "image menu cannot reuse a video track: " + menuModel);
        }
        check(PinVideoTracks.selectedMenuMp4(new Object(), tracks, Map.of()) == null,
            "unknown menu model cannot select a track");

        String mp4 = "https://example.test/native.mp4";
        String hls = "https://example.test/native.m3u8";
        check(mp4.equals(PinVideoTracks.trackUrl(new VideoFormat(mp4), url -> url.endsWith(".mp4"))),
            "native serialized URL takes priority over unrelated MP4 fields");
        check(hls.equals(PinVideoTracks.trackUrl(new VideoFormat(hls), url -> url.endsWith(".m3u8"))),
            "native manifest URL recognized without its obfuscated getter");
        check(PinVideoTracks.trackUrl(new VideoFormat(mp4), url -> url.endsWith(".m3u8")) == null,
            "direct URL does not become a streaming URL");
        check(PinVideoTracks.trackUrl(new VideoFormat(null), url -> url.endsWith(".mp4"))
            .equals("https://example.test/preview.mp4"), "compatible field scan fallback");
        System.out.println("PASS native story selection, Pin player keys and serialized video URLs");
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
}
"""
LOG_STUB = """
package app.browzomje.extension.pinterest;

final class MorpheLog {
    static final String ADS = "ADS";
    static final String REFLECTION = "REFLECTION";
    static final String VIDEO = "VIDEO";
    static void d(String category, String message) {}
    static void i(String category, String message) {}
    static void w(String category, String message, Throwable failure) {}
}
"""
PAGE = """
public class %s {
    public final boolean acceptedByNativePredicate;

    public %s(boolean acceptedByNativePredicate) {
        this.acceptedByNativePredicate = acceptedByNativePredicate;
    }
}
"""
PREDICATE = """
public class %s {
    public static boolean c(%s page) {
        return page.acceptedByNativePredicate;
    }
}
"""

MENU = """
public class %s {
    public final String j;
    public final %s g;

    public %s(String id, %s actions) {
        j = id;
        g = actions;
    }
}
"""
ACTIONS = """
public class %s {
    public final boolean l;
    public final boolean m;

    public %s(boolean isVideo, boolean isStory) {
        l = isVideo;
        m = isStory;
    }
}
"""

with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    sources = [EXTENSION / name for name in ("PinVideoTracks.java", "AdDetector.java")]
    fixtures = {"VideoTrackSelectionTest.java": TEST, "MorpheLog.java": LOG_STUB}
    for package, page, predicate in (("com.pinterest.api.model", "kl0", "vl0"), ("", "b2b0", "t2b0"), ("", "rrb0", "hsb0")):
        prefix = f"package {package};\n" if package else ""
        fixtures[f"{page}.java"] = prefix + PAGE % (page, page)
        fixtures[f"{predicate}.java"] = prefix + PREDICATE % (predicate, page)
    fixtures["w.java"] = "package g61;\n" + MENU % ("w", "o61.k", "w", "o61.k")
    fixtures["k.java"] = "package o61;\n" + ACTIONS % ("k", "k")
    fixtures["mwx.java"] = MENU % ("mwx", "qsk", "mwx", "qsk")
    fixtures["qsk.java"] = ACTIONS % ("qsk", "qsk")
    fixtures["fdy.java"] = MENU % ("fdy", "c6l", "fdy", "c6l")
    fixtures["c6l.java"] = ACTIONS % ("c6l", "c6l")
    for name, contents in fixtures.items():
        source = root / name
        source.write_text(contents)
        sources.append(source)
    subprocess.run(["javac", "-d", directory, *sources], check=True)
    subprocess.run(["java", "-cp", directory, "app.browzomje.extension.pinterest.VideoTrackSelectionTest"], check=True)
