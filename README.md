# browzomje's Morphe Patches

[Morphe](https://morphe.software) patches for Pinterest and Easy Sudoku on Android.

[Add to Morphe Manager](https://morphe.software/add-source?github=browzomje/browzomje-patches) · [Releases](https://github.com/browzomje/browzomje-patches/releases)

## Patch list

<!-- PATCHES_START EXPANDED -->
> **[v1.24.0-dev.3](https://github.com/browzomje/browzomje-patches/releases/tag/v1.24.0-dev.3)**&nbsp;&nbsp;•&nbsp;&nbsp;`dev`&nbsp;&nbsp;•&nbsp;&nbsp;48 patches total
<details open>
<summary>📦 Pinterest&nbsp;&nbsp;•&nbsp;&nbsp;43 patches</summary>
<br>

**🎯 Supported versions:**

| 14.46.0 | 14.47.0 |
| :---: | :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Account lock](#account-lock) | Shows a lock screen on launch. Each saved account gets its own password, and the password you type opens that account. Passwords are set in Morphe settings. |  |
| [Choose startup tab](#choose-startup-tab) | Choose Home, Search or Saved for fresh launcher starts. Keeps deep links, notifications and restored sessions unchanged. Configure in Morphe settings. |  |
| [Copy direct link](#copy-direct-link) | Adds a "Copy direct link" option to the pin menu, copying the direct CDN media link instead of the Pinterest web link. |  |
| [Disable AppsFlyer tracking](#disable-appsflyer-tracking) | Neutralises the AppsFlyer attribution SDK, so no install, event or uninstall data leaves the device. |  |
| [Disable Google Engage](#disable-google-engage) | Stops Pinterest publishing your content to Google (Discover, Assistant, Play Store). |  |
| [Disable Google Engage worker](#disable-google-engage-worker) | Blocks the periodic Google Engage job, the other way content reaches Google. |  |
| [Disable ads](#disable-ads) | Removes sponsored pins from the home, search, related and board feeds. Also carries the "Hide product pins" and "Hide board modules in search" filters, the default-on "Hide sponsored search terms" filter, and the opt-in "Hide video pins" filter and the default-on "Hide AI-labeled Pins" filter, all switchable from the Morphe settings screen. |  |
| [Disable email confirmation dialog](#disable-email-confirmation-dialog) | Closes the "confirm your email" modal, and similar ones, when enabled in Morphe settings. |  |
| [Disable third-party trackers](#disable-third-party-trackers) | Turns off the embedded advertising and telemetry SDKs (AdMob, Bugsnag, Firebase, Privacy Sandbox) and strips the Advertising ID permission. This patch leaves Firebase Messaging enabled. |  |
| [Download board](#download-board) | Adds an option to the board's "…" menu to bulk download the images and videos of the loaded pins. |  |
| [Download images in highest available quality](#download-images-in-highest-available-quality) | Checks for an original image before downloading, with automatic fallback to the largest available app variant. |  |
| [Download pin from long press](#download-pin-from-long-press) | Adds a download action to the long-press pin menu, including the list layout on Pinterest 14.45.0. |  |
| [Download video](#download-video) | Adds a "Download video" option to the pin menu, saving the clip to the Downloads folder. |  |
| [Filter pin menu actions](#filter-pin-menu-actions) | Hides selected native pin menu actions by their localized labels, one per line. |  |
| [GmsCore support for Pinterest](#gmscore-support-for-pinterest) | Enables Google sign-in and push registration through Morphe MicroG 8.0+ when available. Email sign-in remains available. |  |
| [Hide Create nav button](#hide-create-nav-button) | Hides the "+" (create Pin) navigation button, when enabled in Morphe settings. |  |
| [Hide Notifications nav button](#hide-notifications-nav-button) | Hides the notifications navigation button, when enabled in Morphe settings. |  |
| [Hide Search nav button](#hide-search-nav-button) | Hides the search navigation button, when enabled in Morphe settings. |  |
| [Hide ad views](#hide-ad-views) | Collapses Pinterest's ad-only views, so no ad chrome is drawn even if the app builds one. Follows the "Disable ads" switch. |  |
| [Hide comments](#hide-comments) | Hides the pin comments section, the comment preview and the comments button, when the matching Morphe setting is enabled. |  |
| [Hide greeting header buttons](#hide-greeting-header-buttons) | Hides the create and inbox buttons in the home feed header, when the matching Morphe settings are enabled. |  |
| [Hide repeat Save in saved pin menus](#hide-repeat-save-in-saved-pin-menus) | Hides Save on long press for pins already on a board you own or collaborate on when viewing saved pins. Open the pin to save it to another board. |  |
| [Hide save for later tooltip](#hide-save-for-later-tooltip) | Always hides the save-for-later education popup without disabling the Save button. |  |
| [Hide screenshot share menu](#hide-screenshot-share-menu) | Removes the panel Pinterest opens after a screenshot, and stops it watching for screenshots where possible. |  |
| [Hide search history](#hide-search-history) | Hides the "Recent searches" section on the search screen and below the search bar. Pinterest still logs searches server-side. |  |
| [Keep Home feed](#keep-home-feed) | Keeps the Home feed when returning to Home instead of refreshing automatically. Pull-to-refresh remains available. Off by default and in the recommended preset; enable it in Morphe settings. |  |
| [Liquid glass navigation](#liquid-glass-navigation) | Adds an optional Liquid Glass switch to Morphe navigation settings. Off by default. Requires Android 12 or newer. |  |
| [Morphe runtime names](#morphe-runtime-names) | Resolves the class Pinterest builds its toasts with, so Morphe's messages look like the app's own. |  |
| [Morphe settings entry](#morphe-settings-entry) | Adds the "Morphe" item to the Account Settings list to open the toggle screen. |  |
| [Morphe settings screen (label)](#morphe-settings-screen-label) | Renames the reused string resource for the "Morphe" entry in Settings, across all languages. |  |
| [Morphe settings screen (manifest)](#morphe-settings-screen-manifest) | Registers the Morphe settings Activity in the manifest, with an intent-filter for the morphe:// scheme. |  |
| [Neutralize advertising ID](#neutralize-advertising-id) | Returns an empty Google Advertising ID and forces "limit ad tracking", without crashing the app. |  |
| [Open links in the default browser](#open-links-in-the-default-browser) | Opens links in the phone's default browser instead of Pinterest's in-app browser, when the matching Morphe setting is enabled. |  |
| [Quick save to profile](#quick-save-to-profile) | Tap Save to add or remove a Pin from your profile. Press and hold Save on an open Pin to choose a board. |  |
| [Repair Firebase registration](#repair-firebase-registration) | Uses the original Pinterest certificate fingerprint in Firebase Installations requests to help a re-signed app register for push notifications. |  |
| [Sanitize copied links](#sanitize-copied-links) | Turns the pin.it link that "Copy link" copies, whose slug identifies who shared it, into the plain pin link. Switchable from Morphe settings. |  |
| [Sanitize shared links](#sanitize-shared-links) | Strips tracking parameters from the link on the Android share sheet and resolves pin.it short links to the plain pin link. Switchable from Morphe settings. |  |
| [Set pin as wallpaper](#set-pin-as-wallpaper) | Adds a "Set as wallpaper" option to the pin menu, which downloads the image and sets it as the device wallpaper. |  |
| [Show Create in the bottom bar](#show-create-in-the-bottom-bar) | Moves Pinterest's Create button from the Home header to the bottom navigation. |  |
| [Show Messages in the bottom bar](#show-messages-in-the-bottom-bar) | Moves Pinterest's Inbox from the Home header to the bottom navigation. |  |
| [Show image download button](#show-image-download-button) | Adds an image download action before Save, with a separate row when space is limited. |  |
| [Show pin image information](#show-pin-image-information) | Shows optional image dimensions and format below the image or instead of like/comment actions. |  |
| [Use the system share sheet](#use-the-system-share-sheet) | Opens the Android system share sheet instead of Pinterest's in-app share sheet, when the matching Morphe setting is enabled. |  |

</details>

<details open>
<summary>📦 Easy Sudoku&nbsp;&nbsp;•&nbsp;&nbsp;5 patches</summary>
<br>

**🎯 Supported versions:**

| 5.70.0 |
| :---: |

| 💊&nbsp;Patch | 📜&nbsp;Description | ⚙️&nbsp;Options |
|----------|----------------|-----------|
| [Disable ad SDK](#disable-ad-sdk) | Stops the AppLovin MAX mediation stack — and with it Pangle, Amazon APS, Chartboost, InMobi, Mintegral, Fyber, Bigo and the rest — from ever initialising. The game starts faster and makes no ad-network requests at all. Requires "Remove ads": on its own it would only make the app fail to find ads, not stop asking for them. |  |
| [Disable tracking](#disable-tracking) | Hands out an empty Google Advertising ID with "limit ad tracking" turned on, and stops AppsFlyer from sending install attribution and events. The game keeps working normally: nothing in it waits for attribution data. |  |
| [Instant rewards](#instant-rewards) | Grants the reward of every "watch an ad" button — hints, streak repairs, extra puzzles — immediately, without playing a video. This is what keeps those buttons working once "Remove ads" is enabled: without it the game believes no video is available and hands out nothing. |  |
| [Reclaim ad banner space](#reclaim-ad-banner-space) | Collapses the empty strip the banner used to occupy at the bottom of the board, so the puzzle gets the space back instead of staring at a blank rectangle. Only useful together with "Remove ads". |  |
| [Remove ads](#remove-ads) | Turns off every ad Easy Sudoku shows: the home banner, the interstitials between puzzles, the app-open ad and all the background preloading. It works by telling the game its own "ads removed" purchase is already active, which also unlocks the Fun, Ice and Killer Sudoku modes that are otherwise gated behind watching ads. Keep "Instant rewards" enabled too, or the "watch an ad for a hint" buttons stop giving anything. |  |

</details>

<!-- PATCHES_END -->

## Installation

Add this repository as a patch source in Morphe Manager. Choose a supported app
version from the list above, select the patches you want, then patch and install
the APK.

For Pinterest Google sign-in, enable **GmsCore support for Pinterest** and add
your Google account to Morphe MicroG 8.0+ first. See the
[authentication notes](docs/pinterest/AUTHENTICATION.md) for provider compatibility
and the email/password diagnostic comparison.

## Development

- [Contributing and reporting issues](CONTRIBUTING.md)
- [Pinterest porting and verification](docs/pinterest/PORTING.md)
- [Morphe build documentation](https://github.com/MorpheApp/morphe-documentation)

## License

[GNU General Public License v3.0](LICENSE)
