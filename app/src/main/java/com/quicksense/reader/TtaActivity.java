package com.quicksense.reader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Text to Audio: type or import text, hear it in the phone's own voice, and save it as a file.
 * Everything here works offline; the online services come later and are marked as online.
 */
public class TtaActivity extends Activity {
    private static final int REQ_IMPORT = 81;
    private static final int REQ_VOICE = 82;
    private static final int MAX_CHUNK = 3000;

    private EditText input;
    private TextView count, status, progressText, voiceLine, resultLine;
    private LinearLayout resultBox;
    private Button importBtn, clearBtn, voiceBtn, generate, cancel, playBtn, stopBtn, saveBtn, shareBtn, againBtn, moreBtn;

    private TtaProvider provider;
    private boolean providerReady, running;
    /** Which job is the live one: a cancelled or replaced job may never touch the screen again. */
    private final JobToken job = new JobToken();
    private int jobId;
    private int partTries;
    private boolean waitingRetry;
    private String notReadyMsg;
    private List<String> chunks;
    private File jobDir, outFile;
    private int index;
    private MediaPlayer player;
    private boolean playing;
    private List<TtaVoice> voices;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        AiNotice.ensure(this);
        LinearLayout body = Ui.page(this, "Text to Audio",
                "Type or paste text, or bring it in from a document, then make it into an audio file. "
                        + "The phone's own voice works without internet, without an account and without a key. "
                        + "Text and settings stay while you move around this screen.");

        moreBtn = Ui.bigButton(this, "More options", "More options. Output format, account and help", 0xFF455A64);
        body.addView(moreBtn);
        voiceLine = Ui.text(this, "", 18, true);
        body.addView(voiceLine);
        voiceBtn = Ui.bigButton(this, "Choose voice", "Choose the voice that will speak", 0xFF1E88E5);
        body.addView(voiceBtn);

        input = new EditText(this);
        input.setHint("Type or paste your text here");
        input.setContentDescription("Your text. Type or paste here");
        input.setTextSize(20);
        input.setMinLines(6);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        body.addView(input);

        count = Ui.text(this, "", 16, true);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(count);

        clearBtn = Ui.bigButton(this, "Clear", "Clear the text", 0xFF546E7A);
        body.addView(clearBtn);
        importBtn = Ui.bigButton(this, "Import from a document", "Import the text from a PDF, Word, EPUB or text file", 0xFF00897B);
        body.addView(importBtn);

        generate = Ui.bigButton(this, "Generate", "Make the audio file", 0xFF2E7D32);
        body.addView(generate);
        cancel = Ui.bigButton(this, "Cancel", "Cancel making the audio", 0xFFC62828);
        cancel.setVisibility(View.GONE);
        body.addView(cancel);

