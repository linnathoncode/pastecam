# pastecam

pastecam is for photos you need for a moment, then want to paste into another app. Take a receipt, note, label, document, whiteboard, or quick reference photo, switch apps, and paste it.

Normal captures stay in private app cache and are copied to the Android clipboard. They do not appear in Gallery, Google Photos, Camera, or cloud backup. Use Save only when you actually want to keep the photo.

## Open and run

Open this folder in Android Studio, allow Gradle to sync, then run the `app` configuration on an Android 10 or later device. The app needs camera permission.

## Intended usage

- Capture takes a JPEG, stores it in temporary cache, and copies it to the clipboard.
- Hold the phone sideways and the photo comes out sideways too, the right way up, even though the app itself stays upright. Held flat over a table, it keeps the last way you held it.
- The volume keys (and a camera key, on phones that have one) also take a photo while the viewfinder is showing. Holding a key takes one photo. On the photo sheet and the drawing screen they change the volume as usual.
- Paste the photo into an app that accepts image clipboard data.
- The app never writes a normal capture to your gallery.
- Save writes the current photo to `Pictures/pastecam/`.
- Share is available when paste is not supported by the destination app.
- Delete removes the photo and clears it from the clipboard. Undo in the toast brings it back for a few seconds.
- The last photo is still there when you come back, even if Android closed the app in the meantime. A photo you deleted stays deleted.
- Draw on a photo from its sheet; Apply copies the drawn version to the clipboard.
- Join from a photo's sheet picks photos from this session (Load older shows earlier ones still in the cache), lets you set their order and a layout (Stack, Side by side or Grid), then copies them as one image.
- The Paste screenshot tile in Quick Settings captures the whole screen into Pastecam: tap it, and the screenshot is copied to the clipboard and kept in the same private cache as photos, never in the gallery. A quick white flash and a haptic tick show it was taken, then a small card with the thumbnail sits at the top of the screen for a couple of seconds; tap it to open Pastecam, or just carry on and it gets out of the way. Open Pastecam afterwards to see it as the latest photo, draw on it or join it with others. To add the tile, edit your Quick Settings and drag Paste screenshot in (the plain Screenshot tile on some phones is the phone's own).
- Screenshots need no prompt once you turn on "pastecam screenshots" in Android's accessibility settings (Android 11 or newer). The tile's first tap, a long press on it, or the screenshot button on the camera screen takes you there. If Android says the setting is restricted, open Pastecam's app info, tap the three dots, choose Allow restricted settings and try again. The service can only take screenshots: it gets no window content, typing or gestures. While it's off, on Android 10, or if it can't capture, the tile asks with Android's screen capture prompt each time.
- Apps that block screenshots (banking apps, private browser tabs) come out black, so Pastecam says it can't capture them and leaves the clipboard as it was.
- Photos in the private cache are deleted 24 hours after they were taken, the last one included, without the app being open. Android can hold this back, usually by less than an hour, and a phone that is switched off does it after the next start. If you force stop pastecam, it waits until you open the app again. The cache also holds at most about 20 photos. Photos you saved are never touched.

## Updates

pastecam updates itself from this repo's [releases](https://github.com/linnathoncode/pastecam/releases). When you open it, it asks GitHub for a newer version, at most once an hour. If there is one, a yellow dot shows on the logo. Tap the logo for the version and the **Update** button. Nothing is downloaded before you press it. This is the only thing pastecam uses the internet for; photos never leave the phone by themselves.

The first time, Android asks you to allow pastecam to install apps. After that it installs the update and closes the app. On Android 12 and newer it usually does that without asking again; on older versions it asks each time.

What it checks before Android gets the file: that it comes from this repo's releases, that its size and SHA-256 are the ones GitHub lists, that it's pastecam and newer, and that it's signed with the same key as the app you have. Android checks the key again. The code is in `app/src/main/java/com/pastecamera/update`, tested in `app/src/test` (`gradlew.bat :app:testReleaseUnitTest`).

### Publishing one

1. Raise `appVersion` in `app/build.gradle.kts` and commit.
2. With `JAVA_HOME` and `ANDROID_HOME` set, run `node scripts/android-release.mjs`. It builds the APK, checks its version and key, and prints the `gh release create` command.
3. Run that command. It makes the tag and publishes the APK, for anyone to download.

Build it on the same computer each time. The app is signed with that computer's debug key, `.android/debug.keystore` in your home folder. **Back that file up:** without it, no phone can update, only uninstall and start over.

## Pasting

Clipboard image support varies by receiving app. Test paste behavior on the specific Android apps you use.
