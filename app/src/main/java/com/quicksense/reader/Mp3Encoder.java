package com.quicksense.reader;

import de.sciss.jump3r.mp3.BitStream;
import de.sciss.jump3r.mp3.GainAnalysis;
import de.sciss.jump3r.mp3.ID3Tag;
import de.sciss.jump3r.mp3.Lame;
import de.sciss.jump3r.mp3.LameGlobalFlags;
import de.sciss.jump3r.mp3.MPEGMode;
import de.sciss.jump3r.mp3.Presets;
import de.sciss.jump3r.mp3.Quantize;
import de.sciss.jump3r.mp3.QuantizePVT;
import de.sciss.jump3r.mp3.Reservoir;
import de.sciss.jump3r.mp3.Takehiro;
import de.sciss.jump3r.mp3.VBRTag;
import de.sciss.jump3r.mp3.Version;
import de.sciss.jump3r.mpg.Common;
import de.sciss.jump3r.mpg.Interface;
import de.sciss.jump3r.mpg.MPGLib;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/** Turns a 16-bit PCM WAV file into an MP3 file with jump3r, a pure Java port of the LAME encoder (LGPL 2.1). */
final class Mp3Encoder {
    private Mp3Encoder() {}

    static int bitrate(int rate, int channels) {
        int per = rate <= 16000 ? 64 : rate <= 22050 ? 96 : rate <= 44100 ? 128 : 160;
        return channels == 2 && rate > 22050 ? per + 32 : per;
    }

    /** Encodes wav into mp3. The wav must be the 16-bit file made by WavUtil. Throws on any problem. */
    static void encode(File wav, File mp3, int rate, int channels) throws Exception {
        if (channels != 1 && channels != 2) throw new IOException("channels");
        long dataStart = findData(wav);
        Lame lame = new Lame();
        GainAnalysis ga = new GainAnalysis();
        BitStream bs = new BitStream();
        Presets p = new Presets();
        QuantizePVT qupvt = new QuantizePVT();
        Quantize qu = new Quantize();
        VBRTag vbr = new VBRTag();
        Version ver = new Version();
        ID3Tag id3 = new ID3Tag();
        Reservoir rv = new Reservoir();
        Takehiro tak = new Takehiro();
        MPGLib mpg = new MPGLib();
        Interface intf = new Interface();
        Common common = new Common();
        lame.setModules(ga, bs, p, qupvt, qu, vbr, ver, id3, mpg);
        bs.setModules(ga, mpg, ver, vbr);
        id3.setModules(bs, ver);
        p.setModules(lame);
        qu.setModules(bs, rv, qupvt, tak);
        qupvt.setModules(tak, rv, lame.enc.psy);
        rv.setModules(bs);
        tak.setModules(qupvt);
        vbr.setModules(lame, bs, ver);
        mpg.setModules(intf, common);
        intf.setModules(vbr, common);
        LameGlobalFlags gfp = lame.lame_init();
        gfp.num_channels = channels;
        gfp.in_samplerate = rate;
        gfp.brate = bitrate(rate, channels);
        // 0 is the slowest and most thorough, 9 the fastest. One step toward faster than the old 5,
        // which he agreed to: about a fifth quicker to write, with a small loss he is unlikely to hear.
        gfp.quality = 6;
        gfp.mode = channels == 1 ? MPEGMode.MONO : MPEGMode.JOINT_STEREO;
        id3.id3tag_init(gfp);
        gfp.write_id3tag_automatic = false;
        if (lame.lame_init_params(gfp) < 0) throw new IOException("lame init");
        FileInputStream in = new FileInputStream(wav);
        OutputStream out = new BufferedOutputStream(new FileOutputStream(mp3), 65536);
        try {
            long skipped = in.skip(dataStart);
            if (skipped != dataStart) throw new IOException("short wav");
            final int frames = 4096;
            byte[] pcm = new byte[frames * channels * 2];
            int[] left = new int[frames], right = new int[frames];
            byte[] enc = new byte[(int) (1.25 * frames + 7200)];
            int got;
            long total = 0;
            while ((got = readFully(in, pcm)) > 0) {
                int n = got / (channels * 2);
                if (n == 0) break;
                for (int i = 0; i < n; i++) {
                    int o = i * channels * 2;
                    int l = (short) ((pcm[o] & 0xff) | (pcm[o + 1] << 8));
                    left[i] = l << 16;
                    if (channels == 2) {
                        int r = (short) ((pcm[o + 2] & 0xff) | (pcm[o + 3] << 8));
                        right[i] = r << 16;
                    } else right[i] = left[i];
                }
                int w = lame.lame_encode_buffer_int(gfp, left, right, n, enc, 0, enc.length);
                if (w < 0) throw new IOException("lame encode " + w);
                out.write(enc, 0, w);
                total += n;
            }
            if (total == 0) throw new IOException("no audio");
            int w = lame.lame_encode_flush(gfp, enc, 0, enc.length);
            if (w < 0) throw new IOException("lame flush " + w);
            out.write(enc, 0, w);
            out.flush();
        } finally {
            try { in.close(); } catch (IOException ignored) {}
            try { out.close(); } catch (IOException ignored) {}
            try { lame.lame_close(gfp); } catch (Throwable ignored) {}
        }
        if (mp3.length() < 200) throw new IOException("tiny output");
    }

    private static int readFully(FileInputStream in, byte[] b) throws IOException {
        int t = 0;
        while (t < b.length) {
            int r = in.read(b, t, b.length - t);
            if (r < 0) break;
            t += r;
        }
        return t;
    }

    /** Position of the first audio byte after the "data" chunk header. */
    private static long findData(File wav) throws IOException {
        RandomAccessFile f = new RandomAccessFile(wav, "r");
        try {
            byte[] h = new byte[12];
            f.readFully(h);
            if (h[0] != 'R' || h[1] != 'I' || h[2] != 'F' || h[3] != 'F') throw new IOException("not wav");
            long pos = 12;
            while (pos + 8 <= f.length()) {
                f.seek(pos);
                byte[] c = new byte[8];
                f.readFully(c);
                long size = (c[4] & 0xffL) | (c[5] & 0xffL) << 8 | (c[6] & 0xffL) << 16 | (c[7] & 0xffL) << 24;
                if (c[0] == 'd' && c[1] == 'a' && c[2] == 't' && c[3] == 'a') return pos + 8;
                pos += 8 + size + (size & 1);
            }
            throw new IOException("no data chunk");
        } finally {
            f.close();
        }
    }
}
