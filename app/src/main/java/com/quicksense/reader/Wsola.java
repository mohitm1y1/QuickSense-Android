package com.quicksense.reader;

/**
 * Speeds audio up or down while keeping voices natural: WSOLA, which cuts the sound into overlapping
 * pieces and glues them back at the point where the waveform matches best. The pitch stays the same,
 * so a voice does not go high and squeaky. Pure Java, no native library.
 */
final class Wsola {

    interface Blocks { int read(short[] dst, int off, int max) throws Exception; }
    interface Out { void write(short[] data, int off, int len) throws Exception; }
    interface Progress { void percent(int p); }

    private final int ch, frame, hs, ha, seek;
    private final Blocks in;
    private final Out out;
    private final Progress pr;
    private final long totalPerChannel;
    private final float[] win;

    private short[] buf = new short[1 << 16];
    private int len, pos;
    private short[] prev;
    private boolean hasPending;
    private final short[] pending;
    private final short[] cur;
    private final short[] mix;
    private long consumedPerChannel;

    Wsola(int channels, int rate, double speed, Blocks in, Out out, long totalPerChannel, Progress pr) {
        this.ch = Math.max(1, channels);
        int perChanFrame = Math.max(256, ((int) (rate * 0.040)) & ~1);
        this.frame = perChanFrame * ch;
        this.hs = (perChanFrame / 2) * ch;
        int perChanHa = Math.max(1, (int) Math.round((perChanFrame / 2) * speed));
        this.ha = perChanHa * ch;
        int perChanSeek = Math.max(32, ((int) (rate * 0.006)) & ~1);
        this.seek = perChanSeek * ch;
        this.in = in;
        this.out = out;
        this.pr = pr;
        this.totalPerChannel = Math.max(1, totalPerChannel);
        this.win = new float[hs];
        for (int i = 0; i < hs; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(Math.PI * (i + 1) / (hs + 1)));
        this.pending = new short[hs];
        this.cur = new short[frame];
        this.mix = new short[hs];
    }

    void run() throws Exception {
        while (true) {
            ensure(frame + seek);
            if (len - pos < frame) break;
            int best = prev == null ? 0 : bestOffset();
            System.arraycopy(buf, pos + best, cur, 0, frame);
            emit();
            if (prev == null) prev = new short[frame];
            System.arraycopy(cur, 0, prev, 0, frame);
            pos += ha;
            consumedPerChannel += ha / ch;
            if (pr != null) pr.percent((int) Math.min(99, consumedPerChannel * 100 / totalPerChannel));
        }
        if (len - pos >= hs) {
            java.util.Arrays.fill(cur, (short) 0);
            System.arraycopy(buf, pos, cur, 0, Math.min(frame, len - pos));
            emit();
        }
        if (hasPending) {
            out.write(pending, 0, hs);
            hasPending = false;
        }
        if (pr != null) pr.percent(100);
    }

    private void emit() throws Exception {
        if (!hasPending) {
            out.write(cur, 0, hs);
        } else {
            for (int i = 0; i < hs; i++) {
                float w = win[i];
                int v = Math.round(pending[i] * (1f - w) + cur[i] * w);
                if (v > 32767) v = 32767;
                if (v < -32768) v = -32768;
                mix[i] = (short) v;
            }
            out.write(mix, 0, hs);
        }
        System.arraycopy(cur, hs, pending, 0, hs);
        hasPending = true;
    }

    /** The offset near the expected place where the sound continues most smoothly after the last piece. */
    private int bestOffset() {
        int from = Math.max(-seek, -pos);
        int to = Math.min(seek, len - pos - frame);
        double bestScore = -1e30;
        int best = 0;
        for (int off = from; off <= to; off += ch) {
            double score = 0, energy = 1e-9;
            for (int i = 0; i < hs; i += 2) {
                int a = prev[hs + i];
                int b = buf[pos + off + i];
                score += a * b;
                energy += b * b;
            }
            score = score / Math.sqrt(energy);
            if (score > bestScore) { bestScore = score; best = off; }
        }
        return best;
    }

    private void ensure(int need) throws Exception {
        if (len - pos >= need) return;
        if (pos > 0) {
            System.arraycopy(buf, pos, buf, 0, len - pos);
            len -= pos;
            pos = 0;
        }
        while (len < need) {
            if (len == buf.length) {
                int want = Math.min(buf.length * 2, need + 65536);
                buf = java.util.Arrays.copyOf(buf, want);
            }
            int n = in.read(buf, len, buf.length - len);
            if (n <= 0) break;
            len += n;
        }
    }
}
