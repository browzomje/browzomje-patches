# Seasonal search recommendations

The default-on **Hide sponsored search terms** preference is independent of
**Hide board modules in search**. Both are carried by the Disable ads patch.
The setting participates in the recommended preset, backup and restore, and
settings search. Restart Pinterest after changing either setting to rebuild
cached search modules.

## Native anchors

On 14.45.0, `DynamicStoryDeserializer` assigns JSON `referring_source` to an
unannotated String on the dynamic story. The seasonal renderer reads that field,
falling back to the action URL's `rs` query parameter, and compares it with
`slp_rec_seasonal`. This is a source marker, not a story type or an advertising
flag. The matching renderer on 14.44.0 uses the same marker; 14.46.0 retains the
same deserialization contract. Locate these targets again using
`referring_source`, `slp_rec_seasonal`, and `seasonal_key`.

Runtime detection requires a wire story (`story_type`), protects recent searches,
and reads annotated/map referring_source or the manually populated unannotated
fields. It matches the exact source marker or an action URL's exact `rs` value;
it does not match visible titles, query text, unknown sources or arbitrary Pins.
No obfuscated class or field names are pinned. Ideas for you without the seasonal
source remain visible, including when sharing the recommendation story type.

Existing response/accessor hooks filter mutable pages. Existing grid and legacy
list hooks also filter a copy before native code captures indices; immutable
inputs remain unchanged. A page consisting solely of seasonal recommendations
may become empty. The existing all-ad-page pagination safeguard remains in place.

## Validation

`python3 tests/pinterest/test_video_filter.py` runs production detectors and both
list paths against synthetic maps and obfuscated-style model fields. It covers
all four board/term toggle combinations, source and URL fallback, unknown/malformed
models, title/query false positives, recent searches, Ideas for you, immutable
inputs and seasonal-only pages. `test_settings_search.py` checks the complete
localized catalog and multilingual settings search. Real APK and device results
are recorded separately in the private workspace memory; these unit tests do not
prove account-specific server module visibility.
