package com.mychord.app;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Pemproses audio Hi-Res — upsample ke 96 kHz dengan interpolasi linear.
 * Apabila kualiti lossless (3) dipilih, audio YouTube (~48 kHz Opus) dinaikkan
 * ke 96 kHz supaya laluan audio kekal 32-bit float pada kadar sampel tinggi,
 * menghasilkan bunyi yang lebih halus dan terperinci.
 *
 * Jika sumber sudah ≥ 88.2 kHz (cth: Hi-Res FLAC), pemproses ini tidak aktif.
 */
public class HiResProcessor extends BaseAudioProcessor {
    private static final int TARGET_RATE = 96000;
    private boolean enabled = false;
    private int ratio = 1;

    /** Hidupkan atau matikan upsample. Panggil sebelum prepare(). */
    public void setEnabled(boolean on) {
        this.enabled = on;
    }

    public boolean isActive() {
        return enabled && ratio > 1;
    }

    public int getOutputRate() {
        return ratio > 1 ? inputAudioFormat.sampleRate * ratio : 0;
    }

    @Override
    protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat inputFormat)
            throws UnhandledAudioFormatException {
        if (!enabled || inputFormat.sampleRate <= 0 || inputFormat.sampleRate >= TARGET_RATE) {
            ratio = 1;
            return AudioProcessor.AudioFormat.NOT_SET; // laluan terus
        }
        // Nisbah integer: 48000 → 96000 = 2×, 44100 → 88200 = 2×
        ratio = TARGET_RATE / inputFormat.sampleRate;
        if (ratio < 2) {
            ratio = 1;
            return AudioProcessor.AudioFormat.NOT_SET;
        }

        int outRate = inputFormat.sampleRate * ratio;
        return new AudioProcessor.AudioFormat(outRate, inputFormat.channelCount, inputFormat.encoding);
    }

    @Override
    public void queueInput(ByteBuffer input) {
        if (ratio <= 1 || !input.hasRemaining()) {
            // Laluan terus — salin masuk → keluar
            ByteBuffer out = replaceOutputBuffer(input.remaining());
            out.put(input);
            out.flip();
            return;
        }

        int encoding = inputAudioFormat.encoding;
        boolean isFloat = (encoding == C.ENCODING_PCM_FLOAT);
        boolean is16 = (encoding == C.ENCODING_PCM_16BIT);

        if (!isFloat && !is16) {
            // Format lain — laluan terus
            ByteBuffer out = replaceOutputBuffer(input.remaining());
            out.put(input);
            out.flip();
            return;
        }

        int bytesPerSample = isFloat ? 4 : 2;
        int channels = inputAudioFormat.channelCount;
        int frameSize = bytesPerSample * channels;
        int inputFrames = input.remaining() / frameSize;
        if (inputFrames < 2) {
            ByteBuffer out = replaceOutputBuffer(input.remaining());
            out.put(input);
            out.flip();
            return;
        }

        int outputSize = inputFrames * ratio * frameSize;
        ByteBuffer out = replaceOutputBuffer(outputSize);
        out.order(ByteOrder.nativeOrder());

        if (isFloat) {
            upsampleFloat(input, out, channels, inputFrames);
        } else {
            upsample16(input, out, channels, inputFrames);
        }

        out.flip();
    }

    // ── Interpolasi linear 32-bit float ──

    private void upsampleFloat(ByteBuffer in, ByteBuffer out, int ch, int frames) {
        float[] prev = new float[ch];
        float[] curr = new float[ch];

        // Baca bingkai pertama
        for (int c = 0; c < ch; c++) prev[c] = in.getFloat();

        for (int f = 1; f < frames; f++) {
            for (int c = 0; c < ch; c++) curr[c] = in.getFloat();

            // Tulis 'ratio' bingkai yang diinterpolasi antara prev dan curr
            for (int r = 0; r < ratio; r++) {
                float t = r / (float) ratio;
                for (int c = 0; c < ch; c++) {
                    out.putFloat(prev[c] + (curr[c] - prev[c]) * t);
                }
            }

            // Tukar prev ← curr
            float[] tmp = prev;
            prev = curr;
            curr = tmp;
        }

        // Tulis bingkai terakhir
        for (int r = 0; r < ratio; r++) {
            for (int c = 0; c < ch; c++) out.putFloat(prev[c]);
        }
    }

    // ── Interpolasi linear 16-bit PCM ──

    private void upsample16(ByteBuffer in, ByteBuffer out, int ch, int frames) {
        short[] prev = new short[ch];
        short[] curr = new short[ch];

        for (int c = 0; c < ch; c++) prev[c] = in.getShort();

        for (int f = 1; f < frames; f++) {
            for (int c = 0; c < ch; c++) curr[c] = in.getShort();

            for (int r = 0; r < ratio; r++) {
                float t = r / (float) ratio;
                for (int c = 0; c < ch; c++) {
                    out.putShort((short) (prev[c] + (curr[c] - prev[c]) * t));
                }
            }

            short[] tmp = prev;
            prev = curr;
            curr = tmp;
        }

        for (int r = 0; r < ratio; r++) {
            for (int c = 0; c < ch; c++) out.putShort(prev[c]);
        }
    }
}
