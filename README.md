# QuickSense for Android

QuickSense is a reading and everyday-tools app for Android, built to work well with screen readers. It was made for people who use Jieshuo or TalkBack as their main way of using a phone: every screen is a list of plainly named buttons, every result is spoken, and nothing depends on seeing the screen.

Most of it works on the phone with no account and no internet. A few features use an online service, and each of those says so before it is used.

## Accessibility

- Every control is a button with a short name, and its description says the same words, so a screen reader announces what it does.
- Long pages are lists you scroll with a swipe. Nothing is hidden off the side of the screen.
- Results, errors and state changes are announced: what happened, not just that something happened.
- Every screen has Back, and dialogs have Cancel and OK.
- Reading aloud uses the phone's own speech engine, or an online voice if one is chosen.
- Tested with Jieshuo and TalkBack, in English and Hindi.

## Features

**Reading and documents**
- Document Reader: PDF, Word (.docx), text and EPUB, page by page, with a library, resume where you left off, Read aloud, and two-finger swipe to turn pages.
- Moving inside a page: next and previous sentence, next and previous paragraph, next and previous heading (where the document has headings), spell this word, and Where am I, which says the page, the percentage through the book and the paragraph number. Reading History lists the books you have read, newest first, and puts you back on the page you stopped on.
- Scanned PDF pages are read with on-phone OCR, Hindi and English together.
- Old Hindi fonts (Kruti Dev, Chanakya) are converted to Unicode text.
- Document Analyzer: counts, outline, keywords, key sentences, dates, links and amounts, plus a find box.
- Document Converter: TXT, EPUB, DOCX and PDF between each other.
- Document Creator, PDF Tools (merge, split, compress), and an Image and PDF Resizer.
- Zip browsing, and opening a file from another app straight into the right screen.

**Pictures**
- AI Image Describer: a long spoken description of a picture from an online AI service, with Read text in picture and Read QR code done on the phone.
- Text Reader for text in a picture, Scanner for documents, Selfie, Colour Identifier, QR Codes.

**Writing and study**
- Notepad with categories, notes, share and export.
- Study Mode: highlight a paragraph, save it as a note, or make a question with its answer while you read. Highlights show where they sit on the page. Revision lists gather any of them and can be read out, and everything can be exported as text. Every item remembers its book and page, so pressing it opens the book there.
- Password Saver, Link Saver, Checklists, Timetable, Study Hub.

**Sound**
- Voice Recorder, My Player (audio and video, with shuffle, repeat, speed and a sleep-free background player), Audio Editor (trim, speed, convert), and Text to Audio, which turns text into an audio file in the phone's voice or an online voice.

**Everyday tools**
- Calculator, Date Calculator, Unit Converter, Bill Helper, Braille, Status.
- Alarm clock, Reminders, Stopwatch and timer.
- Text Translator between 21 languages.
- Recycle Bin: a deleted note, book, saved link, checklist or recording goes to the bin instead of disappearing, and can be put back. You choose how long it is kept, from one day to ninety, or for ever.
- Storage: how much room the library, cached files, Text to Audio parts, recordings, the bin and the recovery copy are using, and how much space is free. The two clears that destroy something real say so before they run.
- Diagnostic Report: a short report about the app and the phone that you can copy and send when something goes wrong. It never includes documents, notes, addresses, saved passwords or keys.
- Backup and restore of settings, library, notes, study notes, links, passwords and reminders, to a file or to your own Google Drive. Saved passwords travel only inside the encrypted backup, and are locked again with the new phone's own key when it is restored.

## Supported Android and phones

- Android 8.0 (API 26) and newer.
- 64-bit ARM phones (`arm64-v8a`).

## Install

Download the APK from the Releases page and open it on the phone. Allow installs from your file manager or browser when asked. Updates install over an earlier version only if both were signed with the same key.

## Offline and online

Everything below works with no internet and no account: reading, OCR, notes, passwords, links, checklists, timetable, calculator, date calculator, unit converter (except currency), bill helper, braille, recorder, player, audio editor, PDF tools, converter, creator, analyzer, QR codes, scanner, colour identifier, selfie, alarms, reminders, backup to a file, and the phone's own reading voice.

