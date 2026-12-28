package com.quicksense.reader;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/** Opens any audio file the phone can read, says what it is, and turns it into plain sound (a WAV file). */
final class AudioIn {
    interface Progress { void percent(int p); }

    final File file;
    final boolean temp;
    final String name;
    String mime = "";
    String kind = "Audio";
    String ext = "audio";
    int rate = 44100;
    int channels = 2;
    long durationMs;

    private AudioIn(File f, boolean t, String n) { file = f; temp = t; name = n; }

    static AudioIn open(Context c, Uri uri, String displayName) throws Exception {
        File local;
        boolean temp;
        String path = uri.getPath();
        if ("file".equals(uri.getScheme()) && path != null && new File(path).canRead()) {
            local = new File(path);
            temp = false;
        } else {
            local = new File(c.getCacheDir(), "audio-src.bin");
            InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) throw new Exception("cannot open");
            OutputStream os = new FileOutputStream(local);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            in.close();
            os.close();
            temp = true;
        }
        AudioIn a = new AudioIn(local, temp, displayName == null || displayName.trim().isEmpty() ? local.getName() : displayName);
        a.probe();
        return a;
    }

    /** Reads the file's own header: what it is, how long, and the sound settings. */
    private void probe() throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(file.getAbsolutePath());
        MediaFormat fmt = null;
        try {
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String m = f.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { fmt = f; break; }
            }
        } finally {
            ex.release();
        }
        if (fmt == null) throw new Exception("no audio");
        mime = fmt.getString(MediaFormat.KEY_MIME);
        if (mime == null) mime = "";
        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        if (fmt.containsKey(MediaFormat.KEY_DURATION)) durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L;
        kindFor(mime);
    }

    private void kindFor(String m) {
        if (m.contains("mpeg")) { kind = "MP3"; ext = "mp3"; }
        else if (m.contains("mp4") || m.contains("aac")) { kind = "M4A"; ext = "m4a"; }
        else if (m.contains("wav") || m.contains("raw")) { kind = "WAV"; ext = "wav"; }
        else if (m.contains("flac")) { kind = "FLAC"; ext = "flac"; }
        else if (m.contains("ogg") || m.contains("opus") || m.contains("vorbis")) { kind = "OGG"; ext = "ogg"; }
        else if (m.contains("amr")) { kind = "AMR"; ext = "amr"; }
        else if (m.contains("midi")) { kind = "MIDI"; ext = "mid"; }
        else { kind = "Audio"; ext = "audio"; }
    }

    String describe() {
        String dur = durationMs <= 0 ? "" : " " + RecTools.clock(durationMs) + " long.";
        return kind + " file" + dur + " " + rate + " hertz, " + (channels == 1 ? "one channel" : channels + " channels") + ".";
    }

    String baseName() {
        String n = name;
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            b.append(Character.isLetterOrDigit(ch) || ch == ' ' || ch == '-' || ch == '_' ? ch : '_');
        }
        String s = b.toString().trim();
        return s.isEmpty() ? "audio" : s;
    }

    /**
     * Decodes the whole file into a WAV of plain 16 bit sound. Android's own decoder does the work,
     * so MP3, M4A, WAV, FLAC, OGG and AMR all come out the same way.
     */
    File decodeToWav(File out, Progress pr) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(file.getAbsolutePath());
        int track = -1;
        MediaFormat fmt = null;
        for (int i = 0; i < ex.getTrackCount(); i++) {
            MediaFormat f = ex.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m != null && m.startsWith("audio/")) { track = i; fmt = f; break; }
        }
        if (track < 0 || fmt == null) { ex.release(); throw new Exception("no audio"); }
        ex.selectTrack(track);
        String m = fmt.getString(MediaFormat.KEY_MIME);
        MediaCodec codec = MediaCodec.createDecoderByType(m);
        codec.configure(fmt, null, null, 0);
        codec.start();
        FileOutputStream os = new FileOutputStream(out);
        os.write(new byte[WavUtil.HEADER]);
        FileChannel fc = os.getChannel();
        int outRate = rate, outCh = channels;
        boolean floatOut = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean inDone = false, outDone = false;
        int idle = 0;
        byte[] stage = new byte[65536];
        try {
            while (!outDone) {
                boolean moved = false;
                if (!inDone) {
                    int ib = codec.dequeueInputBuffer(0);
                    if (ib >= 0) {
                        moved = true;
                        ByteBuffer bb = codec.getInputBuffer(ib);
                        bb.clear();
                        int n = ex.readSampleData(bb, 0);
                        if (n < 0) {
                            codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ib, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int ob = codec.dequeueOutputBuffer(info, 0);
                if (ob >= 0 || ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) moved = true;
                if (!moved) {
                    // Nothing ready either way: wait a moment rather than blocking ten milliseconds
                    // per piece, which is what made a long file take minutes.
                    if (++idle > 3000) outDone = true;
                    try { Thread.sleep(1); } catch (InterruptedException ignored) { }
                } else {
                    idle = 0;
                }
                if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) outRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) outCh = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    if (of.containsKey(MediaFormat.KEY_PCM_ENCODING)) floatOut = of.getInteger(MediaFormat.KEY_PCM_ENCODING) == 4;
                } else if (ob >= 0) {
                    ByteBuffer bb = codec.getOutputBuffer(ob);
                    if (bb != null && info.size > 0) {
                        bb.position(info.offset);
                        bb.limit(info.offset + info.size);
                        if (floatOut) {
                            int count = info.size / 4;
                            if (stage.length < count * 2) stage = new byte[count * 2];
                            for (int i = 0; i < count; i++) {
                                float fv = bb.getFloat();
                                int v = Math.round(fv * 32767f);
                                if (v > 32767) v = 32767;
                                if (v < -32768) v = -32768;
                                stage[i * 2] = (byte) (v & 0xFF);
                                stage[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
                            }
                            os.write(stage, 0, count * 2);
                        } else {
                            byte[] tmp = new byte[info.size];
                            bb.get(tmp);
                            os.write(tmp);
                        }
                    }
                    codec.releaseOutputBuffer(ob, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                    if (pr != null && durationMs > 0) {
                        pr.percent((int) Math.min(99, info.presentationTimeUs / 1000L * 100 / durationMs));
                    }
                }
                // When the input is finished the decoder may still be working on the last part: the
                // idle counter above is what waits for it, so the end of the file is not cut off.
            }
        } finally {
            try { codec.stop(); } catch (Exception ignored) { }
            try { codec.release(); } catch (Exception ignored) { }
            ex.release();
            try { fc.close(); } catch (Exception ignored) { }
            os.close();
        }
        rate = outRate;
        channels = outCh;
        WavUtil.repair(out, rate, channels);
        if (pr != null) pr.percent(100);
        return out;
    }

    void delete() {
        if (temp) {
            try { file.delete(); } catch (Exception ignored) { }
        }
    }

    static long freeSpace(File dir) {
        try { return dir.getUsableSpace(); } catch (Exception e) { return 0; }
    }

    static ByteBuffer littleEndian(int size) { return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN); }
}
