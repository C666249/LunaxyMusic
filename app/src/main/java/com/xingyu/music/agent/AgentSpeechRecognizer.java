package com.xingyu.music.agent;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * Compatibility-first speech input for Lunaxy Agent.
 *
 * The old implementation preferred Android's on-device recognizer and forced zh-CN. On devices
 * whose local recognizer exists but has no Chinese language pack (notably some OEM builds), that
 * immediately produces SpeechRecognizer error 12/13. This controller deliberately starts with the
 * vendor/system recognition service and progressively relaxes the language constraint. On-device
 * recognition is attempted last before the bundled local Chinese engine. A silent provider is
 * bounded by a watchdog; each provider attempt has its own callback generation.
 */
public final class AgentSpeechRecognizer {
    public interface Callback {
        void onState(String label);
        void onListening(boolean listening);
        void onLevel(float level);
        void onPartial(String text);
        void onFinal(String text);
        void onFailure(String friendlyMessage, int errorCode);
    }

    private static final int ERROR_LANGUAGE_NOT_SUPPORTED = 12;
    private static final int ERROR_LANGUAGE_UNAVAILABLE = 13;
    private static final int ERROR_CANNOT_CHECK_SUPPORT = 14;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Callback callback;
    private SpeechRecognizer recognizer;
    private int attempt;
    private int attemptGeneration;
    private OfflineAgentSpeech offline;
    private volatile OfflineAgentSpeech stoppingOffline;
    private Runnable watchdog;
    private Runnable offlineStartupTimeout;
    private int generation;
    private boolean cancelled;
    private boolean deliveredFinal;
    private final boolean preferLocalFirst;
    private boolean localAttempted;

    public AgentSpeechRecognizer(Context context, Callback callback) {
        this(context,callback,false); // Compatibility with existing harness and external entry points.
    }
    public AgentSpeechRecognizer(Context context, Callback callback, boolean preferLocalFirst) {
        this.context = context;
        this.callback = callback;
        this.preferLocalFirst=preferLocalFirst;
    }

