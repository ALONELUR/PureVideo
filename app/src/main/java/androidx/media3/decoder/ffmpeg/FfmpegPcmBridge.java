package androidx.media3.decoder.ffmpeg;

import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import java.io.Closeable;
import java.nio.ByteBuffer;
import java.util.concurrent.locks.LockSupport;

/**
 * Production bridge wrapping Media3's package-private FfmpegAudioDecoder (backed by libffmpegJNI.so)
 * so PureVideo's 3D MVC pipeline can decode AC-3, E-AC-3, DTS, DTS-HD HRA/MA, and TrueHD directly
 * to 16-bit PCM without duplicating native binaries.
 */
public final class FfmpegPcmBridge implements Closeable {
    public interface PcmConsumer {
        void onPcm(byte[] pcm16, int length, long ptsUs, int sampleRate, int channelCount);
    }

    private final FfmpegAudioDecoder decoder;
    private final String mimeType;
    private byte[] scratch = new byte[65536];
    private volatile boolean released;

    public FfmpegPcmBridge(String mimeType, int initialChannels, int initialSampleRate)
            throws FfmpegDecoderException {
        this.mimeType = mimeType;
        Format format =
                new Format.Builder()
                        .setSampleMimeType(mimeType)
                        .setChannelCount(initialChannels > 0 ? initialChannels : 2)
                        .setSampleRate(initialSampleRate > 0 ? initialSampleRate : 48000)
                        .build();
        this.decoder = new FfmpegAudioDecoder(format, 8, 8, 65536, false);
    }

    @Nullable
    public static String mimeForBluRayCodingType(int codingType) {
        switch (codingType) {
            case 0x81:
                return MimeTypes.AUDIO_AC3;
            case 0x84:
                return MimeTypes.AUDIO_E_AC3;
            case 0x82:
                return MimeTypes.AUDIO_DTS;
            case 0x85:
            case 0x86:
                return MimeTypes.AUDIO_DTS_HD;
            case 0x83:
                return MimeTypes.AUDIO_TRUEHD;
            default:
                return null;
        }
    }

    public static boolean isAvailable() {
        return FfmpegLibrary.isAvailable();
    }

    public String getName() {
        return decoder.getName();
    }

    public String getMimeType() {
        return mimeType;
    }

    public int getChannelCount() {
        return decoder.getChannelCount();
    }

    public int getSampleRate() {
        return decoder.getSampleRate();
    }

    public int getEncoding() {
        return decoder.getEncoding();
    }

    public void flush() {
        if (!released) {
            decoder.flush();
        }
    }

    /**
     * Submits one compressed audio packet and drains all available decoded PCM16 buffers.
     * Returns true if at least one PCM buffer was produced.
     */
    public boolean decode(byte[] packet, int offset, int length, long ptsUs, PcmConsumer consumer)
            throws Exception {
        if (released || packet == null || length <= 0) return false;
        boolean produced = drainOutputs(consumer);

        long deadline = System.nanoTime() + 1_500_000_000L; // 1.5s bounded wait
        DecoderInputBuffer inBuf = null;
        while (!released && (inBuf = decoder.dequeueInputBuffer()) == null) {
            produced |= drainOutputs(consumer);
            if (System.nanoTime() > deadline) {
                return produced;
            }
            LockSupport.parkNanos(250_000L);
        }
        if (released || inBuf == null) return produced;

        inBuf.clear();
        inBuf.timeUs = ptsUs;
        inBuf.ensureSpaceForWrite(length);
        inBuf.data.put(packet, offset, length);
        inBuf.flip();
        decoder.queueInputBuffer(inBuf);

        // Wait briefly for the decoder thread to finish this frame so audio clock stays tight.
        long outDeadline = System.nanoTime() + 60_000_000L; // 60ms
        while (!released) {
            boolean got = drainOutputs(consumer);
            if (got) {
                produced = true;
                break;
            }
            if (System.nanoTime() > outDeadline) break;
            LockSupport.parkNanos(250_000L);
        }
        produced |= drainOutputs(consumer);
        return produced;
    }

    public boolean drainOutputs(PcmConsumer consumer) throws Exception {
        boolean produced = false;
        while (!released) {
            SimpleDecoderOutputBuffer out = decoder.dequeueOutputBuffer();
            if (out == null) break;
            try {
                ByteBuffer data = out.data;
                if (!out.shouldBeSkipped && data != null && data.remaining() > 0) {
                    int n = data.remaining();
                    if (scratch.length < n) {
                        scratch = new byte[Math.max(n, scratch.length * 2)];
                    }
                    data.get(scratch, 0, n);
                    int sr = decoder.getSampleRate();
                    int ch = decoder.getChannelCount();
                    if (sr > 0 && ch > 0 && decoder.getEncoding() == C.ENCODING_PCM_16BIT) {
                        consumer.onPcm(scratch, n, out.timeUs, sr, ch);
                        produced = true;
                    }
                }
            } finally {
                out.release();
            }
        }
        return produced;
    }

    @Override
    public void close() {
        if (!released) {
            released = true;
            decoder.release();
        }
    }
}
