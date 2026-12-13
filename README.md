# Codeforces Companion (Android)

An Android-first practice companion for browsing Codeforces problems, tracking progress, writing solutions, running custom input, and opening the official submission form.

## Features

- Browse the public Codeforces problemset.
- Search by problem name or contest/problem ID.
- Filter by rating, tag, and solved/attempted/unsolved status.
- Sort by rating, name, or solve count.
- Sync a public Codeforces handle and inspect the latest 1,000 submissions.
- Track solved/attempted problems and solved counts by rating.
- Starter templates for Python, C++, Java, JavaScript, C#, Go, and Rust.
- Run custom input using the Piston online execution service.
- Open Codeforces' official submission form in an authenticated WebView with code prefilled.

## Submission behavior

The app does not submit directly through an undocumented API. It opens the official Codeforces form, pre-fills the source, and asks you to review the language and code and press Submit yourself. Your Codeforces password is entered only on the official Codeforces page.

## Build and download

Every push to `main` triggers the **Build Android APK** GitHub Actions workflow. When it succeeds, open the repository's **Actions** tab, select the latest successful run, and download the `codeforces-companion-debug-apk` artifact. Extract the ZIP and install the APK on your Android phone. You may need to allow installation from your browser or file manager.

You can also run the workflow manually from **Actions → Build Android APK → Run workflow**.

## Build locally

- Android SDK Platform 35
- JDK 17
- Gradle 8.9

Run:

```bash
gradle assembleDebug
```

The APK is created at `app/build/outputs/apk/debug/app-debug.apk`.

## Notes

- Internet is required for Codeforces API, Codeforces pages, and Piston execution.
- Progress sync currently reads the latest 1,000 submissions.
- Piston is a third-party execution service; do not send secrets or sensitive code.
- The editor is currently a plain text editor.
- Minimum Android version: Android 8.0 (API 26).
