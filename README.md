# Translog

Catch words from foreign film subtitles (English and Chinese), translate them on your phone, and learn them with spaced repetition (FSRS).

## Install on your phone

1. Open the **Releases** page of this repo, tag `latest`, and download `translog-debug.apk`.
2. Open the file on your phone and allow "Install unknown apps" for your browser or file manager when Android asks.
3. Updates install over the old version; your words stay.

## Capture while watching

Add **Translog** to the iQOO smart sidebar (or any floating-window app list). When it opens as a small window over the video, it goes straight to *Capture word*; full screen, it shows the full app.

Long-press the Translog icon for the *Capture word* and *Start review* shortcuts.

## How it is built

- UI: `app/src/main/assets/web/` (HTML, CSS, JS) shown in a WebView. Words are stored on the phone (WebView storage).
- Offline English-Indonesian dictionary (`assets/web/dict-en-id.tsv`, 36k words from Wiktionary via kaikki.org and FreeDict, CC BY-SA 4.0). Rebuild it with the *Build dictionary* workflow (artifact + log), review it, then commit it.
- Native (Kotlin): on-device translation with ML Kit + pinyin4j, Explain with Google Gemini (your own key, Settings → AI explanations), text-to-speech, export/import files, daily review reminder.
- Words saved by the previous version are moved over on first launch.

Every push builds a debug APK with GitHub Actions and publishes it to the `latest` release.

To try the UI in a browser: `cd app/src/main/assets/web && python3 -m http.server`, then open `app.html` (translation needs the Android app).
