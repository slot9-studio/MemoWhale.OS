package com.ryuulee.memowhale;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 纯代码 8-bit 芯片音效合成器（DevCatSfx · 零音频素材、+0 KB 包体）。
 *
 * <p>使用 Android 原生 {@link AudioTrack}（22050 Hz 单声道 PCM16）在独立后台线程实时合成复古方波 /
 * 三角波 / 噪点脉冲，绝不卡主线程，且在回忆册「⚙ 开关」页提供全局静音开关（默认开启）。</p>
 */
public final class DevCatSfx {

    private static final int SAMPLE_RATE = 22050;
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static volatile long lastTypeTickMs = 0L;

    private DevCatSfx() { }

    /** 轻点互动 / 按钮清脆 8-bit 气泡叮咚声。 */
    public static void playTap(Context ctx) {
        if (!isEnabled(ctx)) return;
        playAsync(() -> synthNotes(new double[]{ 659.25, 987.77 }, new int[]{ 38, 55 }, 0, 0.22));
    }

    /** 长按摸头：温柔三角波呼噜脉动 + 闪烁小和弦。 */
    public static void playPurr(Context ctx) {
        if (!isEnabled(ctx)) return;
        playAsync(() -> {
            int purrLen = ms(210);
            int chimeLen = ms(150);
            short[] out = new short[purrLen + chimeLen];
            // 柔和三角波呼噜（低频 165Hz + 22Hz 颤音）
            for (int i = 0; i < purrLen; i++) {
                double t = i / (double) SAMPLE_RATE;
                double env = Math.sin(Math.PI * i / (double) purrLen);
                double trem = 0.65 + 0.35 * Math.sin(2.0 * Math.PI * 22.0 * t);
                double wave = triangle(165.0 * t) * 0.7 + triangle(330.0 * t) * 0.3;
                out[i] = clamp16(wave * env * trem * 0.24);
            }
            // 末尾两声甜甜小铃音（A5 -> E6）
            short[] chime = synthNotes(new double[]{ 880.0, 1318.5 }, new int[]{ 65, 85 }, 1, 0.20);
            int copy = Math.min(chimeLen, chime.length);
            System.arraycopy(chime, 0, out, purrLen, copy);
            return out;
        });
    }

    /** 双指捏合 / 衣橱换装：魔法变身上升琶音（C5 → E5 → G5 → C6）。 */
    public static void playOutfitSwap(Context ctx) {
        if (!isEnabled(ctx)) return;
        playAsync(() -> synthNotes(
                new double[]{ 523.25, 659.25, 783.99, 1046.50 },
                new int[]{ 52, 52, 52, 135 },
                0, 0.22));
    }

    /** 快速连戳抓包：俏皮急速下滑嘟嘟声。 */
    public static void playCaught(Context ctx) {
        if (!isEnabled(ctx)) return;
        playAsync(() -> synthNotes(
                new double[]{ 1174.66, 880.0, 622.25 },
                new int[]{ 45, 45, 90 },
                0, 0.22));
    }

    /** 解锁成就 / 抽到每日猫猫签 / 存成备忘：5 音复古小号角。 */
    public static void playUnlock(Context ctx) {
        if (!isEnabled(ctx)) return;
        playAsync(() -> synthNotes(
                new double[]{ 523.25, 659.25, 783.99, 1046.50, 1318.51 },
                new int[]{ 55, 55, 55, 75, 165 },
                0, 0.23));
    }

    /** 复古 RPG 对话打字机轻哒声（自动节流 70ms，不刺耳）。 */
    public static void playTypeTick(Context ctx, boolean eerie) {
        if (!isEnabled(ctx)) return;
        long now = System.currentTimeMillis();
        if (now - lastTypeTickMs < 70L) return;
        lastTypeTickMs = now;
        final double freq = eerie ? 195.0 : 587.33;
        final int wave = eerie ? 0 : 1;
        playAsync(() -> synthNotes(new double[]{ freq }, new int[]{ 20 }, wave, eerie ? 0.13 : 0.10));
    }

