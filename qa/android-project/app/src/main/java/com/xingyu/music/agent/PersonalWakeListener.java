package com.xingyu.music.agent;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * V138: offline personal wake recorder + VAD + MFCC/DTW matching.
 * Enrollment and background wake use precisely the same capture pipeline and microphone source order.
 * No speech-to-text or model service is used to decide the wake phrase.
 */
public final class PersonalWakeListener {
    public interface Trigger { void onTriggered(float similarity); }

    private static final int SAMPLE_RATE = 16000;
    private static final int FRAME = 320; // 20 ms; short two-syllable phrases must not lose their onset
    private static final int MIN_SPEECH_MS = 150;
    private static final int END_SILENCE_MS = 320;
    private static final int MAX_SEGMENT_MS = 2300;
    private static final int TRAIN_TIMEOUT_MS = 10000;
    private static final float BASE_RMS_GATE = .0042f;
    private static final float MAX_MATCH_THRESHOLD = .75f;
    private static final float MIN_MATCH_THRESHOLD = .63f;

    private final List<float[]> templates;
    private final Trigger trigger;
    private final Consumer<String> diagnostics;
    private volatile boolean running;
    private volatile AudioRecord record;

    public PersonalWakeListener(List<float[]> templates, Trigger trigger) {
        this(templates, trigger, null);
    }

    public PersonalWakeListener(List<float[]> templates, Trigger trigger, Consumer<String> diagnostics) {
        this.templates = templates == null ? new ArrayList<>() : new ArrayList<>(templates);
        this.trigger = trigger;
        this.diagnostics = diagnostics;
    }

    public void stop() {
        running = false;
        AudioRecord active = record;
        if (active != null) try { active.stop(); } catch (Throwable ignored) { }
    }

    /** Handles short words and keeps ~120ms of pre-roll, avoiding the V137 onset clipping. */
    static final class SpeechSegmenter {
        private final short[] preRoll = new short[FRAME * 6];
        private final short[] segment = new short[SAMPLE_RATE * MAX_SEGMENT_MS / 1000];
        private int prePos, preSize, segmentSize, hotCount, voiceFrames, silentFrames;
        private float noise = .0018f;
        private boolean speaking;
        private boolean detected;
        private float maxRms;

        /** Returns non-null only after a complete, sufficiently voiced utterance. */
        short[] accept(short[] data, int count) {
            if (count <= 0) return null;
            float rms = rms(data, count);
            maxRms = Math.max(maxRms, rms);
            float gate = Math.max(BASE_RMS_GATE, noise * 2.15f + .0015f);
            boolean hot = rms >= gate;
            if (!speaking) {
                if (!hot) noise = .96f * noise + .04f * rms;
                hotCount = hot ? hotCount + 1 : 0;
                if (hotCount >= 2) {
                    speaking = true;
                    detected = true;
                    voiceFrames = hotCount;
                    silentFrames = 0;
                    // Audio is already in the ring; copy it in chronological order including onset.
                    int start = (prePos - preSize + preRoll.length) % preRoll.length;
                    for (int i = 0; i < preSize; i++) append(preRoll[(start + i) % preRoll.length]);
                    append(data, count);
                }
            } else {
                append(data, count);
                if (hot) { voiceFrames++; silentFrames = 0; }
                else silentFrames++;
                boolean end = silentFrames * FRAME * 1000 / SAMPLE_RATE >= END_SILENCE_MS
                        || segmentSize * 1000 / SAMPLE_RATE >= MAX_SEGMENT_MS;
                if (end) {
                    // Keep a little tail silence for stable MFCC alignment; avoid 320ms of dead air.
                    int trim = Math.max(0, silentFrames * FRAME - FRAME * 3);
                    int used = Math.max(0, segmentSize - trim);
                    short[] candidate = voiceFrames * FRAME * 1000 / SAMPLE_RATE >= MIN_SPEECH_MS
                            && used >= SAMPLE_RATE * MIN_SPEECH_MS / 1000
                            ? Arrays.copyOf(segment, used) : null;
                    resetUtterance();
                    return candidate;
                }
            }
            if (!speaking) {
                for (int i = 0; i < count; i++) {
                    preRoll[prePos] = data[i];
                    prePos = (prePos + 1) % preRoll.length;
                    if (preSize < preRoll.length) preSize++;
                }
            }
            return null;
        }
        boolean hasDetectedSpeech() { return detected; }
        float maxRms() { return maxRms; }
        private void append(short[] src, int count) {
            int length = Math.min(count, segment.length - segmentSize);
            if (length > 0) { System.arraycopy(src, 0, segment, segmentSize, length); segmentSize += length; }
        }
        private void append(short sample) { if (segmentSize < segment.length) segment[segmentSize++] = sample; }
        private void resetUtterance() { speaking=false; segmentSize=0;hotCount=0;voiceFrames=0;silentFrames=0;preSize=0;prePos=0; }
    }

    /** Reports reason rather than converting every microphone or VAD failure to null. */
    public static final class CaptureResult {
        public final float[] features;
        public final String message;
        private CaptureResult(float[] features, String message) { this.features=features; this.message=message; }
        public boolean ok() { return features != null && features.length > 0; }
    }

