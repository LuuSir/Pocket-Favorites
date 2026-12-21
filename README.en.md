# Pocket Favorites · 外置收藏夹

[简体中文](README.md) | **English**

**Keep the articles you meant to finish, videos you want to watch and replies you type every day in one searchable Android app.** Your collection stays on your device. No account required.

[Download the latest stable APK](https://github.com/LuuSir/Pocket-Favorites/releases/latest) · [1.0.4 features](releases/v1.0.4.md) · [Video tutorial in Chinese](https://www.bilibili.com/video/BV1dQYs6JEbT/)

> Requires Android 8.0 or later. Upgrading from 1.0.2 or earlier? Follow the [signing migration guide](workflows/release.md#从-102-或更早版本迁移) first. Back up media files and custom clipboard rules separately.

## Save from your browser or another app

The Android share target and Douyin link detection require 1.0.4 or later. Check the version on the release page before downloading.

1. Tap **Share** on a page, video or text selection. Choose **Pocket Favorites** in the Android share sheet. Some apps put it under **More**.
2. Check the suggested title. Leave the destination set to Home or pick a folder such as Weekend reading.
3. Tap **Save** to return to the original app. Cancel leaves your collection unchanged.

<img src="design/share-en.png" width="340" alt="A browser link with an editable title and Weekend reading selected as its destination">

- **Links** open in the built-in browser. Tap a saved **text selection** or a note with several links to copy the original text. Receiving a share needs no clipboard or overlay access.
- **Bilibili** video links and `b23.tv` short links try the Bilibili app first, then fall back to the web if the app cannot handle the link. You can switch to the built-in browser in the editor. Playback needs a connection. Use a version that supports this action when importing a backup of these items.
- If the source app never opens the Android share sheet, copy the link and create an item manually. If a share fails, choose **Export share log** on the error screen or in **Menu**. The local log keeps only times, error codes and version information for the last 20 failures. You choose where to save the file.

## Save a Douyin video from a copied link

Choose **Share → Copy link** in Douyin, then tap the floating button or return to Home in Pocket Favorites. Check the suggested title and URL, then tap **Save**. Tap the item later to open the link in the built-in browser. The video stays online.

Turn this off under **Menu → Clipboard rules → Detect Douyin links**. Custom copy-and-open rules keep the original text. Messages with multiple links require a manual choice.

## Get started

1. Install the [stable APK](https://github.com/LuuSir/Pocket-Favorites/releases/latest).
2. Tap **＋ New** on Home to create a folder or item. Set its Content and choose the Action to run when tapped.
3. Open **Menu → App language** and select **Follow system**, **简体中文**, or **English**. The default follows the system, with English as the fallback for other languages. Saved content and clipboard rules retain their original text.

## Features

- Text and single image, video, or file content. Actions include copy, open app, copy and open app, SHARE, and an in-app web browser with outbound app links.
- Long-press drag sorting with spring animations, pinned items, multiple selection, and batch move / copy / delete. Destination selection uses breadcrumbs.
- Global search, folder breadcrumbs, and a searchable app picker with icons.
- Tap the app name at the top left of Home to open graph view. Tap a folder to enter it or an item to run its action. Pinch to zoom, drag to pan, or expand all descendants.
- Clipboard rules support prefixes, wildcards, and candidate package names. Matching content only prefills an editor; it is saved to Home after confirmation.
- A resizable floating button opens an independent clipboard capture window. A Quick Settings tile toggles the button, including after the app process has been reclaimed.
- Import JSON v1 and v2; export JSON v2. Importing a root folder with an existing name appends an independent copy.

In the 1.0.5 trial, enable **Menu → Floating button → Hold to open the wheel**. Tap to capture or drag immediately to move. Hold to browse, push out on a folder to enter, and pull in to return. Slide along the blue arc clockwise for the next page or counterclockwise for the previous one. Pages wrap in both directions. Slide back out to select a favorite or release on List to search this folder. [Trial instructions](releases/v1.0.5.md).

Enable capture under **Menu → Floating button**. Edit Quick Settings and add **Pocket Favorites overlay**. Grant overlay permission when prompted; some phones also require permission to open windows from the background.

## Build and maintain

Open the repository root in Android Studio with Android SDK 37 and the bundled JBR. With dependencies cached:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain
```

The Debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. See the [Android CI guide](workflows/android-ci.md) for Linux, Codex Cloud, and GitHub Actions. See the [release workflow](workflows/release.md) for signed builds, device data checks, and publishing.

- [Documentation index](reports/README.md)
- [Architecture and entry points](files.md)
- [Technical glossary](glossary.md)
- [Current verification report](reports/resourcetree.md)
- [Outstanding verification](unsure.md)
- [Bilibili favorites export tool](tools/bilibili-export/README.md)

Next steps focus on media collection and device compatibility. The Android package remains `com.example.resouretree`, Room schema v3, and JSON schema v2.

## License

Released under the [MIT License](LICENSE). F-Droid store descriptions are maintained in [fastlane/metadata/android](fastlane/metadata/android/).

[F-Droid MR !57711](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/57711) has been submitted and has passed CI for 1.0.3 with the same release certificate as GitHub and awaits maintainer acceptance. The app is not listed on F-Droid yet. See the [verification report](reports/resourcetree.md) and [F-Droid workflow](workflows/fdroid.md).
