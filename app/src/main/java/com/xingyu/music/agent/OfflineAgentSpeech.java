package com.xingyu.music.agent;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Local Chinese fallback. PCM is consumed in memory, never saved or sent to the model provider. */
public final class OfflineAgentSpeech {
    public interface Callback {
        void onReady();
        default void onPhase(String phase) { }
        void onLevel(float level);
        void onPartial(String text);
        void onResult(String text);
        void onError(String message);
    }
    private static final String MODEL_NAME = "vosk-model-small-cn-0.22";
    private static Model sharedModel;
    private final Context context;
    private final Callback callback;
    private final boolean continuous;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private volatile AudioRecord record;
    private Thread worker;

    public OfflineAgentSpeech(Context context, boolean continuous, Callback callback) {
        this.context = context.getApplicationContext();
        this.continuous = continuous;
        this.callback = callback;
    }
    public void start() {
        if (worker != null || cancelled) return;
        worker = new Thread(this::run, "Lunaxy-Local-Chinese-ASR");
        worker.start();
    }
    public void stop() {
        cancelled = true;
        AudioRecord r = record;
        if (r != null) try { r.stop(); } catch (RuntimeException ignored) { }
    }
    /** Only call from a worker thread. Used to acknowledge actual microphone release. */
    public boolean awaitStopped(long timeoutMs) {
        Thread t = worker;
        if (t != null) try { t.join(timeoutMs); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return t == null || !t.isAlive();
    }
    private void post(Runnable action) { main.post(() -> { if (!cancelled) action.run(); }); }

    @SuppressLint("MissingPermission")
    private void run() {
        AudioRecord audio = null;
        Recognizer decoder = null;
        String finalText = null, failure = null;
        String stage = "加载中文离线模型";
        try {
            post(()->callback.onPhase("模型准备 / 首次可能需要解压"));
            Model model = loadModel(context);
            if (cancelled) return;
            stage = "初始化 Vosk 识别器";
            post(()->callback.onPhase("Vosk 模型已加载，准备识别器"));
            decoder = new Recognizer(model, 16000f);
            stage = "获取 16kHz 麦克风";
            post(()->callback.onPhase("准备 16kHz AudioRecord 麦克风"));
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) throw new IllegalStateException("不支持 16kHz 麦克风录音");
            audio = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, 8192));
            record = audio;
            if (cancelled) return;
            if (audio.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("麦克风初始化失败");
            stage = "启动录音";
            audio.startRecording();
            if (audio.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("麦克风未开始录音");
            post(callback::onReady);
            short[] pcm = new short[2048];
            long start = SystemClock.elapsedRealtime();
            boolean heard = false;
            String lastPartial = "";
            stage = "读取麦克风 PCM / Vosk 推理";
            while (!cancelled) {
                int read = audio.read(pcm, 0, pcm.length);
                if (cancelled) break;
                if (read <= 0) throw new IllegalStateException("录音读取失败：" + read);
                double energy = 0;
                for (int i = 0; i < read; i++) { double v = pcm[i] / 32768d; energy += v * v; }
                final float level = Math.min(1f, (float)Math.sqrt(energy / read) * 14f);
                post(() -> callback.onLevel(level));
                if (decoder.acceptWaveForm(pcm, read)) {
                    String text = text(decoder.getResult(), "text");
                    if (!text.isEmpty()) {
                        heard = true;
                        if (!continuous) { finalText = text; break; }
                        post(() -> callback.onResult(text));
                    }
                } else {
                    String partial = text(decoder.getPartialResult(), "partial");
                    if (!partial.isEmpty()) heard = true;
                    if (!partial.equals(lastPartial)) {
                        lastPartial = partial;
                        post(() -> callback.onPartial(partial));
                    }
                }
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (!continuous && ((!heard && elapsed >= 12000L) || elapsed >= 30000L)) {
                    finalText = text(decoder.getFinalResult(), "text");
                    break;
                }
            }
        } catch (Throwable e) {
            failure = e instanceof SecurityException ? "麦克风权限未授予"
                    : stage + "失败 · " + e.getClass().getSimpleName();
            android.util.Log.w("LunaxyVoice", "Local Chinese ASR failed", e);
        } finally {
            if (audio != null) {
                try { audio.stop(); } catch (RuntimeException ignored) { }
                audio.release();
            }
            record = null;
            if (decoder != null) decoder.close();
        }
        // One-shot callbacks run after release(), so resuming wake cannot steal this recorder.
        final String result = finalText, error = failure;
        if (error != null) post(() -> callback.onError(error));
        else if (!continuous && result != null) post(() -> callback.onResult(result));
    }
    private static String text(String json, String key) {
        try {
            return new JSONObject(json).optString(key, "")
                    .replaceAll("(?<=\\p{IsHan})\\s+(?=\\p{IsHan})", "").trim();
        }
        catch (Exception e) { return ""; }
    }
    private static synchronized Model loadModel(Context context) throws Exception {
        if (sharedModel != null) return sharedModel;
        File base = new File(context.getNoBackupFilesDir(), "agent-speech-cn-0.22");
        File model = new File(base, MODEL_NAME);
        File marker = new File(base, "complete");
        if (!marker.isFile()) {
            if (!base.isDirectory() && !base.mkdirs()) throw new IllegalStateException("模型目录无法创建");
            try (InputStream asset = context.getAssets().open("agent-speech/" + MODEL_NAME + ".zip");
                 ZipInputStream zip = new ZipInputStream(asset)) {
                ZipEntry entry;
                byte[] buffer = new byte[65536];
                while ((entry = zip.getNextEntry()) != null) {
                    File out = new File(base, entry.getName());
                    if (!out.getCanonicalPath().startsWith(base.getCanonicalPath() + File.separator))
                        throw new IllegalStateException("非法模型路径");
                    if (entry.isDirectory()) { if (!out.isDirectory() && !out.mkdirs()) throw new IllegalStateException("模型目录无法创建"); }
                    else {
                        File parent = out.getParentFile();
                        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IllegalStateException("模型目录无法创建");
                        try (FileOutputStream stream = new FileOutputStream(out)) {
                            int n; while ((n = zip.read(buffer)) != -1) stream.write(buffer, 0, n);
                        }
                    }
                }
            }
        }
        // A partial extraction never becomes valid; a failed model load is retried next session.
        sharedModel = new Model(model.getAbsolutePath());
        if (!marker.isFile()) marker.createNewFile();
        return sharedModel;
    }
}