    @SuppressLint("MissingPermission")
    private static AudioRecord openRecorder() {
        int min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return null;
        // Keep the training and always-on listener acoustic pipeline identical.
        for (int source : new int[]{MediaRecorder.AudioSource.MIC, MediaRecorder.AudioSource.VOICE_RECOGNITION}) {
            AudioRecord audio = null;
            try {
                audio = new AudioRecord(source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, FRAME * 8));
                if (audio.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("Uninitialized AudioRecord");
                audio.startRecording();
                if (audio.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("Recording not started");
                return audio;
            } catch (Throwable ignored) {
                if (audio != null) {
                    try { audio.stop(); } catch (Throwable ignoredStop) { }
                    try { audio.release(); } catch (Throwable ignoredRelease) { }
                }
            }
        }
        return null;
    }

    /** Background worker. Never holds an Activity or records audio to disk. */
    @SuppressLint("MissingPermission")
    public void runLoop() {
        if (running || templates.isEmpty()) return;
        running = true;
        AudioRecord audio = openRecorder();
        if (audio == null) {
            running = false;
            if (diagnostics != null) diagnostics.accept("后台麦克风启动失败 · 正在重试，请检查麦克风占用");
            return;
        }
        record = audio;
        if (diagnostics != null) diagnostics.accept("离线个人唤醒 · 麦克风监听中");
        SpeechSegmenter vad = new SpeechSegmenter();
        short[] frame = new short[FRAME];
        long lastHealthyAudioReport = SystemClock.elapsedRealtime();
        long samplesInWindow = 0L;
        float peakInWindow = 0f;
        try {
            while (running && !Thread.currentThread().isInterrupted()) {
                int read = audio.read(frame, 0, frame.length);
                if (read < 0) {
                    if (running && diagnostics != null)
                        diagnostics.accept("后台录音中断（" + read + "）· 正在重试");
                    break; // Do not spin endlessly on RECORD_ERROR/DEAD_OBJECT.
                }
                if (read == 0) continue;
                samplesInWindow += read;
                peakInWindow = Math.max(peakInWindow, rms(frame, read));
                // Status means actual AudioRecord reads, not simply an ongoing service notification.
                // Only aggregate counters leave this class; no PCM, transcript, or audio features.
                long now = SystemClock.elapsedRealtime();
                if (now - lastHealthyAudioReport >= 12000L) {
                    if (diagnostics != null) diagnostics.accept(String.format(java.util.Locale.US,
                            "音频采样正常 · %.1f 秒 / 峰值 %.3f", samplesInWindow / (float) SAMPLE_RATE, peakInWindow));
                    lastHealthyAudioReport = now;
                    samplesInWindow = 0L;
                    peakInWindow = 0f;
                }
                short[] utterance = vad.accept(frame, read);
                if (utterance != null) evaluate(utterance);
            }
        } finally {
            try { audio.stop(); } catch (Throwable ignored) { }
            try { audio.release(); } catch (Throwable ignored) { }
            if (record == audio) record = null;
            running = false;
        }
    }

    private void evaluate(short[] pcm) {
        float[] feat = PersonalWakeFeatureExtractor.extract(pcm, pcm.length);
        if (feat.length < PersonalWakeFeatureExtractor.FEATURE_DIM * 5) return;
        float best = -1f;
        ArrayList<float[]> valid = new ArrayList<>();
        for (float[] template : templates) {
            if (template == null || template.length < PersonalWakeFeatureExtractor.FEATURE_DIM * 5) continue;
            valid.add(template);
            float ratio = frameCount(feat) / (float)Math.max(1, frameCount(template));
            if (ratio < .52f || ratio > 1.88f) continue;
            best = Math.max(best, dtwSimilarity(feat, template, 8));
        }
        float threshold = MAX_MATCH_THRESHOLD;
        if (valid.size() >= 2) {
            float intraMin = 1f;
            for (int i = 0; i < valid.size(); i++) {
                for (int j = i + 1; j < valid.size(); j++)
                    intraMin = Math.min(intraMin, dtwSimilarity(valid.get(i), valid.get(j), 8));
            }
            threshold = Math.max(MIN_MATCH_THRESHOLD, Math.min(MAX_MATCH_THRESHOLD, intraMin - .055f));
        }
        // Diagnostic only: V138's feature extractor, thresholds and match decision stay IDENTICAL.
        // Report whether AudioRecord heard a candidate or the saved template rejected it.
        // Audio, transcription and raw features are never logged or persisted.
        if (best >= threshold && trigger != null) trigger.onTriggered(best);
        else if (diagnostics != null) {
            if (best < 0f) diagnostics.accept("检测到声音，但语音长度与模板不匹配 · 请按训练时的语速说唤醒词");
            else diagnostics.accept(String.format(java.util.Locale.US,
                    "检测到声音 · 匹配 %.2f / 阈值 %.2f · 未触发", best, threshold));
        }
    }

    /** Blocking off-UI training; caller can cancel, and feedback begins AFTER microphone is listening. */
    @SuppressLint("MissingPermission")
    public static CaptureResult captureTemplate(Consumer<String> feedback, AtomicBoolean cancelled) {
        if (cancelled != null && cancelled.get()) return new CaptureResult(null, "训练已取消");
        AudioRecord audio = openRecorder();
        if (audio == null) return new CaptureResult(null, "麦克风未启动：请检查其他录音应用、麦克风权限或系统隐私开关");
        SpeechSegmenter vad = new SpeechSegmenter();
        short[] frame = new short[FRAME];
        long deadline = SystemClock.elapsedRealtime() + TRAIN_TIMEOUT_MS;
        if (feedback != null) feedback.accept("麦克风已就绪 · 现在请清晰说出唤醒词");
        boolean voiceNotified = false;
        try {
            while (SystemClock.elapsedRealtime() < deadline && (cancelled == null || !cancelled.get())) {
                int read = audio.read(frame, 0, frame.length);
                if (read < 0) return new CaptureResult(null, "录音中断（AudioRecord 错误 " + read + "），请重试");
                if (read == 0) continue;
                short[] phrase = vad.accept(frame, read);
                if (vad.hasDetectedSpeech() && !voiceNotified) {
                    voiceNotified = true;
                    if (feedback != null) feedback.accept("已检测到声音 · 正在收集完整唤醒词");
                }
                if (phrase != null) {
                    float[] f = PersonalWakeFeatureExtractor.extract(phrase, phrase.length);
                    if (f.length >= PersonalWakeFeatureExtractor.FEATURE_DIM * 5)
                        return new CaptureResult(f, "录入成功");
                    return new CaptureResult(null, "检测到声音，但语音特征不足 · 请放慢语速再试");
                }
            }
            if (cancelled != null && cancelled.get()) return new CaptureResult(null, "训练已取消");
            if (voiceNotified) return new CaptureResult(null, "检测到声音但太短或不完整 · 说完整唤醒词后稍作停顿");
            return new CaptureResult(null, vad.maxRms() < .0028f
                    ? "麦克风音量过低或录到静音 · 请靠近手机并检查麦克风占用"
                    : "未检测到完整唤醒词 · 请安静环境下放慢语速");
        } catch (Throwable e) {
            return new CaptureResult(null, "录音异常：" + e.getClass().getSimpleName());
        } finally {
            try { audio.stop(); } catch (Throwable ignored) { }
            try { audio.release(); } catch (Throwable ignored) { }
        }
    }

    /** Compatibility with callers using the earlier API. */
    public static float[] recordOneTemplate() { return captureTemplate(null, null).features; }

    public static float templateSimilarity(float[] a, float[] b) { return dtwSimilarity(a, b, 7); }

    private static int frameCount(float[] f) { return f.length / PersonalWakeFeatureExtractor.FEATURE_DIM; }

    private static float dtwSimilarity(float[] a, float[] b, int band) {
        int d = PersonalWakeFeatureExtractor.FEATURE_DIM;
        int na = frameCount(a), nb = frameCount(b);
        if (na == 0 || nb == 0) return -1f;
        float[][] aa = normalizeFrames(a, na, d), bb = normalizeFrames(b, nb, d);
        float inf = 1e9f;
        float[] prev = new float[nb + 1], cur = new float[nb + 1];
        Arrays.fill(prev, inf); prev[0] = 0f;
        int effectiveBand = Math.max(band, Math.abs(na - nb) + 2);
        for (int i = 1; i <= na; i++) {
            Arrays.fill(cur, inf);
            int from = Math.max(1, i - effectiveBand), to = Math.min(nb, i + effectiveBand);
            for (int j = from; j <= to; j++) {
                float cos = cosine(aa[i-1], bb[j-1]);
                float cost = 1f - Math.max(-1f, Math.min(1f, cos));
                cur[j] = cost + Math.min(prev[j], Math.min(cur[j-1], prev[j-1]));
            }
            float[] swap = prev; prev = cur; cur = swap;
        }
        float distance = prev[nb] / Math.max(1, na + nb);
        return Math.max(0f, Math.min(1f, 1f - distance));
    }

    private static float[][] normalizeFrames(float[] flat, int frames, int d) {
        float[][] out = new float[frames][d];
        for (int t=0;t<frames;t++) {
            float norm = 0f;
            for (int k=0;k<d;k++) { float v = flat[t*d+k]; out[t][k] = v; norm += v*v; }
            norm = (float)Math.sqrt(Math.max(1e-8f, norm));
            for (int k=0;k<d;k++) out[t][k] /= norm;
        }
        return out;
    }

    private static float cosine(float[] a, float[] b) {
        float dot = 0f;
        for (int i=0;i<a.length;i++) dot += a[i]*b[i];
        return dot;
    }

    private static float rms(short[] data, int n) {
        if (n <= 0) return 0f;
        double sum = 0d;
        for (int i=0;i<n;i++) { double v = data[i] / 32768d; sum += v*v; }
        return (float)Math.sqrt(sum / n);
    }
}
