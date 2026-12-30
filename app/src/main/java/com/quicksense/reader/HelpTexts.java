package com.quicksense.reader;

/** Plain, step by step tutorials. Every feature has one. Lines starting with "# " are headings. */
final class HelpTexts {
    private HelpTexts() {}

    static String[] forKey(String cls) {
        if (cls == null) cls = "";
        String k;
        if (cls.startsWith("CategoryActivity") && cls.length() > 16) return get("cat" + cls.substring(16));
        if (cls.equals("DocReaderActivity") || cls.equals("LibraryActivity") || cls.equals("AddToLibraryActivity") || cls.equals("ReaderActivity")) k = "reader";
        else if (cls.equals("ImageDescriberActivity")) k = "image";
        else if (cls.equals("AudioEditorActivity")) k = "audioedit";
        else if (cls.equals("TtaActivity")) k = "tta";
        else if (cls.equals("BackupActivity")) k = "backup";
        else if (cls.equals("ProfileActivity")) k = "profile";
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
        else if (cls.equals("ResizerActivity")) k = "resizer";
        else if (cls.equals("DocHelperActivity") || cls.equals("DocHelperTaskActivity") || cls.equals("DocScanActivity")) k = "dochelper";
        else if (cls.equals("AskActivity")) k = "ask";
        else if (cls.equals("ColorActivity")) k = "color";
        else if (cls.equals("RecorderActivity") || cls.equals("RecorderSettingsActivity") || cls.equals("RecordingsActivity") || cls.equals("RecordScreenActivity") || cls.equals("RecordSetupActivity")) k = "recorder";
        else if (cls.equals("MyPlayerActivity") || cls.equals("MediaBrowseActivity") || cls.equals("PlayerActivity")) k = "player";
        else if (cls.equals("RemindersActivity")) k = "reminders";
        else if (cls.equals("ClockActivity") || cls.equals("AlarmEditActivity") || cls.equals("AlarmToneActivity")) k = "clock";
        else if (cls.equals("CalculatorActivity")) k = "calc";
        else if (cls.equals("DateCalculatorActivity")) k = "datecalc";
        else if (cls.equals("StatusActivity")) k = "status";
        else if (cls.equals("ChecklistActivity")) k = "checklist";
        else if (cls.equals("TimetableActivity")) k = "timetable";
        else if (cls.equals("BillHelperActivity")) k = "bill";
        else if (cls.equals("BrailleActivity")) k = "braille";
        else if (cls.equals("OpenFileActivity")) k = "open";
        else if (cls.equals("ZipBrowseActivity")) k = "zip";
        else if (cls.equals("QrActivity")) k = "qr";
        else if (cls.equals("StudyActivity")) k = "studymode";
        else if (cls.equals("ReadingHistoryActivity")) k = "history";
        else if (cls.equals("RecycleActivity")) k = "recycle";
        else if (cls.equals("StorageActivity")) k = "storage";
        else if (cls.equals("DiagnosticsActivity")) k = "diagnostics";
        else if (cls.equals("UpdateActivity") || cls.equals("SettingsActivity") || cls.equals("PageSoundActivity")) k = "settings";
        else if (cls.equals("CategoryActivity")) k = "category";
        else k = "general";
        return get(k);
    }

