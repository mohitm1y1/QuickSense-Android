package com.quicksense.reader;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.Collections;

/** Cuts and speeds a WAV of plain sound, and writes the result as WAV, M4A or MP3. */
final class WavOps {
    interface Progress { void percent(int p); }

    private WavOps() {}

    /** Copies the sound between two times into a new WAV. Nothing is re-encoded, so no quality is lost. */
    static void trim(File src, int rate, int ch, long startMs, long endMs, File out) throws Exception {
        long frameBytes = (long) ch * 2;
        long data = WavUtil.dataLength(src);
        long start = Math.max(0, startMs * rate * frameBytes / 1000);
        long end = endMs <= 0 ? data : Math.min(data, endMs * rate * frameBytes / 1000);
        start -= start % frameBytes;
        end -= end % frameBytes;
        if (end <= start) throw new Exception("empty");
        long len = end - start;
        RandomAccessFile r = new RandomAccessFile(out, "rw");
        r.setLength(0);
        WavUtil.writeHeader(r, rate, ch, len);
        r.close();
        FileInputStream in = new FileInputStream(src);
        long skip = WavUtil.HEADER + start;
        while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; }
        FileOutputStream os = new FileOutputStream(out, true);
        byte[] buf = new byte[65536];
        long left = len;
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n <= 0) break;
            os.write(buf, 0, n);
            left -= n;
        }
        in.close();
        os.close();
        WavUtil.repair(out, rate, ch);
    }

    /** Changes the speed and keeps the voices natural. */
    static void speed(File src, final int rate, int ch, double factor, File out, final Progress pr) throws Exception {
        final FileInputStream in = new FileInputStream(src);
        long skip = WavUtil.HEADER;
        while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; }
        RandomAccessFile r = new RandomAccessFile(out, "rw");
        r.setLength(0);
        WavUtil.writeHeader(r, rate, ch, 0);
        r.close();
        final FileOutputStream os = new FileOutputStream(out, true);
        final byte[] stage = new byte[65536];
        Wsola.Blocks blocks = new Wsola.Blocks() {
            @Override public int read(short[] dst, int off, int max) throws Exception {
                int want = Math.min(max, stage.length / 2);
                byte[] tmp = want == stage.length / 2 ? stage : new byte[want * 2];
                int got = 0;
                while (got < want * 2) {
                    int n = in.read(tmp, got, want * 2 - got);
                    if (n <= 0) break;
                    got += n;
                }
                if (got <= 0) return -1;
                int samples = got / 2;
                for (int i = 0; i < samples; i++) {
                    dst[off + i] = (short) ((tmp[i * 2] & 0xFF) | (tmp[i * 2 + 1] << 8));
                }
                return samples;
            }
        };
        Wsola.Out outBlocks = new Wsola.Out() {
            @Override public void write(short[] data, int off, int len) throws Exception {
                if (stage.length < len * 2) {
                    byte[] tmp = new byte[len * 2];
                    for (int i = 0; i < len; i++) {
                        short v = data[off + i];
                        tmp[i * 2] = (byte) (v & 0xFF);
                        tmp[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
                    }
                    os.write(tmp);
                    return;
                }
                for (int i = 0; i < len; i++) {
                    short v = data[off + i];
                    stage[i * 2] = (byte) (v & 0xFF);
                    stage[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
                }
                os.write(stage, 0, len * 2);
            }
        };
        long perChannel = WavUtil.dataLength(src) / (ch * 2);
        try {
            new Wsola(ch, rate, factor, blocks, outBlocks, perChannel,
                    pr == null ? null : new Wsola.Progress() {
                        @Override public void percent(int p) { pr.percent(p); }
                    }).run();
        } finally {
            in.close();
            os.close();
        }
        WavUtil.repair(out, rate, ch);
    }

    /** Writes the WAV as the format the user chose. */
    static void encode(File wav, int rate, int ch, String target, File out, Progress pr) throws Exception {
        if ("wav".equals(target)) {
            if (!wav.equals(out)) copy(wav, out);
            return;
        }
        if ("m4a".equals(target)) {
            WavUtil.writeM4a(Collections.singletonList(wav), rate, ch, out, new WavUtil.Progress() {
                @Override public void percent(int p) { }
            });
            return;
        }
        if ("mp3".equals(target)) {
            Mp3Encoder.encode(wav, out, rate, ch);
            return;
        }
        throw new Exception("unknown format");
    }

    static void copy(File from, File to) throws Exception {
        FileInputStream in = new FileInputStream(from);
        FileOutputStream os = new FileOutputStream(to);
        byte[] buf = new byte[1048576];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        in.close();
        os.close();
    }
}
