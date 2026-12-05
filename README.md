# QuickSense for Android

A document and image helper made to work well with screen readers such as Jieshuo and TalkBack. Everything runs on the phone. It needs no account and no internet.

## What it does
- **Document Reader**: read PDF, Word (.docx), text and EPUB files page by page. Library, resume at the last page, Read aloud, two-finger swipe to turn pages, optional volume keys. Scanned PDF pages are read with OCR.
- **Image Describer**: describes a picture on the phone: objects, text, and QR or UPI codes.
- **Document Analyzer**: counts, outline, keywords, key sentences, dates, links and amounts, and a find box.
- **Document Converter**: convert between TXT, EPUB, DOCX and PDF.
- **Settings**: theme (light, dark, system), voice engine, speech speed and pitch, text size, reading mode, start page, page sound, auto OCR, where converted files are saved, library backup and restore.
- Hindi PDFs that use old fonts (Kruti Dev, Chanakya) are converted to Unicode text.

## Install
Download the APK from the Releases page and open it on an Android 8.0 or newer phone (64-bit ARM). Allow installs from your file manager or browser when asked.

## Build
You need JDK 11 or 17 and the Android SDK (platform 33, build tools 33).

    sh gradlew assembleDebug

The APK is in `app/build/outputs/apk/debug/`. Without a keystore it is signed with the default Android debug key.

To sign with your own key, put a keystore at `keys/quicksense.keystore` and run:

    sh gradlew assembleDebug -PQS_STORE_PASSWORD=... -PQS_KEY_ALIAS=... -PQS_KEY_PASSWORD=...

Keep your keystore private. It is in `.gitignore`. Updates only install over an earlier version if both use the same key.

## Notes
- Built for 64-bit ARM phones only (`arm64-v8a`).
- The official release APK leaves out some Chinese, Japanese and Korean character maps to stay small, so PDFs using those fonts may not read correctly.
- This is a first release. Some features were tested only briefly. Please open an issue if something does not work with your screen reader.

## Contact
Email mohitqqq000@gmail.com, GitHub https://github.com/mohitm1y1

## License
MIT, see `LICENSE`. Third-party credits are in `THIRD_PARTY_NOTICES.md`.
