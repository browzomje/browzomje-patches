package app.browzomje.extension.pinterest;

import java.util.ArrayList;
import java.util.List;

/** Searchable destinations for options that live inside settings panels. */
final class SettingsGroups {
    private SettingsGroups() {}

    static final class Entry {
        final String group;
        final String title;
        final String description;
        Entry(String group, String title, String description) {
            this.group = group;
            this.title = title;
            this.description = description;
        }
    }

    private static Entry entry(String group, String title, String description) {
        return new Entry(group, title, description);
    }

    static final Entry[] ENTRIES = {
        entry("ads_group_title", "ads_title", "ads_description"),
        entry("ads_group_title", "shopping_pins_title", "shopping_pins_description"),
        entry("ads_group_title", "search_modules_title", "search_modules_description"),
        entry("ads_group_title", "search_terms_title", "search_terms_description"),
        entry("content_group_title", "hide_video_pins_title", "hide_video_pins_description"),
        entry("content_group_title", "hide_ai_pins_title", "hide_ai_pins_description"),
        entry("content_group_title", "muted_pin_words_title", "muted_pin_words_hint"),
        entry("content_group_title", "search_history_title", "search_history_description"),
        entry("content_group_title", "hide_comments_title", "hide_comments_description"),
        entry("buttons_group_title", "hide_like_title", null),
        entry("buttons_group_title", "hide_comment_button_title", "hide_comment_button_description"),
        entry("buttons_group_title", "hide_search_title", null),
        entry("buttons_group_title", "hide_create_title", null),
        entry("buttons_group_title", "hide_notifications_title", null),
        entry("buttons_group_title", "email_dialog_title", null),
        entry("section_download", "long_press_download_title", "long_press_download_description"),
        entry("section_download", "board_download_title", "board_download_description"),
        entry("section_download", "download_video_label", null),
        entry("section_download", "high_quality_title", "high_quality_description"),
        entry("section_download", "image_download_button_title", "image_download_button_description"),
        entry("section_download", "download_folder_title", "download_folder_hint"),
        entry("section_download", "image_download_history", null),
        entry("sharing_group_title", "screenshot_title", "screenshot_description"),
        entry("sharing_group_title", "sanitize_links_title", "sanitize_links_description"),
        entry("sharing_group_title", "share_link_only_title", "share_link_only_description"),
        entry("sharing_group_title", "system_share_sheet_title", "system_share_sheet_description"),
        entry("sharing_group_title", "external_browser_title", "external_browser_description"),
        entry("section_pin_menu", "menu_filter_title", "menu_filter_hint"),
        entry("section_pin_menu", "image_info_title", "image_info_description"),
        entry("buttons_group_title", "info_replace_title", "info_replace_description"),
        entry("section_pin_menu", "copy_link_label", null),
        entry("section_pin_menu", "label", null),
    };

    static String breadcrumb(Entry entry) {
        return MorpheStrings.get(entry.group) + " › " + MorpheStrings.get(entry.title);
    }

    static List<Entry> search(String input, boolean imageButtonAvailable) {
        String query = MorpheStrings.normalizeSearch(input == null ? "" : input).trim();
        List<Entry> matches = new ArrayList<>();
        if (query.isEmpty()) return matches;
        String[] words = query.split("\\s+");
        for (Entry entry : ENTRIES) {
            if (!imageButtonAvailable && "image_download_button_title".equals(entry.title)) continue;
            String haystack = MorpheStrings.searchAliases(MorpheStrings.get(entry.title));
            if (entry.description != null)
                haystack += " " + MorpheStrings.searchAliases(MorpheStrings.get(entry.description));
            haystack = MorpheStrings.normalizeSearch(haystack);
            boolean match = true;
            for (String word : words) if (!haystack.contains(word)) { match = false; break; }
            if (match) matches.add(entry);
        }
        return matches;
    }
}