        progressText = Ui.text(this, "", 18, true);
        progressText.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(progressText);
        status = Ui.text(this, "Getting the phone's voice ready ...", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        resultBox = new LinearLayout(this);
        resultBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(resultBox);

        resultLine = Ui.text(this, "", 18, true);
        resultBox.addView(resultLine);
        playBtn = Ui.bigButton(this, "Play", "Play the audio", 0xFF00897B);
        stopBtn = Ui.bigButton(this, "Stop", "Stop playing", 0xFF546E7A);
        saveBtn = Ui.bigButton(this, "Save", "Save the audio to a file", 0xFF1E88E5);
        shareBtn = Ui.bigButton(this, "Share", "Share the audio", 0xFF8E24AA);
        againBtn = Ui.bigButton(this, "Generate again", "Make the audio again", 0xFFEF6C00);
        resultBox.addView(playBtn);
        resultBox.addView(stopBtn);
        resultBox.addView(saveBtn);
        resultBox.addView(shareBtn);
        resultBox.addView(againBtn);
        resultBox.setVisibility(View.GONE);

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { showCount(); }
        });

        clearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                input.setText("");
                resultBox.setVisibility(View.GONE);
                status.setText("Cleared.");
                input.announceForAccessibility("Text cleared");
            }
        });
        importBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickDocument(); }
        });
        voiceBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { chooseVoice(); }
        });
        generate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startGenerate(); }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cancelJob(); }
        });
        playBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopPlay(); }
        });
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveOut(); }
        });
        shareBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { shareOut(); }
        });
        againBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startGenerate(); }
        });
        moreBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMore(); }
        });

        if (b != null) {
            String saved = b.getString("text");
            if (saved != null) input.setText(saved);
        }
        showCount();
        showVoiceLine();
        startEngine();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("text", input.getText().toString());
    }

    /** Starts whichever service is chosen. Everything about it comes from its own class. */
    private void startEngine() {
        provider = TtaProviders.byId(this, TtaStore.provider(this));
        providerReady = false;
        voices = null;
        status.setText("Getting " + provider.name() + " ready ...");
        provider.prepare(this, new TtaProvider.Ready() {
            @Override public void onReady(boolean ok, String message) {
                providerReady = ok;
                notReadyMsg = message;
                voices = null;
                if (waitingRetry) {
                    waitingRetry = false;
                    if (ok) { nextChunk(); return; }
                    stopJob(message == null ? "The voice service could not start again." : message);
                    return;
                }
                status.setText(ok ? "Ready. Press Generate when your text is in." : message);
                showVoiceLine();
            }
        });
    }

    private void showCount() {
        int n = input.getText().length();
        int minutes = (int) Math.max(1, Math.round(n / 900.0));
        count.setText(n == 0 ? "No text yet." : n + " characters, about " + minutes + (minutes == 1 ? " minute" : " minutes") + " of speech.");
    }

    /** A short name for an engine package, so the line reads like words and not a package name. */
    private static String engineLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "the phone's default engine";
        if ("com.google.android.tts".equals(pkg)) return "Google TTS";
        int dot = pkg.lastIndexOf('.');
        return dot >= 0 && dot + 1 < pkg.length() ? pkg.substring(dot + 1) : pkg;
    }

    private void showVoiceLine() {
        if (provider == null) provider = TtaProviders.byId(this, TtaStore.provider(this));
        String vid = TtaStore.voice(this, provider.id());
        String label = "default voice";
        if (TtaStore.PROVIDER_PHONE.equals(provider.id())) {
            // The offline voice: the engine, then the voice inside that engine.
            String pkg = TtaStore.engine(this);
            String ev = TtaStore.engineVoice(this, pkg);
            label = (ev.isEmpty() ? "the engine's own default" : ev) + ", engine " + engineLabel(pkg);
        } else if (voices != null) {
            for (TtaVoice v : voices) if (v.id.equals(vid)) label = v.label;
        }
        voiceLine.setText("Service: " + provider.describe() + ". Voice: " + label + ". Rate "
                + Math.round(TtaStore.rate(this) * 100) + " percent, pitch " + Math.round(TtaStore.pitch(this) * 100) + " percent.");
    }

    // ---------- voice ----------

    /** First the service, then the voice. The service list is whatever TtaProviders offers. */
    private void chooseVoice() {
        final List<TtaProvider> all = TtaProviders.all(this);
        String[] labels = new String[all.size()];
        int checked = 0;
        String cur = TtaStore.provider(this);
        for (int i = 0; i < all.size(); i++) {
            labels[i] = all.get(i).describe();
            if (all.get(i).id().equals(cur)) checked = i;
        }
        new AlertDialog.Builder(this).setTitle("Choose service").setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                d.dismiss();
                TtaStore.setProvider(TtaActivity.this, all.get(which).id());
                startEngine();
                chooseVoiceOf(all.get(which));
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void chooseVoiceOf(final TtaProvider p) {
        Class<?> screen = p.pickerActivity();
        if (screen != null) {
            // The voices screen, with a preview for each one. The offline voice adds the engine step.
            Intent pick = new Intent(this, screen);
            pick.putExtra("provider", p.id());
            pick.putExtra("lang", TtaLang.of(input.getText().toString()));
            startActivityForResult(pick, REQ_VOICE);
            return;
        }
        status.setText("Getting the voices from " + p.name() + " ...");
        new Thread(new Runnable() {
            @Override public void run() {
                final List<TtaVoice> list = p.voices(TtaActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() { showVoiceDialog(p, list); }
                });
            }
        }).start();
    }

    private void showVoiceDialog(final TtaProvider p, final List<TtaVoice> list) {
        if (list == null || list.isEmpty()) {
            String msg = p.emptyVoiceMessage();
            status.setText(msg);
            status.announceForAccessibility(msg);
            return;
        }
        String[] labels = new String[list.size() + 1];
        labels[0] = "Default voice";
        int checked = 0;
        String cur = TtaStore.voice(this, p.id());
        for (int i = 0; i < list.size(); i++) {
            labels[i + 1] = list.get(i).describe();
            if (list.get(i).id.equals(cur)) checked = i + 1;
        }
        AlertDialog.Builder voiceBox = new AlertDialog.Builder(this);
        voiceBox.setTitle("Choose voice");
        if (p.note() != null && !p.note().isEmpty()) voiceBox.setMessage(p.note());
        voiceBox.setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                d.dismiss();
                if (which == 0) TtaStore.setVoice(TtaActivity.this, p.id(), "");
                else TtaStore.setVoice(TtaActivity.this, p.id(), list.get(which - 1).id);
                startEngine();
                String msg = which == 0 ? "Default voice chosen." : (list.get(which - 1).label + " chosen.");
                status.setText(msg);
                status.announceForAccessibility("Voice chosen");
            }
        }).setNegativeButton("Cancel", null).show();
    }

    // ---------- import ----------

    private void pickDocument() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE) {
            if (res == RESULT_OK) {
                startEngine();
                String msg = "Voice chosen.";
                status.setText(msg);
                status.announceForAccessibility(msg);
            }
            return;
        }
        if (req != REQ_IMPORT || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        String name = "";
        try {
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                int ix = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (c.moveToFirst() && ix >= 0) name = c.getString(ix);
                c.close();
            }
        } catch (Throwable ignored) { }
        final String nm = name;
        status.setText("Reading the document ...");
        new Thread(new Runnable() {
            @Override public void run() {
                String text = null;
                String problem = null;
                File tmp = null;
                try {
                    tmp = new File(getCacheDir(), "tta-import" + extOf(nm));
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in == null) throw new Exception("cannot open");
                    OutputStream os = new FileOutputStream(tmp);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    in.close();
                    os.close();
                    text = extractText(tmp, nm);
                    if (text == null || text.trim().isEmpty()) problem = "That document had no text in it that I can read.";
                } catch (Throwable e) {
                    problem = "That document could not be read. Try a PDF, Word, EPUB or text file.";
                } finally {
                    if (tmp != null) tmp.delete();
                }
                final String t = text;
                final String p = problem;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (p != null) { status.setText(p); status.announceForAccessibility(p); return; }
                        input.setText(t);
                        input.setSelection(input.getText().length());
                        showCount();
                        String msg = "Imported " + t.length() + " characters.";
                        status.setText(msg);
                        status.announceForAccessibility(msg);
                    }
                });
            }
        }).start();
    }

    private static String extOf(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot).toLowerCase(java.util.Locale.US) : "";
    }

    /** The same parsers the reader already uses, so a document reads the same here as there. */
    private String extractText(File f, String name) throws Exception {
        String ext = extOf(name);
        if (".txt".equals(ext) || ".md".equals(ext) || ext.isEmpty()) {
            FileInputStream in = new FileInputStream(f);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return DocParsers.decodeText(bo.toByteArray());
        }
        if (".docx".equals(ext)) return join(DocParsers.docxBlocks(f));
        if (".epub".equals(ext)) return join(DocParsers.epubBlocks(f));
        if (".pdf".equals(ext)) {
            PdfDoc doc = new PdfDoc(f);
            StringBuilder sb = new StringBuilder();
            try {
                int pages = doc.pageCount();
                for (int i = 0; i < pages; i++) {
                    DocumentHandle.PageContent pc = doc.load(i);
                    if (pc != null && pc.plain != null) sb.append(pc.plain).append("\n\n");
                }
            } finally {
                try { doc.close(); } catch (Throwable ignored) { }
            }
            return sb.toString();
        }
        throw new Exception("unknown type");
    }

    private static String join(List<String> blocks) {
        if (blocks == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String b : blocks) {
            String s = b == null ? "" : b.replaceAll("<[^>]+>", " ").trim();
            if (s.isEmpty()) continue;
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(s);
        }
        return sb.toString();
    }

    // ---------- generate ----------

    private void startGenerate() {
        if (running) return;
        final String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            String msg = "Type or paste some text first, or import a document.";
            status.setText(msg);
            status.announceForAccessibility(msg);
            return;
        }
        if (!providerReady) {
            String msg = notReadyMsg != null && notReadyMsg.length() > 0
                    ? notReadyMsg
                    : "The voice service is still getting ready. Wait a moment and press Generate again.";
            status.setText(msg);
            status.announceForAccessibility(msg);
            return;
        }
        stopPlay();
        chunks = TtaSplit.split(text, provider.maxChunkChars() > 0 ? provider.maxChunkChars() : MAX_CHUNK);
        if (chunks.isEmpty()) {
            status.setText("There is no text to read.");
            return;
        }
        jobDir = new File(getCacheDir(), "tta/" + jobKey(text));
        if (!jobDir.exists()) jobDir.mkdirs();
        index = 0;
        running = true;
        jobId = job.start();
        partTries = 0;
        waitingRetry = false;
        outFile = null;
        resultBox.setVisibility(View.GONE);
        generate.setEnabled(false);
        cancel.setVisibility(View.VISIBLE);
        String msg = chunks.size() == 1 ? "Making the audio ..." : "Making the audio in " + chunks.size() + " parts ...";
        status.setText(msg);
        progressText.setText(msg);
        status.announceForAccessibility(msg);
        nextChunk();
    }

    private String jobKey(String text) {
        // The part size is part of the key, so parts made by an older split are never reused.
        TtaProvider p = TtaProviders.byId(this, TtaStore.provider(this));
        String all = TtaStore.provider(this) + "|" + TtaStore.voice(this, TtaStore.provider(this)) + "|" + TtaStore.rate(this)
                + "|" + TtaStore.pitch(this) + "|" + (p == null ? 0 : p.maxChunkChars()) + "|" + text;
        return Integer.toHexString(all.hashCode());
    }

    private File chunkFile(int i) {
        return new File(jobDir, "part-" + i + ".audio");
    }

    /**
     * A part counts as finished only if it is real audio. A half-written file from a part that died
     * used to be picked up as done just because it was big enough, and that put silence in the join.
     */
    private boolean partIsGood(File f) {
        if (f == null || !f.exists() || f.length() < 500) return false;
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            ex.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < ex.getTrackCount(); i++) {
                android.media.MediaFormat fm = ex.getTrackFormat(i);
                String m = fm == null ? null : fm.getString(android.media.MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) return true;
            }
            return false;
        } catch (Throwable e) {
            return false;
        } finally {
            try { ex.release(); } catch (Throwable ignored) { }
        }
    }

    private void stopJob(String msg) {
        running = false;
        waitingRetry = false;
        generate.setEnabled(true);
        cancel.setVisibility(View.GONE);
        status.setText(msg);
        status.announceForAccessibility(msg);
    }

    private void nextChunk() {
        if (!running || job.over(jobId)) return;
        // Parts already made are kept, so a job that was interrupted carries on from there.
        while (index < chunks.size()) {
            File f = chunkFile(index);
            if (partIsGood(f)) { index++; continue; }
            if (f.exists()) f.delete();
            break;
        }
        if (index >= chunks.size()) { merge(); return; }
        final int shown = index + 1;
        final int chars = chunks.get(index).length();
        progress("Part " + shown + " of " + chunks.size() + ", " + chars + " characters, " + ((index * 100) / chunks.size()) + " percent.");
        provider.synthesize(this, TtaStore.voice(this, provider.id()), TtaStore.rate(this), TtaStore.pitch(this),
                chunks.get(index), chunkFile(index), new TtaProvider.Done() {
            @Override public void onDone(File file, String error) {
                if (!running || job.over(jobId)) return;
                if (error != null) {
                    // A half-written part is deleted, never left to be mistaken for a finished one.
                    File bad = chunkFile(index);
                    if (bad.exists()) bad.delete();
                    partTries++;
                    if (partTries < 2) {
                        progress("Part " + shown + " of " + chunks.size() + " did not finish. Trying once more.");
                        waitingRetry = true;
                        // A fresh engine for the second try: a wedged one stays wedged.
                        if (provider != null) provider.shutdown();
                        startEngine();
                        return;
                    }
                    partTries = 0;
                    stopJob("Part " + shown + " of " + chunks.size() + ", " + chars + " characters, failed. "
                            + error + " The parts already made are kept. Press Generate to try again.");
                    return;
                }
                partTries = 0;
                index++;
                nextChunk();
            }
        });
    }

    private static void cleanup(List<File> wavs, File joined) {
        if (wavs != null) for (File w : wavs) { try { w.delete(); } catch (Throwable ignored) { } }
        if (joined != null) { try { joined.delete(); } catch (Throwable ignored) { } }
    }

    private void merge() {
        progress("All parts made. Joining them ...");
        final String fmt = TtaStore.format(this);
        final File out = new File(shareDir(), baseName() + "." + fmt);
        final List<String> parts = chunks;
        final File dir = jobDir;
        final int myJob = jobId;
        new Thread(new Runnable() {
            @Override public void run() {
                String problem = null;
                List<File> wavs = new ArrayList<File>();
                File joined = null;
                try {
                    int rate = 0, ch = 0;
                    for (int i = 0; i < parts.size(); i++) {
                        // Cancel is checked at every step: joining and encoding take a while, and a
                        // cancelled job must not keep working, publish a file or say it is done.
                        if (job.over(myJob)) { cleanup(wavs, null); return; }
                        File src = chunkFile(i);
                        if (!src.exists()) throw new Exception("part " + (i + 1) + " is missing");
                        AudioIn a = AudioIn.open(TtaActivity.this, Uri.fromFile(src), src.getName());
                        File w = new File(dir, "w" + i + ".wav");
                        a.decodeToWav(w, null);
                        if (rate == 0) { rate = a.rate; ch = a.channels; }
                        wavs.add(w);
                        progress("Joining part " + (i + 1) + " of " + parts.size() + " ...");
                    }
                    if (job.over(myJob)) { cleanup(wavs, null); return; }
                    joined = new File(dir, "joined.wav");
                    WavUtil.writeWav(wavs, rate, ch, joined);
                    progress("Writing the " + fmt.toUpperCase(java.util.Locale.US) + " file ...");
                    if (job.over(myJob)) { cleanup(wavs, joined); return; }
                    WavOps.encode(joined, rate, ch, fmt, out, null);
                    cleanup(wavs, joined);
                    if (job.over(myJob)) {
                        // Cancelled while the last step was running: the half-made file is removed.
                        out.delete();
                        return;
                    }
                } catch (Throwable e) {
                    cleanup(wavs, joined);
                    problem = "The parts could not be joined: " + e.getClass().getSimpleName() + ". The finished parts are kept, so Generate can try again.";
                }
                final String p = problem;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (job.over(myJob)) return;
                        running = false;
                        generate.setEnabled(true);
                        cancel.setVisibility(View.GONE);
                        if (p != null) {
                            status.setText(p);
                            status.announceForAccessibility(p);
                            return;
                        }
                        outFile = out;
                        showResult();
                    }
                });
            }
        }).start();
    }

    private void cancelJob() {
        if (!running) return;
        job.cancel();
        running = false;
        if (provider != null) provider.stop();
        generate.setEnabled(true);
        cancel.setVisibility(View.GONE);
        String msg = "Cancelled. The parts already made are kept, so Generate carries on from there.";
        status.setText(msg);
        progressText.setText("");
        status.announceForAccessibility(msg);
    }

    private String baseName() {
        String custom = TtaStore.fileName(this);
        if (!custom.isEmpty()) return custom;
        String text = input.getText().toString().trim();
        String first = text.length() > 40 ? text.substring(0, 40) : text;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < first.length(); i++) {
            char c = first.charAt(i);
            sb.append(Character.isLetterOrDigit(c) ? c : '_');
        }
        String s = sb.toString().replaceAll("_+", "_");
        if (s.length() > 40) s = s.substring(0, 40);
        s = s.replaceAll("^_+|_+$", "");
        return s.isEmpty() ? "text-to-audio" : s;
    }

    // ---------- result ----------

    private void showResult() {
        long ms = durationMs(outFile);
        String size = sizeText(outFile.length());
        String msg = "Done. " + outFile.getName() + ", " + size + (ms > 0 ? ", " + RecTools.clock(ms) + " long" : "") + ".";
        resultLine.setText(msg);
        status.setText(msg);
        status.announceForAccessibility(msg);
        resultBox.setVisibility(View.VISIBLE);
        progressText.setText("");
    }

    private long durationMs(File f) {
        try {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            r.setDataSource(f.getAbsolutePath());
            String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            r.release();
            return d == null ? 0 : Long.parseLong(d);
        } catch (Throwable e) {
            return 0;
        }
    }

    private static String sizeText(long b) {
        if (b < 1024) return b + " bytes";
        if (b < 1024 * 1024) return Math.round(b / 1024.0) + " kilobytes";
        return String.format(java.util.Locale.US, "%.1f megabytes", b / 1048576.0);
    }

    private void togglePlay() {
        if (outFile == null || !outFile.exists()) return;
        if (player != null && playing) {
            player.pause();
            playing = false;
            playBtn.setText("Play");
            playBtn.setContentDescription("Play the audio");
            status.setText("Paused.");
            return;
        }
        if (player != null && !playing) {
            player.start();
            playing = true;
            playBtn.setText("Pause");
            playBtn.setContentDescription("Pause the audio");
            status.setText("Playing.");
            return;
        }
        try {
            player = new MediaPlayer();
            player.setDataSource(outFile.getAbsolutePath());
            player.prepare();
            player.start();
            playing = true;
            playBtn.setText("Pause");
            playBtn.setContentDescription("Pause the audio");
            status.setText("Playing " + outFile.getName() + ".");
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { stopPlay(); status.setText("Finished playing."); }
            });
        } catch (Throwable e) {
            status.setText("Android could not play this file.");
        }
    }

    private void stopPlay() {
        if (player != null) {
            try { player.stop(); } catch (Throwable ignored) { }
            try { player.release(); } catch (Throwable ignored) { }
            player = null;
        }
        playing = false;
        if (playBtn != null) {
            playBtn.setText("Play");
            playBtn.setContentDescription("Play the audio");
        }
    }

    private void saveOut() {
        if (outFile == null || !outFile.exists()) return;
        String mime = mimeFor(extOf(outFile.getName()));
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, outFile.getName());
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/QuickSense");
                Uri u = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                if (u != null) {
                    OutputStream os = getContentResolver().openOutputStream(u);
                    InputStream in = new FileInputStream(outFile);
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    in.close();
                    os.close();
                    String msg = "Saved in your Music folder, in the QuickSense folder.";
                    status.setText(msg);
                    status.announceForAccessibility(msg);
                    return;
                }
            }
            File dir = getExternalFilesDir(Environment.DIRECTORY_MUSIC);
            if (dir == null) dir = getFilesDir();
            File to = new File(dir, outFile.getName());
            WavOps.copy(outFile, to);
            status.setText("Saved as " + to.getAbsolutePath());
        } catch (Throwable e) {
            status.setText("Could not save the file. Use Share to keep it.");
        }
    }

    private void shareOut() {
        if (outFile == null || !outFile.exists()) return;
        try {
            Uri u = FileProvider.getUriForFile(this, "com.quicksense.reader.fileprovider", outFile);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(mimeFor(extOf(outFile.getName())));
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share " + outFile.getName()));
        } catch (Throwable e) {
            status.setText("Could not share the file.");
        }
    }

    private static String mimeFor(String ext) {
        if (".wav".equals(ext)) return "audio/wav";
        if (".mp3".equals(ext)) return "audio/mpeg";
        return "audio/mp4";
    }

    private File shareDir() {
        File d = new File(getCacheDir(), "share");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    // ---------- more options ----------

    private void showMore() {
        final String[] items = {
                "Output format: " + TtaStore.formatName(TtaStore.format(this)) + ". Press to change",
                "Speech rate: " + Math.round(TtaStore.rate(this) * 100) + " percent. Press to change",
                "Pitch: " + Math.round(TtaStore.pitch(this) * 100) + " percent. Press to change",
                "File name: " + (TtaStore.fileName(this).isEmpty() ? "made from the first words" : TtaStore.fileName(this)) + ". Press to change",
                "Account and key for online voices: " + accountState(),
                "Help"};
        new AlertDialog.Builder(this).setTitle("More options").setItems(items, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                if (w == 0) pickFormat();
                else if (w == 1) pickRate();
                else if (w == 2) pickPitch();
                else if (w == 3) pickFileName();
                else if (w == 4) accountInfo();
                else startActivity(new Intent(TtaActivity.this, HelpActivity.class));
            }
        }).setNegativeButton("Close", null).show();
    }

    private void pickFormat() {
        final String[] exts = {"m4a", "wav", "mp3"};
        String[] labels = new String[exts.length];
        for (int i = 0; i < exts.length; i++) labels[i] = TtaStore.formatName(exts[i]);
        int checked = 0;
        for (int i = 0; i < exts.length; i++) if (exts[i].equals(TtaStore.format(this))) checked = i;
        new AlertDialog.Builder(this).setTitle("Output format").setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                TtaStore.setFormat(TtaActivity.this, exts[which]);
                d.dismiss();
                status.setText("Output format: " + TtaStore.formatName(exts[which]) + ".");
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickRate() {
        final float[] vals = {0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        String[] labels = new String[vals.length];
        for (int i = 0; i < vals.length; i++) labels[i] = Math.round(vals[i] * 100) + " percent" + (vals[i] == 1.0f ? ", normal" : "");
        new AlertDialog.Builder(this).setTitle("Speech rate").setItems(labels, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                TtaStore.setRate(TtaActivity.this, vals[which]);
                showVoiceLine();
                startEngine();
                status.setText("Speech rate " + Math.round(vals[which] * 100) + " percent.");
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickPitch() {
        final float[] vals = {0.8f, 1.0f, 1.2f};
        String[] labels = {"Lower, 80 percent", "Normal, 100 percent", "Higher, 120 percent"};
        new AlertDialog.Builder(this).setTitle("Pitch").setItems(labels, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int which) {
                TtaStore.setPitch(TtaActivity.this, vals[which]);
                showVoiceLine();
                startEngine();
                status.setText("Pitch " + Math.round(vals[which] * 100) + " percent.");
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickFileName() {
        final EditText e = new EditText(this);
        e.setText(TtaStore.fileName(this));
        e.setHint("Leave empty to use the first words");
        e.setContentDescription("File name");
        e.setTextSize(20);
        new AlertDialog.Builder(this).setTitle("File name").setView(e)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        TtaStore.setFileName(TtaActivity.this, e.getText().toString().trim());
                        status.setText("File name saved.");
                    }
                }).setNegativeButton("Cancel", null).show();
    }

    private void accountInfo() {
        final List<String> labels = new ArrayList<String>();
        final List<String> fields = new ArrayList<String>();
        final List<String> hints = new ArrayList<String>();
        final List<Boolean> secret = new ArrayList<Boolean>();

        labels.add("ElevenLabs key: " + TtaKeys.describe(this, TtaKeys.ELEVEN_KEY) + ". Press to change");
        fields.add(TtaKeys.ELEVEN_KEY);
        hints.add("Paste your ElevenLabs key. It is stored on this phone only.");
        secret.add(Boolean.TRUE);

        labels.add("Custom endpoint address: " + TtaKeys.describe(this, TtaKeys.CUSTOM_URL) + ". Press to change");
        fields.add(TtaKeys.CUSTOM_URL);
        hints.add("The full address that takes the text, for example https://example.com/speak");
        secret.add(Boolean.FALSE);

        labels.add("Custom endpoint key: " + TtaKeys.describe(this, TtaKeys.CUSTOM_KEY) + ". Press to change");
        fields.add(TtaKeys.CUSTOM_KEY);
        hints.add("The key for that address. It is sent as Authorization Bearer. Stored on this phone only.");
        secret.add(Boolean.TRUE);

        labels.add("Custom endpoint voice name: " + TtaKeys.describe(this, TtaKeys.CUSTOM_VOICE) + ". Press to change");
        fields.add(TtaKeys.CUSTOM_VOICE);
        hints.add("Optional. The voice or model name your service expects.");
        secret.add(Boolean.FALSE);

        // Any service that has no voice list and takes a typed voice name gets its own row here,
        // built from the provider itself. Nothing to change when another one is added.
        for (TtaProvider p : TtaProviders.all(this)) {
            String f = p.voiceFieldKey();
            if (f == null || fields.contains(f)) continue;
            labels.add(p.name() + " voice name: " + TtaKeys.describe(this, f) + ". Press to change");
            fields.add(f);
            hints.add("Optional. The voice name " + p.name() + " expects. Empty means the service's own default voice.");
            secret.add(Boolean.FALSE);
        }

        labels.add("Remove all keys and voice names");
        fields.add("");
        hints.add("");
        secret.add(Boolean.FALSE);

        new AlertDialog.Builder(this).setTitle("Account and key")
                .setItems(labels.toArray(new String[labels.size()]), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int w) {
                String field = fields.get(w);
                if (field.isEmpty()) {
                    TtaKeys.removeAll(TtaActivity.this);
                    startEngine();
                    status.setText("All keys and voice names removed from this phone.");
                    return;
                }
                String title = labels.get(w);
                int cut = title.indexOf(':');
                if (cut > 0) title = title.substring(0, cut);
                askValue(title, field, hints.get(w), secret.get(w).booleanValue());
            }
        }).setNegativeButton("Close", null).show();
    }

    private void askValue(String title, final String field, String hint, boolean secret) {
        final EditText e = new EditText(this);
        e.setHint(hint);
        e.setContentDescription(title);
        e.setTextSize(20);
        if (!secret) e.setText(TtaKeys.get(this, field));
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setMessage(hint)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        TtaKeys.set(TtaActivity.this, field, e.getText().toString());
                        startEngine();
                        String msg = TtaKeys.has(TtaActivity.this, field) ? "Saved on this phone only." : "Cleared.";
                        status.setText(msg);
                        status.announceForAccessibility(msg);
                    }
                })
                .setNegativeButton("Cancel", null).show();
    }

    private String accountState() {
        int n = 0;
        if (TtaKeys.has(this, TtaKeys.ELEVEN_KEY)) n++;
        if (TtaKeys.has(this, TtaKeys.CUSTOM_URL)) n++;
        return n == 0 ? "nothing set" : n + (n == 1 ? " service set" : " services set");
    }

    private void progress(final String msg) {
        if (job.isCancelled()) return;
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (job.isCancelled()) return;   // the Cancelled sentence stays on screen
                progressText.setText(msg);
                status.setText(msg);
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlay();
        if (provider != null) provider.shutdown();
    }
}