    public void start() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::start);
            return;
        }
        cancel();
        cancelled = false;
        deliveredFinal = false;
        attempt = 0;
        localAttempted=false;
        generation++;
        if(preferLocalFirst)startOffline(generation);
        else startAttempt(generation, 0L);
    }

    public void cancel() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(this::cancel);
            return;
        }
        cancelled = true;
        generation++;
        clearOfflineStartupTimeout();
        OfflineAgentSpeech local = offline; offline = null;
        if (local != null) { stoppingOffline = local; local.stop(); }
        destroyRecognizer();
    }

    public boolean awaitStopped(long timeoutMs) {
        OfflineAgentSpeech local = stoppingOffline;
        return local == null || local.awaitStopped(timeoutMs);
    }

    private void startAttempt(int token, long delayMs) {
        main.postDelayed(() -> {
            if (cancelled || token != generation || deliveredFinal) return;
            destroyRecognizer();
            boolean onDevice = attempt >= 3;
            try {
                if (onDevice) {
                    if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                        failExhausted(ERROR_LANGUAGE_UNAVAILABLE);
                        return;
                    }
                    recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
                } else {
                    if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                        // A local recognizer can exist even when the system service probe says false.
                        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                            attempt = 3;
                            startAttempt(token, 120L);
                            return;
                        }
                        failExhausted(SpeechRecognizer.ERROR_CLIENT);
                        return;
                    }
                    recognizer = SpeechRecognizer.createSpeechRecognizer(context);
                }
                final int listenerToken = token;
                final int listenerAttempt = attemptGeneration;
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {
                        if (!(valid(listenerToken) && listenerAttempt == attemptGeneration)) return;
                        armWatchdog(token, 35000L);
                        if (callback != null) { callback.onState("正在听 · 说完后自动发送"); callback.onListening(true); }
                    }
                    @Override public void onBeginningOfSpeech() { }
                    @Override public void onRmsChanged(float rmsdB) {
                        if (!(valid(listenerToken) && listenerAttempt == attemptGeneration) || callback == null) return;
                        float level = Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f));
                        callback.onLevel(level);
                    }
                    @Override public void onBufferReceived(byte[] buffer) { }
                    @Override public void onEndOfSpeech() {
                        if (valid(listenerToken) && listenerAttempt == attemptGeneration && callback != null) callback.onState("正在识别你的声音");
                    }
                    @Override public void onError(int error) {
                        if (!(valid(listenerToken) && listenerAttempt == attemptGeneration)) return;
                        if (callback != null) callback.onListening(false);
                        handleError(listenerToken, error);
                    }
                    @Override public void onResults(Bundle results) {
                        if (!(valid(listenerToken) && listenerAttempt == attemptGeneration)) return;
                        ArrayList<String> values = results == null ? null
                                : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        String text = values == null || values.isEmpty() || values.get(0) == null ? "" : values.get(0).trim();
                        if (text.isEmpty()) {
                            if (callback != null) callback.onListening(false);
                            handleError(listenerToken, SpeechRecognizer.ERROR_NO_MATCH);
                            return;
                        }
                        deliveredFinal = true;
                        destroyRecognizer();
                        if (callback != null) { callback.onListening(false); callback.onFinal(text); }
                    }
                    @Override public void onPartialResults(Bundle partialResults) {
                        if (!(valid(listenerToken) && listenerAttempt == attemptGeneration) || callback == null) return;
                        ArrayList<String> values = partialResults == null ? null
                                : partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (values != null && !values.isEmpty()) callback.onPartial(values.get(0));
                    }
                    @Override public void onEvent(int eventType, Bundle params) { }
                });

                Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 620L);
                if (attempt == 0 || onDevice) {
                    request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
                    request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN");
                } else if (attempt == 2) {
                    // Some OEM recognition services still accept Locale.toString() rather than BCP-47.
                    request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh_CN");
                }
                // Do NOT set EXTRA_PREFER_OFFLINE here. It is the source of error 12/13 on many
                // devices with an installed on-device recognizer but no Chinese language pack.
                if (callback != null && attempt > 0) callback.onState("正在切换语音兼容模式 " + (attempt + 1));
                armWatchdog(token, 6000L);
                recognizer.startListening(request);
            } catch (Throwable e) {
                handleError(token, SpeechRecognizer.ERROR_CLIENT);
            }
        }, delayMs);
    }

    private boolean valid(int token) {
        return !cancelled && !deliveredFinal && token == generation;
    }

    private void handleError(int token, int error) {
        destroyRecognizer();
        if (!valid(token)) return;
        boolean languageProblem = error == ERROR_LANGUAGE_NOT_SUPPORTED
                || error == ERROR_LANGUAGE_UNAVAILABLE || error == ERROR_CANNOT_CHECK_SUPPORT;
        boolean serviceProblem = error == SpeechRecognizer.ERROR_CLIENT
                || error == SpeechRecognizer.ERROR_SERVER
                || error == 11 /* ERROR_SERVER_DISCONNECTED */
                || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                || error == SpeechRecognizer.ERROR_NETWORK
                || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT;
        if ((languageProblem || serviceProblem) && attempt < 3) {
            attempt++;
            if (callback != null) callback.onState(languageProblem
                    ? "当前识别器不支持中文 · 正在自动换兼容模式"
                    : "语音服务暂时不可用 · 正在自动重试");
            startAttempt(token, error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 520L : 220L);
            return;
        }
        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            deliveredFinal = true;
            if (callback != null) callback.onFailure("没有听清楚，再说一次即可", error);
            return;
        }
        failExhausted(error);
    }

    private void failExhausted(int error) {
        destroyRecognizer();
        if (cancelled || deliveredFinal) return;
        if (error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS && !localAttempted) {
            startOffline(generation);
            return;
        }
        deliveredFinal = true;
        if (callback == null) return;
        String message;
        if (error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE) {
            message = "系统语音服务没有可用的中文识别模型";
        } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            message = "麦克风权限未授予";
        } else if (error == SpeechRecognizer.ERROR_AUDIO) {
            message = "麦克风正被其他功能占用";
        } else {
            message = localAttempted ? "离线和系统中文语音识别均不可用，请打开语音诊断" : "系统语音识别暂时不可用";
        }
        callback.onFailure(message, error);
    }

    private void armWatchdog(int token, long timeoutMs) {
        if (watchdog != null) main.removeCallbacks(watchdog);
        final int id = attemptGeneration;
        watchdog = () -> {
            if (valid(token) && id == attemptGeneration) handleError(token, SpeechRecognizer.ERROR_CLIENT);
        };
        main.postDelayed(watchdog, timeoutMs);
    }

    private void startOffline(int token) {
        if (!valid(token)) return;
        localAttempted=true;
        if (callback != null) callback.onState("正在准备本地中文识别 · 首次需要加载模型（可查看语音诊断）");
        offline = new OfflineAgentSpeech(context, false, new OfflineAgentSpeech.Callback() {
            @Override public void onReady() {
                if (valid(token) && callback != null) {
                    clearOfflineStartupTimeout();
                    callback.onState("本地中文识别 · 请说话"); callback.onListening(true);
                }
            }
            @Override public void onLevel(float level) { if (valid(token) && callback != null) callback.onLevel(level); }
            @Override public void onPartial(String text) { if (valid(token) && callback != null) callback.onPartial(text); }
            @Override public void onResult(String text) {
                if (!valid(token)) return;
                clearOfflineStartupTimeout();
                deliveredFinal = true; offline = null;
                if (callback != null) { callback.onListening(false); callback.onFinal(text); }
            }
            @Override public void onError(String message) {
                if (!valid(token)) return;
                clearOfflineStartupTimeout();
                offline = null;
                if (preferLocalFirst) {
                    if (callback != null) { callback.onListening(false);callback.onState("离线识别未就绪，尝试系统语音服务"); }
                    attempt = 0;
                    startAttempt(token, 0L);
                } else {
                    deliveredFinal = true;
                    if (callback != null) { callback.onListening(false); callback.onFailure(message, SpeechRecognizer.ERROR_AUDIO); }
                }
            }
        });
        offline.start();
        offlineStartupTimeout = () -> {
            if (!valid(token) || offline == null) return;
            OfflineAgentSpeech stalled = offline;
            offline = null;
            stoppingOffline = stalled;
            stalled.stop();
            if (callback != null) callback.onState("正在释放未就绪的本地录音");
            new Thread(() -> {
                boolean released = stalled.awaitStopped(4000L);
                main.post(() -> {
                    if (!valid(token)) return;
                    if (released && preferLocalFirst) {
                        attempt = 0;
                        startAttempt(token, 0L);
                    } else {
                        deliveredFinal = true;
                        if (callback != null) {
                            callback.onListening(false);
                            callback.onFailure("本地识别初始化超时，再点麦克风重试", SpeechRecognizer.ERROR_CLIENT);
                        }
                    }
                });
            }, "Lunaxy-OfflineSpeech-Timeout").start();
        };
        main.postDelayed(offlineStartupTimeout, 13000L);
    }

    private void clearOfflineStartupTimeout() {
        if (offlineStartupTimeout == null) return;
        main.removeCallbacks(offlineStartupTimeout);
        offlineStartupTimeout = null;
    }

    private void destroyRecognizer() {
        attemptGeneration++; // invalidate old listeners BEFORE cancel() can send ERROR_CLIENT
        if (watchdog != null) { main.removeCallbacks(watchdog); watchdog = null; }
        SpeechRecognizer old = recognizer;
        recognizer = null;
        if (old == null) return;
        try { old.cancel(); } catch (Throwable ignored) { }
        try { old.destroy(); } catch (Throwable ignored) { }
    }
}