    /** 黑化 99% / Lv.15 病娇亮刀：低频双心跳脉冲 + 极短复古电流噪点。 */
    public static void playYanderePulse(Context ctx) {
        if (!isEnabled(ctx)) return;
        playAsync(() -> {
            int total = ms(440);
            short[] out = new short[total];
            int b1End = ms(110);
            int b2Start = ms(150);
            int b2End = ms(270);
            int staticStart = ms(290);
            int seed = 0x5A17BEEF;
            for (int i = 0; i < total; i++) {
                double t = i / (double) SAMPLE_RATE;
                double sample = 0.0;
                if (i < b1End) {
                    double p = i / (double) b1End;
                    double f = 88.0 - 38.0 * p;
                    sample = Math.sin(2.0 * Math.PI * f * t) * Math.sin(Math.PI * p) * 0.42;
                } else if (i >= b2Start && i < b2End) {
                    double p = (i - b2Start) / (double) (b2End - b2Start);
                    double f = 76.0 - 32.0 * p;
                    sample = Math.sin(2.0 * Math.PI * f * t) * Math.sin(Math.PI * p) * 0.36;
                } else if (i >= staticStart) {
                    // 轻量 bit-crushed 滋啦电流底噪
                    if ((i & 3) == 0) seed = seed * 1664525 + 1013904223;
                    double noise = ((seed >> 16) & 0xFF) / 128.0 - 1.0;
                    double p = (i - staticStart) / (double) (total - staticStart);
                    sample = noise * (1.0 - p) * 0.12;
                }
                out[i] = clamp16(sample);
            }
            return out;
        });
    }

    private static boolean isEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            return DevCatMeta.isSfxEnabled(ctx);
        } catch (Throwable t) {
            return false;
        }
    }

    private interface PcmProducer {
        short[] produce();
    }

    private static void playAsync(final PcmProducer producer) {
        EXEC.execute(() -> {
            AudioTrack track = null;
            try {
                short[] pcm = producer.produce();
                if (pcm == null || pcm.length == 0) return;
                int bytes = pcm.length * 2;
                if (Build.VERSION.SDK_INT >= 21) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    AudioFormat fmt = new AudioFormat.Builder()
                            .setSampleRate(SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build();
                    track = new AudioTrack(attrs, fmt, bytes, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE);
                } else {
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, SAMPLE_RATE,
                            AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                            bytes, AudioTrack.MODE_STATIC);
                }
                if (track.getState() != AudioTrack.STATE_INITIALIZED) return;
                track.write(pcm, 0, pcm.length);
                track.play();
                long waitMs = Math.max(40L, (pcm.length * 1000L) / SAMPLE_RATE + 25L);
                Thread.sleep(waitMs);
            } catch (Throwable ignored) {
                // 无声卡环境 / 快速退出时静默兜底，绝不崩溃
            } finally {
                if (track != null) {
                    try { track.stop(); } catch (Throwable ignored) { }
                    try { track.release(); } catch (Throwable ignored) { }
                }
            }
        });
    }

    /** waveType: 0 = 25% 占空比复古方波（红白机音色）, 1 = 柔和三角波。 */
    private static short[] synthNotes(double[] freqs, int[] durationsMs, int waveType, double gain) {
        int total = 0;
        for (int d : durationsMs) total += ms(d);
        short[] out = new short[total];
        int pos = 0;
        for (int n = 0; n < freqs.length && n < durationsMs.length; n++) {
            int len = ms(durationsMs[n]);
            double f = freqs[n];
            for (int i = 0; i < len && pos < total; i++, pos++) {
                double t = i / (double) SAMPLE_RATE;
                double p = i / (double) len;
                // 极短起音 + 线性渐弱，避免爆音咔哒声
                double env = (p < 0.08) ? (p / 0.08) : (1.0 - (p - 0.08) / 0.92);
                double phase = (f * t) % 1.0;
                double w = (waveType == 0) ? (phase < 0.25 ? 1.0 : -1.0) : triangle(phase);
                out[pos] = clamp16(w * env * gain);
            }
        }
        return out;
    }

    private static double triangle(double phase) {
        double p = phase - Math.floor(phase);
        return (p < 0.5) ? (4.0 * p - 1.0) : (3.0 - 4.0 * p);
    }

    private static int ms(int millis) {
        return Math.max(1, (SAMPLE_RATE * millis) / 1000);
    }

    private static short clamp16(double v) {
        int s = (int) Math.round(v * 32767.0);
        if (s > 32767) return 32767;
        if (s < -32768) return -32768;
        return (short) s;
    }
}