These need the internet:
- **AI Image Describer, Ask about this document, and the online voices in Text to Audio.** The picture or text is sent to an online AI service. There is a warning dialog the first time, which can be turned off with a tick.
- **Text Translator.** Each language is downloaded once, about 30 MB, and needs internet that one time. After that it translates offline.
- **Unit Converter currency rates**, and **Study Hub topics**.
- **The optional update check**, and **translation language packs**.

An account is optional. It exists only to keep a copy of your settings in your own Google Drive, and only Cloud backup offers it. Everything else works without one.

## Permissions and why

- **Camera**: scanner, QR codes, selfies, colour identifier.
- **Microphone**: voice recorder, screen recording narration.
- **Notifications**: alarms, reminders, the recording and playback notifications, update notices.
- **Exact alarms and boot completed**: alarms and reminders that fire on time and survive a restart.
- **Read audio and video, read external storage**: choosing files from the phone, and the player.
- **Install unknown apps**: installing an update from inside the app.
- **Full screen intent and wake lock**: an alarm showing over the lock screen; the player carrying on with the screen off.
- **Internet and network state**: the online features listed above.
- **Advertising ID**: used only by the optional anonymous usage counts, and only if you allow them.

## Privacy

Documents, notes, recordings and passwords stay on the phone. Nothing is uploaded except what you send to an online feature, and each of those says so before it sends anything. Anonymous usage counts and crash reports are off unless you turn them on in Settings, and they never include your documents, notes or recordings. There is no advertising and no tracking beyond that optional count.

## Build

You need JDK 17 and the Android SDK (compile SDK 36, build tools 35).

    sh gradlew assembleDebug

The APK is in `app/build/outputs/apk/debug/`. Without a keystore it is signed with the default Android debug key.

To sign with your own key, put a keystore at `keys/quicksense.keystore` and run:

    sh gradlew assembleRelease -PQS_STORE_PASSWORD=... -PQS_KEY_ALIAS=... -PQS_KEY_PASSWORD=...

Keep your keystore private. It is in `.gitignore`. Updates only install over an earlier version if both use the same key.

## Known limitations

- Built for 64-bit ARM phones only.
- The release APK leaves out some Chinese, Japanese and Korean character maps to stay small, so PDFs using those fonts may not read correctly.
- Online features depend on the services behind them and on the internet; when one fails, the reason is shown in words.
- Study mode saves the whole paragraph you are on. There is no text selection yet, so half a sentence cannot be saved on its own.
- Heading jumps work in documents that carry headings (Word, EPUB, HTML). A PDF or a plain text file has none, and the app says so instead of guessing.
- The Hindi interface is a first stage: about 170 of the app's own words change with the language choice, covering screen titles, buttons and the newest screens. The rest of the interface is still English, and documents are read in their own language.
- Some parts have had limited testing on real phones, particularly the newest ones. Please open an issue if something does not work with your screen reader.

## Contributing

Bug reports are the most useful thing you can send. Say what you did, what you expected to hear, and what happened, and name your screen reader and Android version. Pull requests are welcome for bug fixes; please keep the accessibility rules above, and keep every user-facing word plain.

## Release history

- **2.5.5** (versionCode 58; build 57 was replaced): reliability fixes to backup, restore, the password saver and the recycle bin, a faster page turn, reading navigation, study mode, storage, the first stage of a Hindi interface, and the diagnostic report. See `CHANGELOG.md`.
- **2.5.4** (versionCode 56): one-swipe page turning, page scrolling, and an update notice.
- **2.5.3** (versionCode 55): reading and playback fixes, Text to Audio improvements.
- **2.5.2**: backup and restore, the AI describer rework, the profile and optional Google account, and stability fixes.
- **2.5.1** (versionCode 36): an earlier release.

## Contact

Email mohitqqq000@gmail.com. GitHub: https://github.com/mohitm1y1

## License

MIT, see `LICENSE`. Third-party credits are in `THIRD_PARTY_NOTICES.md`.
