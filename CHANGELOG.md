# Changelog

Every version, newest first. The version code in brackets is the build number Android uses to tell
one install from the next.

## 2.5.5 (58)

This release is about trusting the app with your work: your information is protected when it is
backed up and restored, and the everyday reading is easier to move around in.

### Your information
- **Saved passwords are now really in your backup.** Before this, the backup said it had them and
  carried none. They now travel inside the encrypted backup only, and they are locked again with the
  new phone's own key when the backup is restored. A backup is never written with saved passwords
  unless it is locked with a password you chose.
- **Deleting a saved password can no longer wipe the rest.** If the saved details could not be
  opened, the app now says so and changes nothing, instead of saving an empty list over them.
- **Merge keeps what is on your phone.** Merging a backup used to replace your saved links, reminders,
  checklists, timetable and settings with the backup's copy. Now it adds only what you do not already
  have, and keeps everything that is here. Books already in your library are not replaced either.
- **A restore cannot start without its undo.** The app keeps a copy of what the phone held before a
  restore, and now checks that the copy is whole before anything is changed. If it cannot be made, the
  restore stops and says so.
- **Restore previous state.** A new entry in Backup and restore puts back what the phone held before
  the last restore. That copy also holds your saved passwords, so the undo covers them too.
- **Newer notes are never replaced by an older backup.** When a note is in both places, the one
  written later is kept.
- **Honest counts and honest announcements.** A backup now says how many reminders, links and saved
  passwords it really holds, and a restore says only what it restored. If some settings could not be
  restored, it says that too.
- **Restored alarms ring.** Restored alarms and reminders are set with the phone again straight away,
  instead of waiting for a restart.

### Reading
- **Two quick swipes turn two pages.** The wait between page changes is much shorter, so a second
  swipe is no longer swallowed.
- **Moving inside a page.** In the reader's More options there is now Navigate inside the page: next
  and previous sentence, next and previous paragraph, next and previous heading, spell this word, and
  Where am I, which says the page, the percentage through the book, the paragraph number and the
  sentence you are on. Heading jumps work in documents that carry headings; a PDF or a plain text file
  has none, and the app says so.
- **Reading History.** A new screen lists the books you have read, newest first, and puts you back on
  the page you stopped on.
- **Read Aloud no longer gets stuck.** If the phone's speech engine refuses part of a page, the app
  says where it stopped and keeps the place, instead of showing that it is still reading.

### Study
- **Study Mode.** While reading, save the paragraph you are on as a highlight, as a note, or as a
  question with an answer. Highlights are marked where they sit on the page. Every item remembers its
  book and page, so pressing it opens the book there.
- **Revision lists.** Gather any items into a named list and have the whole list read out.
- **Export.** Everything you saved can be sent as text, to keep, print or share.
- Study notes travel in a backup when Study notes and highlights is ticked.

### Fixed after the second review
- **Moving something to the recycle bin is reversible.** If the bin cannot record an item, the item stays where it was and the app says so, instead of disappearing from the library or the notes.
- **Removing a book from inside the reader** now goes to the bin like the Library screen, instead of being deleted.
- **Putting a book back never overwrites another book.** If a book with the same identity is already there, the restore is refused and nothing is changed.
- **An unreadable bin index is kept**, not written over, and Empty reports only what it really deleted.
- **Restoring a backup that came from an empty phone** now clears the notes and links that were added since, instead of leaving them behind.
- **Restoring the previous state** never puts an older saved-password file over the current one when merging, and the copy is fully checked before it replaces the last good one.
- **Revision lists** report a failed save instead of claiming success, and keep the newest list name through merges.
- **Hindi words** are picked up whole by the reading cursor, and sentence navigation no longer stops inside a decimal number.
- **Emoji are never split in half** when long text is divided for reading or for audio, and short sentences count in the document statistics.

### Everyday
- **Recycle Bin.** A deleted note, book, saved link, checklist or recording now goes to the bin
  instead of disappearing. Put it back, delete it for good, or empty the bin. You choose how long
  items are kept: one day to ninety days, or for ever. The bin stays on the phone and is not part of a
  backup.
- **Storage.** How much room the library, cached files, Text to Audio parts, shared files, recording
  drafts, the bin and the recovery copy are using, plus how much space is free. The two clears that
  destroy something real say so in the question first.
- **Hindi interface, first stage.** A language choice in Settings: System default, English or Hindi.
  About 170 of the app's own words change with it, covering screen titles, buttons and the newest
  screens. The rest of the interface is still English.
- **Diagnostic Report.** A short report you can copy and send when something goes wrong: version,
  build number, Android version, phone model, storage, speech engine, app language, and the kinds of
  recent failures. It never includes documents, notes, addresses, saved passwords or keys.
- **Text to Audio** no longer shows a finished file after you press Cancel, and no longer says Done
  for a conversion you cancelled.
- **Large backups** are checked without holding whole books in memory, so a big library no longer
  risks running out of memory during a restore.

## 2.5.4 (56)

- One swipe turns one page, and pages scroll like a web page and follow the cursor.
- An update notice when a newer version is published.
- Reminders can be edited, and deleted with a confirmation.
- QR codes: link, UPI, phone number and other safe codes go to the phone's own app chooser, with one
  question first. Camera failures offer Try again.

## 2.5.3 (55)

- Reading and playback fixes.
- Text to Audio improvements.

## 2.5.2

- Backup and restore to a file or your own Google Drive.
- The AI picture describer reworked.
- Profile, and the optional Google account.
- Stability fixes.
