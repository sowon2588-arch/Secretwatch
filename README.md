# Secret Watch v0.3.0

Android prototype for Roblox Steal & Defend Pets.

## Trigger words
The upper-center banner OCR triggers a Discord embed if it detects any of:
- 신성한
- 비밀
- 신화급
- divine
- 디바인
- secret

It ignores banners that contain none of those words, including the screenshot's `전설급 펫이 나타났습니다!` text.

## Notes and limitations
This is a prototype based on the supplied screenshot. OCR is limited to an upper-center crop and can miss text due to font, animation, resolution, scaling, or a different banner position. It reports the matching word and OCR banner text; it does not guarantee accurate extraction of a distinct pet name. Duplicate identical banner text is suppressed for 60 seconds.

Android screen capture requires user approval and shows a persistent foreground notification. Some devices may stop the service due to battery/background restrictions.

## Build
Open this project in Android Studio with Android SDK 35 and Java 17. Sync Gradle, then choose Build > Build APK(s). The debug APK is normally at `app/build/outputs/apk/debug/app-debug.apk`.

Create a new Discord webhook (do not reuse the webhook previously posted in chat) and enter it directly in the app.

## Build an APK using GitHub from your phone

This project includes a GitHub Actions workflow at
`.github/workflows/android.yml`. It builds a debug APK automatically.

1. Extract this ZIP on your phone using the Files app.
2. Sign in at https://github.com/ and create a **new repository**.
   A private repository is a good choice. Do not upload your Discord webhook URL.
3. Open the repository, choose **Add file → Upload files**, and upload the
   extracted project contents, including the `.github` folder. The repository
   root must contain `build.gradle`, `settings.gradle`, and the `app` folder.
   If the `.github` folder is hidden by your file manager, enable showing hidden
   files or upload that folder separately.
4. Commit the uploaded files to the `main` branch.
5. In the repository, open **Actions**. If GitHub asks, enable workflows.
   Select **Build Secret Watch APK** and wait for the run to finish.
6. Open the completed workflow run. Under **Artifacts**, download
   `SecretWatch-debug-apk`. Extract the downloaded artifact ZIP to get
   `app-debug.apk`.

If the workflow does not start automatically, open **Actions → Build Secret
Watch APK → Run workflow**.

The APK is a debug build, not a Play Store release. Android may ask you to
allow installation from the browser or file manager. Only install APKs you
built and trust. This workflow builds the project; it does not test the
game-specific OCR detection on your phone.
