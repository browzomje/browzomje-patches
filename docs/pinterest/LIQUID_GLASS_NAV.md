# Liquid glass navigation

Opt-in patch (`default = false`), Pinterest 14.46.0 and 14.47.0, Android 12 (API 31) and newer.

## What it replaces

From a view dump of the 14.4x home screen: `com.pinterest.navigation.view.FloatingBottomNavBar`
(`#bottom_nav_bar`) is a sibling of `#main_container` inside `#coordinator`. It holds three tabs
(`#bottom_nav_home_icon`, `#menu_search`, `#profile_menu_view`), each with a
`ConstraintLayout #tab_item_root` whose background is a white `GradientDrawable` with a 44 px
(16 dp) corner radius. Those backgrounds are replaced. Class names of the tabs themselves are
obfuscated and are not used.

## How it works

- `MainActivity.onCreate` hook (the same stable anchor the other patches use) starts
  `LiquidGlassNav`, which installs a pre-draw listener on the window.
- The listener finds the bar by class name and the feed by id (`main_container`), then sets a
  `LiquidGlassDrawable` as each tile's background. If Pinterest sets another background it is
  replaced again on the next frame.
- `LiquidGlassDrawable` draws the feed into a `RenderNode` offset by the tile's position, with a
  1 dp blur and (Android 13+) an AGSL shader that bends the image toward the centre near the rim
  with a slight colour split, then a 12% white veil and a gradient rim. The tiles are invalidated
  whenever the screen draws, so the glass follows scrolling. No loop: invalidating during a
  traversal does not schedule a new one.
- Before the feed is drawn into the node, the window background colour is painted, so areas where the feed is
  transparent (the Home tab) show white or dark instead of black.
- Any error three times in a row restores the original white tiles. The `liquid-glass` line in
  the Morphe Diagnostics screen shows whether the tiles were found.

## Limits

- The glass is only as good as what is behind it; over plain white it looks like plain frosted white.
- The white fade behind the three tiles (the bar's own gradient) is left alone.
- The original selected-state colour of a tile is not kept; selection is still shown by the icon.
- Redrawing the feed into the tiles costs some GPU time while scrolling.

## Verification status

| Check | Status |
| --- | --- |
| Structure from a real device dump (ids, classes, radius) | Done |
| Java and Kotlin compiled in this repository's Gradle build | Not run |
| Device: tiles become glass, follow scrolling, icons stay readable | Not run |
| Device: no stutter while scrolling the feed | Not run |
