package com.quicksense.reader;

/** Plain, step by step tutorials. Every feature has one. Lines starting with "# " are headings. */
final class HelpTexts {
    private HelpTexts() {}

    static String[] forKey(String cls) {
        if (cls == null) cls = "";
        String k;
        if (cls.equals("DocReaderActivity") || cls.equals("LibraryActivity") || cls.equals("AddToLibraryActivity") || cls.equals("ReaderActivity")) k = "reader";
        else if (cls.equals("ImageDescriberActivity")) k = "image";
        else if (cls.equals("TextReaderActivity")) k = "textreader";
        else if (cls.equals("TextToolsActivity")) k = "texttools";
        else if (cls.equals("DocumentAnalyzerActivity")) k = "analyzer";
        else if (cls.equals("ConverterStartActivity") || cls.equals("DocumentConverterActivity")) k = "converter";
        else if (cls.equals("CreatorActivity")) k = "creator";
        else if (cls.equals("PdfToolsActivity") || cls.equals("PdfToolActivity")) k = "pdf";
        else if (cls.equals("LinkSaverActivity")) k = "links";
        else if (cls.equals("NotepadActivity") || cls.equals("NotesActivity") || cls.equals("NoteActivity")) k = "notepad";
        else if (cls.equals("PasswordSaverActivity")) k = "passwords";
        else if (cls.equals("KnowledgeHubActivity") || cls.equals("TopicActivity")) k = "study";
        else if (cls.equals("TranslatorActivity")) k = "translator";
        else if (cls.equals("SelfieActivity")) k = "selfie";
        else if (cls.equals("UnitConverterActivity")) k = "units";
        else if (cls.equals("ScannerActivity")) k = "scanner";
        else if (cls.equals("ColorActivity")) k = "color";
        else if (cls.equals("RecorderActivity") || cls.equals("RecorderSettingsActivity") || cls.equals("RecordingsActivity") || cls.equals("RecordScreenActivity") || cls.equals("RecordSetupActivity")) k = "recorder";
        else if (cls.equals("MyPlayerActivity") || cls.equals("MediaBrowseActivity") || cls.equals("PlayerActivity")) k = "player";
        else if (cls.equals("RemindersActivity")) k = "reminders";
        else if (cls.equals("QrActivity")) k = "qr";
        else if (cls.equals("UpdateActivity") || cls.equals("SettingsActivity") || cls.equals("PageSoundActivity")) k = "settings";
        else if (cls.equals("CategoryActivity")) k = "category";
        else k = "general";
        return get(k);
    }

