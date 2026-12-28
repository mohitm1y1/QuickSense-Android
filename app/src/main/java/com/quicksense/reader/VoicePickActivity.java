package com.quicksense.reader;

import android.app.Activity;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The voices of one online service, each with Play preview before Select voice. Voices in the
 * language of the text he entered come first and are marked; voices in other languages are still
 * listed, never hidden, so a mixed document can still be spoken.
 *
 * A preview is a real request to the service, so it is two or three words and the screen says that
 * it uses a little of the allowance.
 */
public class VoicePickActivity extends Activity {
    static final String EXTRA_PROVIDER = "provider";
    static final String EXTRA_LANG = "lang";

    private LinearLayout body;
    private TextView status;
    private String providerId;
    private String wanted = "en";
    private TtaProvider provider;
    private MediaPlayer player;
    private File previewFile;
    private boolean loading;

    @Override
    protected void onCreate(Bundle b) {
        AppSettings.applyTheme(this);
        super.onCreate(b);
        providerId = getIntent() == null ? "" : getIntent().getStringExtra(EXTRA_PROVIDER);
        String l = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_LANG);
        if (l != null && !l.isEmpty()) wanted = l;
        provider = TtaProviders.byId(this, providerId);
        body = Ui.page(this, provider.name() + " voices", "Every voice can be heard before you choose it. Voices in the language of your text come first.");
        status = Ui.text(this, "Getting the voices ...", 18, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);
        load();
    }

    private void load() {
        loading = true;
        final TextView waiting = Ui.text(this, "Getting the voices from " + provider.name() + " ...", 18, true);
        waiting.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(waiting);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<TtaVoice> list = provider.voices(VoicePickActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed()) return;
                        loading = false;
                        body.removeView(waiting);
                        show(list);
                    }
                });
            }
        }).start();
    }

    private void show(List<TtaVoice> list) {
        if (list == null || list.isEmpty()) {
            String msg = provider.emptyVoiceMessage();
            status.setText(msg);
            body.addView(Ui.text(this, msg, 18, true));
            addBack();
            return;
        }
        // Voices in the language of the text first. Nothing is hidden, only ordered and marked.
        List<TtaVoice> first = new ArrayList<TtaVoice>();
        List<TtaVoice> rest = new ArrayList<TtaVoice>();
        for (TtaVoice v : list) {
            if (TtaLang.matches(v.lang, wanted)) first.add(v); else rest.add(v);
        }
        List<TtaVoice> ordered = new ArrayList<TtaVoice>();
        ordered.addAll(first);
        ordered.addAll(rest);
        String cur = TtaStore.voice(this, provider.id());
        String note = provider.previewNote();
        status.setText(ordered.size() + " voices in " + provider.name() + ". Each one has Play preview, then Select voice."
                + (note.isEmpty() ? "" : " " + note));
        for (final TtaVoice v : ordered) {
            boolean match = TtaLang.matches(v.lang, wanted);
            String label = v.label + (match ? ", matches your text" : "") + (v.id.equals(cur) ? ", chosen" : "");
            body.addView(Ui.text(this, label, 18, true));
            Button play = Ui.bigButton(this, "Play preview of " + v.label, "Play preview of " + v.label, 0xFF00897B);
            body.addView(play);
            play.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { preview(v); }
            });
            if (!note.isEmpty()) body.addView(Ui.text(this, note, 16, true));
            Button pick = Ui.bigButton(this, "Select voice " + v.label, "Select voice " + v.label, 0xFF2E7D32);
            body.addView(pick);
            pick.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { choose(v); }
            });
        }
        addBack();
    }

    private void addBack() {
        Button back = Ui.bigButton(this, "Back", "Back", 0xFF546E7A);
        body.addView(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
    }

    /**
     * A sample of this voice. The first time it is a real request to the service and it is kept on the
     * phone; every time after that it is played from the phone, with no request and no cost.
     */
    private void preview(final TtaVoice v) {
        stopPlayer();
        // A voice that is the same for everyone ships with a sample, so its preview costs nothing at all.
        final int bundled = VoiceSamples.bundledRes(this, provider.id(), v.id);
        if (bundled != 0) {
            status.setText("Playing " + v.label + " from the sample built into the app. Nothing is sent and it costs nothing.");
            playRes(bundled, v.label);
            return;
        }
        final File kept = VoiceSamples.file(this, provider.id(), v.id, wanted);
        if (VoiceSamples.ready(kept)) {
            status.setText("Playing " + v.label + " from the sample kept on this phone. Nothing was sent.");
            play(kept, v.label, false);
            return;
        }
        final String sample = provider.previewSample(wanted, v.label);
        status.setText("Getting a sample of " + v.label + " once. It is kept on this phone after this.");
        final File out = new File(getCacheDir(), "voice-preview.audio");
        if (out.exists()) out.delete();
        new Thread(new Runnable() {
            @Override public void run() {
                provider.synthesize(VoicePickActivity.this, v.id, TtaStore.rate(VoicePickActivity.this),
                        TtaStore.pitch(VoicePickActivity.this), sample, out, new TtaProvider.Done() {
                            @Override public void onDone(File file, String error) {
                                final String err = error;
                                final File kept = error == null ? VoiceSamples.save(VoicePickActivity.this, file, provider.id(), v.id, wanted) : null;
                                runOnUiThread(new Runnable() {
                                    @Override public void run() {
                                        if (isDestroyed()) return;
                                        if (err != null) { status.setText(err); return; }
                                        if (kept == null) { play(file, v.label, true); return; }
                                        status.setText("Playing " + v.label + ". This sample stays on your phone, so playing it again costs nothing.");
                                        play(kept, v.label, false);
                                    }
                                });
                            }
                        });
            }
        }).start();
    }

    /** Plays a sample that ships inside the app. */
    private void playRes(int res, String name) {
        stopPlayer();
        previewFile = null;
        try {
            android.content.res.AssetFileDescriptor afd = getResources().openRawResourceFd(res);
            player = new MediaPlayer();
            player.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
            afd.close();
            player.prepare();
            player.start();
            status.setText("Playing " + name + ".");
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { stopPlayer(); }
            });
        } catch (Throwable e) {
            status.setText("The sample could not be played on this phone.");
        }
    }

    private void play(final File f, final String name, final boolean temp) {
        stopPlayer();
        previewFile = temp ? f : null;
        try {
            player = new MediaPlayer();
            player.setDataSource(f.getAbsolutePath());
            player.prepare();
            player.start();
            status.setText("Playing " + name + ".");
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { stopPlayer(); }
            });
        } catch (Throwable e) {
            status.setText("The sample came back but this phone could not play it.");
        }
    }

    private void choose(TtaVoice v) {
        TtaStore.setVoice(this, provider.id(), v.id);
        stopPlayer();
        setResult(RESULT_OK, new Intent());
        finish();
    }

    private void stopPlayer() {
        if (player != null) {
            try { player.stop(); } catch (Throwable ignored) { }
            try { player.release(); } catch (Throwable ignored) { }
            player = null;
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopPlayer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopPlayer();
        if (previewFile != null) previewFile.delete();
    }
}
