# Settings groups

Six compact settings rows each expose a monochrome native icon, a master switch
and a cog with a 48dp touch target. The cog and label open a scrollable panel with
a fixed title and Back action.

- **Disable all ads:** sponsored Pins, product Pins, featured/sponsored board
  modules and seasonal search terms. The summary reports the effective count.
- **Hide content:** video/AI filters, muted words, recent-search and comment hiding.
- **Buttons and interface:** Like/comment/search/create/notification controls, action replacement and
  the email-confirmation dialog preference.
- **Download:** long-press and board downloads, video download, original-image
  quality, the closeup button when available, destination and history.
- **Links and sharing:** screenshot sharing, tracking removal, link-only sharing,
  the Android share sheet and external-browser preferences.
- **Pin menu:** menu filtering, image information, direct-link
  copying and wallpaper actions.

The masters suspend Morphe modifications in their area, retaining native app
behavior. Existing queued downloads are not canceled. All masters default on;
existing child choices remain unchanged, including opt-in video hiding. The four
advertising filters default on for fresh installations and the recommended preset.

## Search and navigation

Search indexes all 32 grouped options using localized and English aliases and
visible descriptions. Results show a localized breadcrumb such as
`Hide content › Hide video pins`. Selecting one opens its panel, scrolls to the
option and briefly highlights it. The query stays available after returning.
Unavailable closeup buttons are excluded. Searching does not open a download,
edit a preference or invoke an action by itself.

## Persistence and runtime gates

Six new master preferences gate the existing child keys through the settings
store. Muted words retain separate selected/effective accessors. The menu filter,
native download interception, native download feedback and injected video/link/
wallpaper entry points honor their respective gates. Download off uses native
image handling rather than swallowing the native request. Restart Pinterest
after changes to rebuild cached native views.

Panels display selected child values even while suspended. Existing image-info
and comment/button dependencies remain enforced across groups. Backups preserve
masters and selected children independently, including while all masters are off.
Old partial backups retain absent master/child choices. Muted-word text remains
local and excluded from backup as before.

## Checks

`test_settings_dependencies.py` exercises every combination within each group
with both master states, selected/effective values, muted words and old settings.
`test_startup_backup.py` covers all suspended groups, roundtrips and old partial
backups. `test_settings_search.py` checks all destinations and breadcrumbs in
all locales, English aliases, description matches, multi-word queries and missing
controls. Production menu/download tests verify native fallback while disabled.
Device checks cover cog navigation, selective edits, master off/on, persistent
selections, breadcrumbs and scrolling to an option inside its panel.