    private static String[] get(String k) {
        if (k.equals("reader")) return new String[] {"Document Reader",
            "# What it does\nOpens PDF, Word, EPUB, text and other documents and reads them page by page, with speech if you want it. Everything stays on your phone.\n"
            + "# Open a document\n1. On the home screen, press Document Reader.\n2. Press the button to choose a document from your phone, or open one from your library.\n3. Wait a moment. The book opens on its first page, or on the page where you stopped last time.\n"
            + "# Read\n1. Use Next and Previous to turn pages. If you turned on Volume keys turn pages in Settings, the volume buttons turn pages too.\n2. Press Read to listen. Press it again to pause.\n3. Press the page button to jump to any page number.\n"
            + "# More actions\nThe More options button has search, bookmarks, document information, sleep timer, reading speed and remove from library.\n"
            + "# Library\nThe library keeps the books you opened. Open it to sort, rename or remove a book. Removing a book from the library does not delete your original file.\n"
            + "# If your book does not open\nSome files are damaged or locked with a password. Try another copy of the file.\n"
            + "# Leaving\nPress Back to return. QuickSense remembers your page, and if Android closes the app while you read, the book opens again at the same page next time."};
        if (k.equals("image")) return new String[] {"Image Describer",
            "# What it does\nTells you what is in a picture, and reads any QR code. Everything is worked out on your phone.\n"
            + "# Steps\n1. Press Choose image to pick a picture, or Take a photo to use the camera. Allow the camera if asked.\n2. Wait for the description. The status line says when it is ready.\n3. Press Read aloud to hear it, Copy description to copy it, or Share description to send it.\n"
            + "# Tips\nHold the phone steady and in good light. A QR code in the picture is read out, and nothing is opened for you."};
        if (k.equals("textreader")) return new String[] {"Text Reader",
            "# What it does\nReads printed text from a photo or picture on your phone, then reads it aloud. No internet is used.\n"
            + "# Steps\n1. Press Take photo, or Choose image.\n2. Wait while the text is recognised.\n3. The text appears on the screen. Use the buttons to read it aloud, copy it, or open it in the Document Reader.\n"
            + "# Tips\nKeep the page flat, well lit and fully in view."};
        if (k.equals("texttools")) return new String[] {"Text Tools",
            "# What it does\nCleans up and changes text on your phone.\n"
            + "# Steps\n1. Type in the Your text box, or press Paste, or Open file to load a text file.\n2. Press a tool. Clean up joins lines that were broken in the middle of a sentence, which helps with text copied from PDFs.\n3. Other tools remove extra spaces, blank lines and repeated lines, sort or reverse lines, number lines, change letter case, and find and replace.\n4. Find links, Find emails and Find numbers list only those items from your text.\n5. Count tells you the words, characters, lines and listening time. Top words shows the most used words.\n6. Undo brings back the text from before the last change.\n7. Copy, Share, Save file or Read finish the job. Read opens the text in the reader to listen to it."};
        if (k.equals("analyzer")) return new String[] {"Document Analyzer",
            "# What it does\nLooks through a document and gives you a short report about it.\n"
            + "# Steps\n1. Press Choose from library or Choose from phone.\n2. Wait for the report to finish.\n3. Read the report. Use Find to look for a word in it.\n4. Press Copy report or Share report if you want to keep it."};
        if (k.equals("converter")) return new String[] {"Document Converter",
            "# What it does\nChanges a document from one type to another, for example a Word file to PDF.\n"
            + "# Steps\n1. Press Choose from your library or Choose from your phone.\n2. Choose the new type with the Change to button.\n3. Wait while it converts.\n4. Then press Read it now, Share, or Add to library."};
        if (k.equals("creator")) return new String[] {"Document Creator",
            "# What it does\nMakes a new document from text you type.\n"
            + "# Steps\n1. Press Choose format and pick the type, such as text, Word or PDF.\n2. Type a title and your text.\n3. Press Create document.\n4. Choose where to save it, or share it."};
        if (k.equals("pdf")) return new String[] {"PDF Tools",
            "# What it does\nCombines, separates, rotates, deletes pages from, rearranges, compresses and exports PDF files. Your original files are never changed. Every result is a new copy.\n"
            + "# Steps\n1. Press the tool you need.\n2. Choose your PDF files from your phone or your library.\n3. Type the pages or options if the tool asks for them. For example 1-3,5 means pages 1 to 3 and page 5.\n4. Press the action button and wait. Large PDFs take time.\n5. When it is ready, press Save to a folder, Add to library, Read it now or Share.\n"
            + "# Rotate pages\nType the pages to turn, or leave the box empty for all pages, then press Rotate right, Rotate upside down or Rotate left.\n# Delete pages\nType the pages to remove, like 2,4-6, then press Delete pages. At least one page must stay.\n# Separate pages\nThis also extracts pages: it keeps only the pages you type.\n# Export text and details\nThis shows the PDF information and its text."};
        if (k.equals("links")) return new String[] {"Link Saver",
            "# What it does\nKeeps web links and notes on your phone.\n"
            + "# Steps\n1. Type or paste a link and a name.\n2. Press Save.\n3. Press a saved link to open it, copy it, share it or delete it.\n4. Deleting asks you to confirm first."};
        if (k.equals("notepad")) return new String[] {"Notepad",
            "# What it does\nKeeps notes in categories on your phone.\n"
            + "# Steps\n1. Press Add category to make a group, then press the category.\n2. Press Add note. Type a title and the note.\n3. Press Save.\n4. In the notes list use search to find a note. Press a note for more actions: open, edit, share, copy and delete.\n5. In an open note, press Listen to hear it read in the reader."};
        if (k.equals("passwords")) return new String[] {"Password Saver",
            "# What it does\nKeeps logins on your phone, locked inside the app. Nothing is sent anywhere.\n"
            + "# Steps\n1. Type a name, User ID and password. Use Show password while typing if you want to check it.\n2. Press Save.\n3. Press a saved login to Copy User ID, Copy password, Edit or Delete.\n4. If you make a mistake while editing, press Cancel edit."};
        if (k.equals("study")) return new String[] {"Study Hub",
            "# What it does\nLooks up a topic and opens it as a document you can read and listen to.\n"
            + "# Steps\n1. Choose the language if needed.\n2. Type the topic in the Topic box.\n3. Press Search Topic.\n4. The topic opens in the reader. Use Next, Previous and Read like in the Document Reader.\n5. Recent searches are listed. Use Clear recent searches to remove them.\nThis feature uses the internet to fetch the topic text. Your searches are not stored by QuickSense anywhere except on your phone."};
        if (k.equals("translator")) return new String[] {"Text Translator",
            "# What it does\nTranslates text between languages on your phone. Language packs are downloaded once, then it works offline.\n"
            + "# Steps\n1. Choose From language and To language. Automatic detect is available.\n2. Type or paste your text.\n3. Press Translate.\n4. Press Speak to hear it, Copy, Share, or Clear to start again."};
        if (k.equals("selfie")) return new String[] {"Selfie",
            "# What it does\nHelps you take a selfie with spoken guidance.\n"
            + "# Steps\n1. Allow the camera if asked.\n2. Hold the phone at arm's length and listen to the guidance.\n3. Press Take picture, or use the timer.\n4. Press Share, or Take another."};
        if (k.equals("units")) return new String[] {"Unit Converter",
            "# What it does\nConverts between units, such as length, weight and temperature.\n"
            + "# Steps\n1. Press the Category button and choose a category.\n2. Choose the From unit and the To unit.\n3. Type the number.\n4. The result is read in the status line. Press Swap to reverse the units.\n# Currency uses the internet\nAll other categories work offline. Currency asks the free Frankfurter service for a reference rate each time, and saves the last rate for that pair. Without internet it uses the last saved rate. Rates are for information only."};
        if (k.equals("scanner")) return new String[] {"Scanner",
            "# What it does\nTakes a picture of a printed page and turns it into text, then reads it aloud.\n"
            + "# Steps\n1. Allow the camera if asked.\n2. Hold the phone over the page and press Scan page.\n3. Wait for the text.\n4. Press Read aloud, Copy, Save to library, or Start over for the next page."};
        if (k.equals("color")) return new String[] {"Color Identifier",
            "# What it does\nTells you the colour the camera is looking at.\n"
            + "# Steps\n1. Allow the camera if asked.\n2. Point the phone at the object, keeping the centre on it.\n3. Press Say color to hear it."};
        if (k.equals("recorder")) return new String[] {"Voice Recorder",
            "# What it does\nRecords sound with the phone microphone, or the sound playing on the phone, and keeps recordings you can play, trim, share and delete.\n"
            + "# Steps\n1. Allow the microphone if asked.\n2. Press Record. On the New recording screen type a title, then choose Format, Quality, Mode and Channel. Settings can keep defaults for them.\n3. Press OK. The recording screen opens.\n4. Press Start. Use Pause, and Stop to finish. While paused you can Play, Rewind 10 seconds, Fast forward 10 seconds or Resume recording.\n5. Press Save recording, check the name and press OK. Or press Discard recording. Pressing Back before saving asks if you want to discard it.\n6. Your recordings are listed. Press More options on one for play, append, trim, rename, save to folder, share and delete.\n"
            + "# Formats\nM4A is small. WAV is full quality and large. MP3 works on every player. If an MP3 cannot be made, the recording is kept and changed to WAV.\n"
            + "# Dual audio\nDual audio needs Android 10 or newer and asks for screen capture permission. Some apps do not allow their sound to be recorded, so that part is silent."};
        if (k.equals("player")) return new String[] {"My Player",
            "# What it does\nPlays audio and video files that are on your phone.\n"
            + "# Steps\n1. Press Audios or Videos. Allow media access if asked.\n2. Press a file to play it.\n3. Use the player buttons to pause, move forward or back, change speed, or open More Options.\n4. Delete asks you to confirm."};
        if (k.equals("reminders")) return new String[] {"Reminders",
            "# What it does\nSounds an alert and speaks a reminder at the time you choose.\n"
            + "# Steps\n1. Allow notifications if asked.\n2. Type what to be reminded about.\n3. Press Choose date, then Choose time.\n4. Press Choose sound if you want a different one.\n5. Press Repeat to choose does not repeat, every day or every week.\n6. Press Add reminder.\n7. To remove a reminder, press it in the list and confirm."};
        if (k.equals("category")) return new String[] {"Categories",
            "# What it does\nA category groups related features. DocSpace has document tools, LensLab has camera and image tools, WordFlow has text tools, SoundBox has recording and playing, and LifeHub has study, reminders, links, passwords and units.\n"
            + "# Steps\n1. Press a feature name to open it.\n2. Press Back to return to the home screen."};
        if (k.equals("qr")) return new String[] {"QR Code Scanner and Generator",
            "# What it does\nScans QR codes with the camera or from a picture, and makes QR codes. Everything happens on your phone. Nothing is uploaded or stored.\n"
            + "# Scanner tab\n1. Open the Scanner tab at the bottom.\n2. Allow the camera if asked, then point at the code. The status line tells you when a code is found.\n3. Or press Choose image to scan a picture.\n4. The result is shown first. Nothing is opened automatically. You can copy or share it.\n5. For a Wi-Fi code, the name and settings are shown. The password is never saved. Press Open Wi-Fi settings to connect yourself.\n"
            + "# Generator tab\n1. Open the Generator tab at the bottom.\n2. Choose Text, Link or Wi-Fi.\n3. Fill in the boxes and press Create code.\n4. Press Copy, Share or Save image."};
        if (k.equals("settings")) return new String[] {"Settings",
            "# What it does\nChanges how QuickSense looks and behaves.\n"
            + "# Steps\n1. Move through the list. Each switch says whether it is on or off.\n2. Use Larger text or Smaller text to change text size.\n3. Page change sound turns the sound on or off. Choose page sound opens a list of sounds. Pick one, press Preview to hear it, then Save.\n4. Volume keys turn pages lets the volume buttons turn pages in the reader.\n5. Back up library and Restore library save and bring back your books.\n6. The usage counts switch is optional and sends only anonymous feature counts.\n7. Check for updates when QuickSense opens is off by default. When on, the app asks GitHub for the latest version once a day. Nothing from your phone is sent. Check for updates now opens the Updates screen: press Download and install, allow installs from QuickSense if Android asks, then confirm in the installer. The file is checked against its SHA-256 code and your signing key first."};
        return new String[] {"QuickSense",
            "# About this app\nQuickSense reads, describes, analyzes and converts documents, and has many tools that work on your phone without internet.\n"
            + "# Moving around\nOn the home screen press Open navigation drawer for the full list, or swipe through the buttons. Every screen has a Back button at the bottom and a Help button after it.\n"
            + "# More options\nHolds Settings, About us and Contact us.\n# Internet\nMost features work offline. The internet is used only for currency rates, Study Hub topics, the optional update check and translation language packs the first time. Anonymous usage counts and crash reports are sent only if you allow them."};
    }
}
