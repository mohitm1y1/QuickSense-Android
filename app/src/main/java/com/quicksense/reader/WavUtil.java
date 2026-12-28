package com.quicksense.reader;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.util.List;

/** Small WAV helpers: segment headers, joining segments, and AAC (m4a) encoding. */
final class WavUtil {
    private WavUtil() {}

    static final int HEADER = 44;

    static void writeHeader(RandomAccessFile f, int rate, int channels, long dataLen) throws IOException {
        long byteRate = (long) rate * channels * 2;
        ByteBuffer b = ByteBuffer.allocate(HEADER).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[] {'R', 'I', 'F', 'F'}).putInt((int) (36 + dataLen)).put(new byte[] {'W', 'A', 'V', 'E'});
        b.put(new byte[] {'f', 'm', 't', ' '}).putInt(16).putShort((short) 1).putShort((short) channels).putInt(rate)
                .putInt((int) byteRate).putShort((short) (channels * 2)).putShort((short) 16);
        b.put(new byte[] {'d', 'a', 't', 'a'}).putInt((int) dataLen);
        f.seek(0);
        f.write(b.array());
    }

    /** A segment cut short by a crash has a zero length in its header: fix it from the file size. */
    static void repair(File f, int rate, int channels) {
        try {
            if (f.length() < HEADER) return;
            RandomAccessFile r = new RandomAccessFile(f, "rw");
            long data = r.length() - HEADER;
            data -= data % (channels * 2);
            r.setLength(HEADER + data);
            writeHeader(r, rate, channels, data);
            r.close();
        } catch (Exception ignored) {}
    }

    static long dataLength(File f) { return Math.max(0, f.length() - HEADER); }

    /** Join the PCM of every segment into one stream. */
    static void joinPcm(List<File> segs, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        for (File s : segs) {
            FileInputStream in = new FileInputStream(s);
            long skip = HEADER;
            while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; }
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
        }
    }

    static void writeWav(List<File> segs, int rate, int channels, File out) throws IOException {
        long total = 0;
        for (File s : segs) total += dataLength(s);
        RandomAccessFile r = new RandomAccessFile(out, "rw");
        r.setLength(0);
        writeHeader(r, rate, channels, total);
        r.close();
        FileOutputStream fo = new FileOutputStream(out, true);
        joinPcm(segs, fo);
        fo.close();
    }

    interface Progress { void percent(int p); }

    static void writeM4a(List<File> segs, int rate, int channels, File out, Progress pr) throws Exception {
        long total = 0;
        for (File s : segs) total += dataLength(s);
        MediaFormat fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels);
        fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        fmt.setInteger(MediaFormat.KEY_BIT_RATE, channels == 1 ? 64000 : 128000);
        fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 65536);
        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        codec.start();
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = -1;
        boolean muxStarted = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int segIx = 0;
        FileInputStream in = null;
        boolean inputDone = false;
        long fed = 0;
        long ptsBase = 0;
        byte[] tmp = new byte[65536];
        try {
            boolean done = false;
            int idle = 0;
            while (!done) {
                boolean moved = false;
                if (!inputDone) {
                    int ib = codec.dequeueInputBuffer(0);
                    if (ib >= 0) {
                        moved = true;
                        ByteBuffer bb = codec.getInputBuffer(ib);
                        bb.clear();
                        int n = -1;
                        while (n <= 0) {
                            if (in == null) {
                                if (segIx >= segs.size()) break;
                                in = new FileInputStream(segs.get(segIx++));
                                long skip = HEADER;
                                while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; }
                            }
                            n = in.read(tmp, 0, Math.min(tmp.length, bb.capacity()));
                            if (n <= 0) { in.close(); in = null; }
                        }
                        if (n <= 0) {
                            codec.queueInputBuffer(ib, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            bb.put(tmp, 0, n);
                            long pts = fed * 1000000L / ((long) rate * channels * 2);
                            codec.queueInputBuffer(ib, 0, n, pts, 0);
                            fed += n;
                            if (pr != null && total > 0) pr.percent((int) (fed * 100 / total));
                        }
                    }
                }
                int ob = codec.dequeueOutputBuffer(info, 0);
                if (ob >= 0 || ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) moved = true;
                if (!moved) {
                    // Nothing ready in either direction: wait a moment instead of spinning, and do
                    // not block for ten milliseconds per piece the way this used to.
                    idle++;
                    if (idle > 2000) break;
                    try { Thread.sleep(1); } catch (InterruptedException ignored) { }
                } else {
                    idle = 0;
                }
                if (ob == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(codec.getOutputFormat());
                    mux.start();
                    muxStarted = true;
                } else if (ob >= 0) {
                    ByteBuffer o = codec.getOutputBuffer(ob);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                    if (info.size > 0 && muxStarted) {
                        o.position(info.offset);
                        o.limit(info.offset + info.size);
                        mux.writeSampleData(track, o, info);
                    }
                    codec.releaseOutputBuffer(ob, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) done = true;
                }
            }
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) {}
            try { codec.stop(); } catch (Exception ignored) {}
            codec.release();
            try { if (muxStarted) mux.stop(); } catch (Exception ignored) {}
            mux.release();
        }
    }
}
