package com.mazedcu.screenrec;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.List;

/** Fast, lossless trim/cut without re-encoding (cut points snap to the keyframe before them). */
public class MuxTrim {
    public static void run(Context c, Uri src, List<long[]> segsMs, File out) throws Exception {
        MediaExtractor ex = new MediaExtractor();
        ex.setDataSource(c, src, null);
        int n = ex.getTrackCount();
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int[] map = new int[n];
        int videoTrack = -1;
        try {
            for (int i = 0; i < n; i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                map[i] = -1;
                if (mime != null && (mime.startsWith("video/") || mime.startsWith("audio/"))) {
                    ex.selectTrack(i);
                    map[i] = mux.addTrack(f);
                    if (mime.startsWith("video/") && videoTrack < 0) videoTrack = i;
                }
            }
            mux.start();
            ByteBuffer buf = ByteBuffer.allocate(4 * 1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long outOffsetUs = 0;
            for (long[] seg : segsMs) {
                long startUs = seg[0] * 1000, endUs = seg[1] * 1000;
                ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                long base = -1, last = 0;
                while (true) {
                    int ti = ex.getSampleTrackIndex();
                    if (ti < 0) break;
                    long t = ex.getSampleTime();
                    if (t > endUs) break;
                    if (base < 0) base = t;
                    if (map[ti] >= 0) {
                        buf.clear();
                        int size = ex.readSampleData(buf, 0);
                        if (size < 0) break;
                        info.set(0, size, Math.max(0, t - base) + outOffsetUs, ex.getSampleFlags());
                        mux.writeSampleData(map[ti], buf, info);
                        last = Math.max(last, t - base);
                    }
                    ex.advance();
                }
                outOffsetUs += last + 33000;
            }
        } finally {
            try { mux.stop(); } catch (Exception e) { }
            try { mux.release(); } catch (Exception e) { }
            ex.release();
        }
    }
}