    private static String[] get(String k) {
        if (k.equals("studymode")) return new String[] {"Study Mode",
            "# What it does\nKeeps what you save while reading: highlighted paragraphs, notes taken from a page, questions with their answers, and revision lists that gather any of them. Everything stays on your phone.\n"
            + "# Save something\nWhile reading, open More options, press Save to study, then choose highlight, note or question. The item remembers the book, the page and the paragraph.\n"
            + "# Open an item\nPress it, and the book opens at that page. If the book has been deleted, it says so and the saved words stay.\n"
            + "# Revision lists\nPress Revision list to make one. Open an item's More options and press Add to a revision list. Read my revision list reads a whole list out, one item after another, and Stop reading stops it.\n"
            + "# Take it with you\nExport study notes sends everything as text, so you can keep it, print it or send it to someone.\n"
            + "# In a backup\nStudy notes travel in a backup when Study notes and highlights is ticked. A merge adds to what is here; it never replaces it.\n"};
        if (k.equals("history")) return new String[] {"Reading History",
            "# What it does\nLists the books you have read, newest first, with the page you were on.\n"
            + "# Carry on\nPress a book and it opens on that page.\n"
            + "# Remove one\nMore options on a book takes it out of the history. The book and your reading position stay.\n"
            + "# Clear all\nClear history empties the list. The books themselves are not touched.\n"};
        if (k.equals("recycle")) return new String[] {"Recycle Bin",
            "# What it does\nWhen you delete a note, a book, a saved link, a checklist or a recording, it comes here instead of disappearing.\n"
            + "# Put it back\nPress an item, then Restore. It goes back where it came from.\n"
            + "# Delete for good\nPress an item, then Delete for good, or press Empty the bin. That cannot be undone.\n"
            + "# How long it stays\nKeep for sets the number of days, from one day to ninety, or for ever. When the time is up the item is deleted by itself.\n"
            + "# Not in a backup\nThe bin stays on this phone. It is not in a backup, and restoring a backup never empties it.\n"};
        if (k.equals("storage")) return new String[] {"Storage",
            "# What it shows\nHow much room the app is using: the library, cached files, Text to Audio parts, shared files, recording drafts, the recycle bin and the recovery copy, plus how much space is free.\n"
            + "# Clearing cached files\nDeletes temporary copies made while opening documents and files you exported. Your books, notes, links, reminders, recordings and settings are not touched.\n"
            + "# Clearing Text to Audio parts\nDeletes the parts of a conversion. A conversion that stopped will start again from the beginning instead of carrying on. Saved audio files are not touched.\n"
            + "# Clearing the recovery copy\nThat copy is what Restore previous state puts back. Without it the last restore cannot be undone. The question says so before anything is deleted.\n"};
        if (k.equals("diagnostics")) return new String[] {"Diagnostic Report",
            "# What it is\nA short report about the app and the phone, to paste into a message when something goes wrong.\n"
            + "# What it holds\nVersion and build number, Android version, phone model, free and total storage, the speech engine, the app language, how many books are in the library, and the kinds of recent failures.\n"
            + "# What it never holds\nNo documents, no notes, no addresses, no saved passwords, no keys. Failures are kept as a name and a time only.\n"
            + "# Copy it\nPress Copy diagnostic information, then paste it into a message.\n"};
        if (k.equals("cat0")) return new String[] {"DocSpace",
            "# What is in DocSpace\n" + "Document Reader: opens PDF, Word, EPUB and text files and reads them page by page, with speech. It has search, bookmarks and a library.\n" + "Document Analyzer: tells you about a document, such as its size, pages, words and dates.\n" + "Document Converter: changes a document from one format to another, for example Word to PDF.\n" + "Document Creator: makes a new document from text you type or dictate and saves it as a file.\n" + "PDF Tools: merges, splits, rotates and compresses PDF files.\n" + "Image and PDF Resizer: makes a photo or a PDF smaller, down to a size you pick, so it fits a website upload limit.\n" + "Doc Helper: checks if a file has real text or only pictures, lists headings, fills PDF forms and scans pages to one PDF.\n"};
        if (k.equals("cat1")) return new String[] {"LensLab",
            "# What is in LensLab\n" + "Image Describer: tells you what is in a picture. It also reads QR codes.\n" + "Text Reader: reads printed text from the camera or a picture and speaks it.\n" + "Selfie: helps you take a selfie with spoken guidance.\n" + "Scanner: takes photos of printed pages, turns them into text, reads them aloud and saves them to your library.\n" + "Color Identifier: tells you the colour the camera is looking at.\n" + "QR Codes: scans QR codes and makes new ones. Nothing opens by itself.\n" + "To make a photo smaller for upload, use Image and PDF Resizer in DocSpace.\n"};
        if (k.equals("cat2")) return new String[] {"WordFlow",
            "# What is in WordFlow\n" + "Text Tools: cleans up, counts, changes the case of and reads text you paste or type.\n" + "Text Translator: translates text between languages. The language data is on your phone.\n" + "Notepad: keeps your notes, typed or dictated, and reads them back.\n"};
        if (k.equals("cat3")) return new String[] {"SoundBox",
            "# What is in SoundBox\n" + "Voice Recorder: records the microphone, or the sound playing on the phone, and keeps recordings you can play, trim, share and delete.\n" + "My Player: plays the music and audio on your phone, with a simple list and controls.\n"};
        if (k.equals("cat4")) return new String[] {"LifeHub",
            "# What is in LifeHub\n" + "Study Hub: short study topics and notes to read and learn from.\n" + "Reminders: reminders that speak at the time you set.\n" + "Clock: the time, alarms, a timer and a stopwatch.\n" + "Calculator: a simple calculator that speaks the result.\n" + "Date Calculator: finds the days between two dates, or a date some days away.\n" + "Status: shows battery, network and other phone status in one place.\n" + "Checklists: lists you tick off, such as shopping or packing.\n" + "Timetable: your weekly timetable, read out for today.\n" + "Bill Helper: splits a bill between people, with tip.\n" + "Braille: turns text into braille dots and back.\n" + "Link Saver: saves web links so you can find and open them later.\n" + "Password Saver: keeps passwords on your phone behind a lock.\n" + "Unit Converter: converts length, weight, temperature and more. Currency uses the internet.\n"};
        if (k.equals("resizer")) return new String[] {"Image and PDF Resizer",
            "# What it does\nMakes a photo or a PDF smaller so it fits a website upload limit. Your original is never changed. It works without internet.\n"
            + "# Steps\n1. Press Choose file and pick a photo or a PDF.\n2. Press Target size and pick 100 KB to 5 MB, or type your own size in KB.\n3. Press Shrink and wait.\n4. The result says the final size and whether the target was reached.\n5. Name the new file, then Save it to a folder, Add it to the library, Read it, or Share it.\n"
            + "# Limits\nPhotos are scaled down and compressed. PDFs are made smaller by shrinking the pictures inside. A PDF that is mostly text may not get much smaller. If the target cannot be reached, you get the smallest result and are told."};
        if (k.equals("dochelper")) return new String[] {"Doc Helper",
            "# What it does\nFour helpers for documents. All of them work without internet.\n"
            + "# Check a file\nTells you if a PDF, Word, EPUB or text file has real text or only pictures, its title, how many headings it has, and if a PDF has form fields. For a scanned PDF you can make a text copy with text recognition.\n"
            + "# Headings list\nLists the headings of a Word or EPUB file, or the bookmarks of a PDF. Press one to open the document there.\n"
            + "# Fill a form\nReads the fields of a PDF form. Press a field, type your answer, then press Save filled copy.\n"
            + "# Scan to PDF\nTake photos of pages with the camera. They are put in one PDF, and a text copy is made too.\n"
            + "# Honest limits\nText recognition can make mistakes. The scanned PDF has pictures only, with no hidden searchable text. A flat PDF with no real fields, such as a scan, cannot be filled. Only the first 100 pages are read for a text copy."};
        if (k.equals("ask")) return new String[] {"Ask about this document",
            "# What it does\nYou type a question about the document you are reading and get an answer from an AI service.\n"
            + "# Uses the internet\nThe text you choose and your question are sent over the internet to a free AI service. If that one is busy, the same thing is sent to another free AI service instead, so it can pass through more than one of them. Those services may use what is sent to improve their products. This happens on its own when you press Send, and there is no setting to turn it off. Do not use it for private documents.\n"
            + "# Steps\n1. Open a document in the reader.\n2. Press More options, then Ask about this page.\n3. Type your question and press Send. You hear Thinking while it works.\n4. At the top, Select model chooses which model answers. Your last choice is remembered. The answer from that model is shown. Your questions and the answers stay on the screen in order, each with a Copy button.\n"
            + "# Limits\nAnswers can be wrong. Check anything important. It sends the current page only. The AI also uses its general knowledge, and the answer says which parts came from the document. The AI has no internet and may not know. If the model does not answer, you see the reason and a Retry button. The service allows 200 questions a day for this phone, and the line under Select model says how many are used."};
        if (k.equals("reader")) return new String[] {"Document Reader",
            "# What it does\nOpens PDF, Word, EPUB, text and other documents and reads them page by page, with speech if you want it. Everything stays on your phone.\n"
            + "# Open a document\n1. On the home screen, press Document Reader.\n2. Press the button to choose a document from your phone, or open one from your library.\n3. Wait a moment. The book opens on its first page, or on the page where you stopped last time.\n"
            + "# Read\n1. Use Next and Previous to turn pages. If you turned on Volume keys turn pages in Settings, the volume buttons turn pages too.\n2. Press Read to listen. Press it again to pause.\n3. Press the page button to jump to any page number.\n"
            + "# More actions\nThe More options button has search, bookmarks, document information, sleep timer, reading speed and remove from library.\n"
            + "# Moving inside a page\nMore options, then Navigate inside the page. It has Where am I, next and previous sentence, next and previous paragraph, next and previous heading, and Spell this word. Each one says the sentence it lands on, so you always hear where you are.\n"
            + "# Study mode\nMore options, then Save to study: highlight this paragraph, save it as a note, or make a question with an answer from it. Everything you save appears in Study Mode on the home screen, with the book and page it came from.\n"
            + "# Reading history\nReading History on the home screen lists the books you have read, newest first, and puts you back on the page you were on.\n"
            + "# Library\nThe library keeps the books you opened. Open it to sort, rename or remove a book. Removing a book from the library does not delete your original file.\n"
            + "# Locked PDFs\nIf a PDF is locked, the app asks for its password. Type it and press Open. Aadhaar and other government PDFs work this way. The password is not saved.\n"
            + "# If your book does not open\nSome files are damaged. Try another copy of the file.\n"
            + "# Leaving\nPress Back to return. QuickSense remembers your page, and if Android closes the app while you read, the book opens again at the same page next time."};
        if (k.equals("image")) return new String[] {"AI Image Describer",
            "# What it does\nLooks at a picture and describes it in a long, spoken description made by an AI service, then reads it out. It also reads the text in the picture and any QR code.\n"
            + "# Uses the internet\nThe picture is sent over the internet to a free AI service. If that one is busy, the same picture is sent to another free AI service instead, so it can pass through more than one of them. Nothing else on this screen is sent anywhere. Do not use it for private pictures. It is limited to " + AiVision.DAILY_CAP + " pictures a day.\n"
            + "# Steps\n1. Press Choose a photo to send for AI description, or Take a photo to send for AI description. The button says where the photo goes. Allow the camera if asked. The first time you ever use this screen, it says once, in words and aloud, that the photo goes over the internet.\n2. The picture is sent, and the description is read out as soon as it comes. Press Read aloud to hear it again, or to stop it.\n3. Copy description copies it and Share description sends it.\n4. Translate description gives it in the language chosen in Settings, under Translation.\n"
            + "# Read text in picture and Read QR code\nThese two buttons are under the description, and both say on this phone, because they work on your phone and send nothing. Press one and its answer is added below and read out. So there is a way to get something from a picture without sending it anywhere.\n"
            + "# Tips\nHold the phone steady and in good light. A QR code in the picture is read out, and nothing is opened for you.\n"
            + "# If it fails\nThe reason is shown, and Retry appears. If the service is busy it says how long to wait, and Retry counts down."};
        if (k.equals("profile")) return new String[] {"Profile",
            "# What it does\nHolds your name, gender and date of birth. They stay on this phone and go into your own backup.\n"
            + "# Edit profile\nChanges your name, gender and date of birth.\n"
            + "# View your profile\nReads the whole profile out as sentences. There is no sharing."};
        if (k.equals("backup")) return new String[] {"Backup and restore",
            "# What it does\nPuts what QuickSense saves into one file, so you can carry it to another phone: settings, preferences, the library and where you had got to in each book, notes, reminders, saved links, and saved passwords.\n"
            + "# Local backup\nIt asks first, then shows a list of what can go in, all ticked. Untick anything you do not want, press OK, and the phone's own save screen opens. Google Drive, or anything else the phone can save to, shows up there. Nothing is sent anywhere else.\n"
            + "# Encrypt using password\nA tick at the bottom of the same list. With it ticked you choose a password for the file and the whole file is locked with it; you need the same password to restore, and if you lose it the file cannot be opened. With it unticked no password is asked and the file is readable by this app on any phone.\n"
            + "# Saved passwords\nSaved passwords can only travel in a file that is encrypted. If Saved passwords is ticked and Encrypt using password is not, it says so in one sentence and lets you tick Encrypt or untick passwords. Passwords are never left out quietly and never written unlocked.\n"
            + "# Local restore\nIt asks first, then you pick the file. It says what the file holds and what will be replaced, and only then changes anything. Restoring overwrites what is in the file, and that cannot be undone.\n"
            + "# Cloud backup and cloud restore\nStill in the testing phase. Pressing either one says so and points you at Local backup and Local restore, which work now.\n"
            + "# Export all\nThe same file with everything in it and no list to go through.\n"
            + "# Moving to a new phone\nBack up on the old phone to a place both phones can see, such as Google Drive. Install QuickSense on the new phone, open Backup and restore there, and restore that file."};

        if (k.equals("tta")) return new String[] {"Text to Audio",
            "# What it does\nTurns text into an audio file. The phone's own voice works offline, with no account and no key.\n"
            + "# Voice previews\nEvery voice can be heard before you choose it. Sarvam AI voices have a sample built into the app, so their previews cost nothing and send nothing. Gnani AI and ElevenLabs voices are made once, on the first preview, and kept on your phone after that. The phone's own voices are spoken by the speech engine on this phone, so they cost nothing and are the right voice for this device.\n"
            + "# Steps\n1. Type or paste your text in the box, or press Import from a document to bring it in from a PDF, Word, EPUB or text file.\n"
            + "2. The line under the box tells you how many characters there are and roughly how long it will take.\n"
            + "3. Press Choose voice. For the phone voice it asks two things: the speech engine on this phone, then the voice inside that engine. Every voice has Play preview, so you hear it before you choose it. For an online service it lists that service's voices the same way, each with Play preview and then Select voice. A preview on an online service is two or three words and uses a little of the free allowance. Voices in the language of your text come first and are marked; the others are still listed.\n"
            + "4. Press Generate. It says which part it is making. Press Cancel to stop; the parts already made are kept, so Generate carries on from there.\n"
            + "5. When it finishes you can Play, Pause, Stop, Save or Share, or press Generate again.\n"
            + "# More options\nOutput format, speech rate, pitch, file name, and the account for online voices. The phone's voice needs no account.\n"
            + "# Online voices\nChoose voice lists every service. Sarvam AI and Gnani go through the app's own relay, so they need no key and nothing to set up. ElevenLabs needs your own key. Custom endpoint needs an address and a key. Any key you enter is kept on this phone only. Sarvam AI and Gnani list their voices, so Choose voice shows them and marks each service's default.\n"
            + "# Long documents\nLong text is split at paragraphs and sentences and made in order, so a long document takes a while. Keep the screen open while it works."};
        if (k.equals("audioedit")) return new String[] {"Audio Editor",
            "# What it does\nConverts an audio file to another format, keeps only a part of it, or makes it faster or slower. The format of the file is recognised by itself. Everything happens on your phone and nothing is sent anywhere.\n"
            + "# Steps\n1. Press Choose audio file and pick the file.\n2. The screen tells you what the file is, how long it is and its sound settings.\n"
            + "3. Press Convert, Trim or Speed.\n4. When it finishes, press Play to hear the new file, Share to send it, or Save to Downloads to keep it.\n"
            + "# Trim\nType a start time and an end time, as minutes and seconds like 1:20, or as plain seconds. Leave the end empty to keep the rest of the file. Play the part hears it before you save. The file is saved in the same format it came in, so an MP3 stays an MP3; for other formats it is saved as WAV, which loses nothing.\n"
            + "# Speed\nChoose how much faster or slower. The voices stay natural, they do not go high and squeaky. Changing the speed takes about as long as the file itself.\n"
            + "# Limits\nFiles up to 40 minutes. A very large file needs a lot of space on the phone while it is being worked on."};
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
            + "# Record system sound\nThe Record system sound switch is in Recorder settings and is off by default. When it is on, the microphone and the sound playing on the phone are recorded together. It needs Android 10 or newer and asks for screen capture permission. Some apps, and the screen reader voice, may not allow their sound to be recorded. When it is off, echo cancellation is used on the microphone if the phone supports it. Headphones are the only sure way to avoid echo."};
        if (k.equals("player")) return new String[] {"My Player",
            "# What it does\nPlays audio and video files that are on your phone.\n"
            + "# Steps\n1. Press Audios or Videos. Allow media access if asked.\n2. Press a file to play it.\n3. Use the player buttons to pause, move forward or back, change speed, or open More Options.\n4. Delete asks you to confirm.\n"
            + "# Screen off\nAn audio file keeps playing when the screen turns off or you leave the app, and a notification shows what is playing; press it to come back. A video still stops when you leave it. If you would rather sound stopped too, turn off Keep playing when the screen turns off in Settings, under Sound.\n"
            + "# Opening a sound file from another app\nThe list offers My Player and Audio Editor. Tick Remember my preferences and it stops asking for that kind of file; change that in Settings, under General, with Change preference."};
        if (k.equals("reminders")) return new String[] {"Reminders",
            "# What it does\nSounds an alert and speaks a reminder at the time you choose.\n"
            + "# Steps\n1. Allow notifications if asked.\n2. Type what to be reminded about.\n3. Press Choose date, then Choose time.\n4. Press Choose sound if you want a different one.\n5. Press Repeat to choose does not repeat, every day or every week.\n6. Press OK to save it, or Cancel to leave without saving.\n"
            + "# Changing a reminder\nPress a saved reminder in the list. It opens in the form with its title, date, time and repeat filled in, and the heading says Editing. Change what you want, then press OK. Press Cancel to leave it as it was.\n"
            + "# Deleting a reminder\nEach saved reminder has its own Delete button next to it. Press it and confirm."};
        if (k.equals("clock")) return new String[] {"Clock",
            "# What it does\nAlarm, Timer, Stopwatch and World clock. The four tabs are at the bottom. Everything works on your phone with no internet.\n"
            + "# Alarm\n1. On the Alarm tab press Add new alarm.\n2. Press Choose time and set the hour and minutes in the same time window used by Reminders.\n"
            + "3. Press When to repeat and choose Every day, Only today, Choose date, Monday to Friday, Monday to Saturday, or one day of the week.\n"
            + "4. Press the alarm tone button to choose one of 12 tones with Preview, or Choose your own alarm tone to use a sound from your phone.\n"
            + "5. Choose how many times you want to snooze: Off, or 1 to 5 times. Each snooze rings again after 10 minutes.\n"
            + "6. Press OK. The app tells you how long is left until the alarm plays.\n"
            + "Each alarm in the list has Edit, Turn off or Turn on, and Delete.\n"
            + "# When it rings\nThe alarm rings even when the app is closed or the phone restarted. A Stop screen opens, with Snooze while snoozes are left. The alarm stops by itself after 5 minutes.\n"
            + "# Permissions and battery\nAllow notifications if asked. On newer Android versions allow full screen alarms so Stop shows over the lock screen. "
            + "For the most reliable alarms, open app settings, choose Battery, then Unrestricted. Some phones stop apps that run in the background. If you force stop the app, open it once so alarms are set again.\n"
            + "# Timer\nType hours, minutes and seconds, then press Start. Press Pause to stop it and Start to continue. Reset clears it. The time left shows on screen and counts down each second. Touch it to hear the current time left. It rings when it finishes, even if the app is closed.\n"
            + "# Stopwatch\nPress Start, then Stop. Press Lap to record a lap and hear it. Reset clears it. The time shows on screen and counts up each second; touch it to hear the current time. It keeps counting while you use other tabs.\n"
            + "# World clock\nType a city in Search city. Press a city in the list to save it. Saved cities show at the top with their day and time, and how far ahead or behind your own time they are. Press Remove to delete a saved city. It works offline."};
        if (k.equals("calc")) return new String[] {"Calculator",
            "# What it does\nWorks out sums on your phone, with no internet.\n# Steps\nKeypad (the normal mode): press the number keys and Add, Subtract, Multiply, Divide, Point, Open, Close or Percent. Delete removes the last key, Clear empties the sum. Press Equals to hear the answer. The sum is shown above the keys.\n# Text input\nPress Switch to text input, then type a sum, for example 12.5 * (3 + 4), or in words like 20 plus 5 times 2. Press Calculate. Press Switch to keypad to go back.\n# Copy\nPress Copy result to copy the last answer.\n# Signs you can use\nplus, minus, times, divided by, brackets, power (^), percent (%) and mod."};
        if (k.equals("datecalc")) return new String[] {"Date Calculator",
            "# What it does\nCounts days between two dates, or adds days to a date.\n# Steps\n1. Press First date and choose a date. Do the same for Second date.\n2. Press Days between to hear the days, weeks, months and years.\n3. To add or subtract days, type the number of days and press Add days or Subtract days. It uses the first date."};
        if (k.equals("status")) return new String[] {"Status",
            "# What it does\nShows the time, the date, the battery level, whether the phone is charging, and whether you are online, all in one place.\n# Steps\n1. Open Status. The five lines show at once.\n2. Press Refresh to update them, or Say all to hear them in one go."};
        if (k.equals("checklist")) return new String[] {"Checklists",
            "# What it does\nKeeps lists such as shopping or things to pack, and lets you tick items off. Everything stays on your phone.\n# Steps\n1. Type a list name and press Add list.\n2. Type an item and press Add item. Repeat for more.\n3. Press an item to tick it. Press it again to untick.\n4. Press and hold an item to remove it. Remove done items clears all ticked ones. Delete list asks you to confirm.\n5. Press Back to lists to return."};
        if (k.equals("timetable")) return new String[] {"Timetable",
            "# What it does\nA weekly timetable for classes or tasks. You can hear today's schedule in one press. It keeps its data on your phone. It does not ring alarms; use Clock for that.\n# Steps\n1. Type the subject or task.\n2. Press Choose day, then Choose time.\n3. Press Add.\n4. Press Today to hear what is on today.\n5. To remove an entry, press it in the list and confirm."};
        if (k.equals("bill")) return new String[] {"Bill Helper",
            "# What it does\nSplits a bill with a tip, and finds a price after a discount. No internet needed.\n# Steps\n1. Type the bill amount, the tip percent and the number of people, then press Split bill. You hear the tip, the total and what each person pays.\n2. For a discount, type the price and the discount percent, then press Find price."};
        if (k.equals("braille")) return new String[] {"Braille",
            "# What it does\nTurns English text into Braille characters (uncontracted, Grade 1) and tells you the dots of each letter. It is a learning and reference aid.\n# Steps\n1. Type some text.\n2. Press Braille to get the Braille characters. Copy Braille copies them.\n3. Press Dots to hear the dots of each letter and number. Capital letters and numbers add their own sign."};
        if (k.equals("open")) return new String[] {"Choose action",
            "# What it does\nWhen you open a file from another app with QuickSense, you choose what to do with it. Nothing opens until you choose.\n"
            + "# Documents\nPDF, Word, text and EPUB files offer Document Reader, Document Analyzer, Document Converter and Add to library.\n"
            + "# Audio\nAudio files offer My Player. Audio trim and adding to a recording are not available yet.\n"
            + "# Zip files\nA zip file opens in the zip viewer, and a file inside it also shows Choose action."};
        if (k.equals("zip")) return new String[] {"Zip file",
            "# What it does\nShows the folders and files inside a zip file, one folder at a time. Works on your phone with no internet. Hindi and other language names work.\n"
            + "# Steps\n1. Press a folder to see what is inside it.\n2. Press Back to go up one folder. At the top, Back leaves the zip.\n3. Press a file to unpack just that file and choose what to do with it.\n"
            + "# Add books to library\nIn any folder, press Add books to library to add its PDF, Word, text and EPUB books, and those in the folders inside it. Books you already have are skipped.\n"
            + "# Safety\nFiles are unpacked one at a time, not the whole zip. Unsafe names are hidden, and files that are too large or look like a zip bomb are not opened. Password protected zips cannot be opened."};
        if (k.equals("category")) return new String[] {"Categories",
            "# What it does\nA category groups related features. DocSpace has document tools, LensLab has camera and image tools, WordFlow has text tools, SoundBox has recording and playing, and LifeHub has study, reminders, links, passwords and units.\n"
            + "# Steps\n1. Press a feature name to open it.\n2. Press Back to return to the home screen."};
        if (k.equals("qr")) return new String[] {"QR Code Scanner and Generator",
            "# What it does\nScans QR codes with the camera or from a picture, and makes QR codes. Everything happens on your phone. Nothing is uploaded or stored.\n"
            + "# Scanner tab\n1. The Scanner tab opens on its own and the camera starts by itself. Allow the camera the first time if asked. If the camera cannot start, press Try again.\n2. Point the phone at the code. The status line says when a code is found.\n3. Or press Choose image to scan a picture.\n4. The result is read out first. If the code is a web link, a UPI payment code, a phone number or another address, one short question follows: Open, or Not now. Nothing leaves the app until you choose Open, because a code can point anywhere. Open then shows the phone's own list of apps that can take it, so a payment code offers the payment apps and a link offers the browsers, and you pick. Nothing is paid by opening a payment code: the payment app still asks you to confirm. After you come back to QuickSense it starts scanning again by itself.\n5. For a Wi-Fi code, the name and settings are shown. The password is never saved. Press Open Wi-Fi settings to connect yourself.\n"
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
