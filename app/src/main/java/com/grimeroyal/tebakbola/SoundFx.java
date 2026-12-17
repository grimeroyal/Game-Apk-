package com.grimeroyal.tebakbola;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;

/**
 * Efek suara yang disintesis langsung (tanpa file audio):
 * nada naik ceria untuk tebakan benar, nada turun berdengung untuk salah.
 */
final class SoundFx {

    static final int RATE = 22050;

    private AudioTrack correct, wrong;

    void playCorrect() {
        if (correct == null) correct = build(correctPcm());
        play(correct);
    }

    void playWrong() {
        if (wrong == null) wrong = build(wrongPcm());
        play(wrong);
    }

    void release() {
        if (correct != null) correct.release();
        if (wrong != null) wrong.release();
        correct = wrong = null;
    }

    // ------------------------------------------------------------ sintesis

    /** Arpeggio naik C5-E5-G5-C6. */
    static short[] correctPcm() {
        float[] freqs = {523.25f, 659.25f, 783.99f, 1046.5f};
        int[] durMs = {90, 90, 90, 320};
        int total = 0;
        for (int d : durMs) total += samples(d);
        short[] out = new short[total];
        int pos = 0;
        for (int i = 0; i < freqs.length; i++) {
            int n = samples(durMs[i]);
            for (int k = 0; k < n; k++) {
                double t = k / (double) RATE;
                double ph = 2 * Math.PI * freqs[i] * t;
                double v = Math.sin(ph) + 0.3 * Math.sin(2 * ph) + 0.1 * Math.sin(3 * ph);
                out[pos + k] = (short) (v / 1.4 * envelope(k, n) * 0.6 * Short.MAX_VALUE);
            }
            pos += n;
        }
        return out;
    }

    /** Dua nada rendah menurun dengan bunyi kasar (gelombang kotak lembut). */
    static short[] wrongPcm() {
        float[] fStart = {311f, 233f};
        float[] fEnd = {294f, 185f};
        int[] durMs = {180, 420};
        int total = 0;
        for (int d : durMs) total += samples(d);
        short[] out = new short[total];
        int pos = 0;
        for (int i = 0; i < durMs.length; i++) {
            int n = samples(durMs[i]);
            double phase = 0;
            for (int k = 0; k < n; k++) {
                double f = fStart[i] + (fEnd[i] - fStart[i]) * k / (double) n;
                phase += 2 * Math.PI * f / RATE;
                // deret Fourier gelombang kotak (harmonik ganjil) dibatasi agar tidak terlalu tajam
                double v = Math.sin(phase) + Math.sin(3 * phase) / 3 + Math.sin(5 * phase) / 5
                        + Math.sin(7 * phase) / 7;
                out[pos + k] = (short) (v / 1.3 * envelope(k, n) * 0.55 * Short.MAX_VALUE);
            }
            pos += n;
        }
        return out;
    }

    private static int samples(int ms) {
        return RATE * ms / 1000;
    }

    /** Attack singkat lalu meluruh, supaya tidak ada bunyi "klik". */
    private static double envelope(int k, int n) {
        int attack = RATE * 6 / 1000;
        double a = k < attack ? k / (double) attack : 1.0;
        double decay = Math.pow(1.0 - k / (double) n, 1.5);
        return a * decay;
    }

    // ------------------------------------------------------------ pemutaran

    @SuppressWarnings("deprecation")
    private static AudioTrack build(short[] pcm) {
        try {
            AudioTrack t;
            int bytes = pcm.length * 2;
            if (Build.VERSION.SDK_INT >= 23) {
                t = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(RATE)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(bytes)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();
            } else {
                t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, bytes, AudioTrack.MODE_STATIC);
            }
            t.write(pcm, 0, pcm.length);
            return t;
        } catch (RuntimeException e) {
            return null; // perangkat tanpa audio: main tanpa suara
        }
    }

    private static void play(AudioTrack t) {
        if (t == null) return;
        try {
            if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.stop();
            t.reloadStaticData();
            t.play();
        } catch (RuntimeException ignored) {
            // abaikan kegagalan audio
        }
    }
}
