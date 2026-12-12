package com.xingyu.music.agent;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import com.xingyu.music.MainActivity;
import com.xingyu.music.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Lunaxy Agent wake service.
 *
 * Two modes are selected automatically:
 * 1) With >=2 enrolled personal templates: offline AudioRecord + MFCC/DTW wake matching, following
 *    Operit's PERSONAL_TEMPLATE architecture. This path does not depend on Android STT language packs.
 * 2) Without templates: compatibility-first SpeechRecognizer wake detection, with automatic language
 *    fallbacks and no forced offline recognizer.
 *
 * Foreground voice input pauses this service so two recognizers never fight for the microphone.
 */
public final class AgentVoiceWakeService extends Service implements RecognitionListener {
    public static final String ACTION_START = "com.xingyu.music.agent.START_WAKE";
    public static final String ACTION_STOP = "com.xingyu.music.agent.STOP_WAKE";
    public static final String ACTION_PAUSE = "com.xingyu.music.agent.PAUSE_WAKE";
    public static final String ACTION_RESUME = "com.xingyu.music.agent.RESUME_WAKE";
    /** UI diagnostic: previews overlay only, never simulates a wake or starts voice capture. */
    public static final String ACTION_PREVIEW_CARD = "com.xingyu.music.agent.PREVIEW_CARD";
    public static final String EXTRA_OPEN_AGENT = "lunaxy.agent.open";
    public static final String EXTRA_VOICE_INPUT = "lunaxy.agent.voice_input";
    public static final String EXTRA_QUERY = "lunaxy.agent.query";

    private static final int ERROR_LANGUAGE_NOT_SUPPORTED = 12;
    private static final int ERROR_LANGUAGE_UNAVAILABLE = 13;
    private static final int ERROR_CANNOT_CHECK_SUPPORT = 14;
    private static final String CHANNEL = "lunaxy_agent_wake";
    private static final int NOTIFICATION_ID = 7112;

    private final Handler main = new Handler(Looper.getMainLooper());
    private static AgentVoiceWakeService active;
    private AgentConfigStore config;
    private SpeechRecognizer recognizer;
    private PersonalWakeListener personalWake;
    private Thread personalThread;
    private Thread releasingPersonalThread;
    private OfflineAgentSpeech localWake;
    private OfflineAgentSpeech releasingLocalWake;
    private boolean running;
    private boolean pausedForForeground;
    private boolean restarting;
    // Isolate delayed callbacks from previous START/PAUSE/RESUME sessions.
    private int wakeEpoch;
    private long lastCandidateDiagnosticAt;
    private static final String TAG = "LunaxyWake";
    private GlobalWakeCard previewCard;
    private AgentSpeechRecognizer releasingCommandSpeech;
    private int speechMode;
    // V139: global card owns only visibility; actual recognition still uses V137's proven speech path.
    private GlobalWakeCard globalCard;
    private AgentSpeechRecognizer commandSpeech;
    private boolean globalActive;
    private int globalGeneration;
    private Runnable globalListeningTimeout;
    private String pendingNotificationCommand;

    /** Called on the main thread. Completion means the recording worker has exited. */
    public static void pauseForDictation(java.util.function.Consumer<Boolean> ready) {
        AgentVoiceWakeService service = active;
        if (service == null) {
            ready.accept(true);
            return;
        }
        service.pausedForForeground = true;
        service.stopListeningSources();
        AgentSpeechRecognizer command = service.commandSpeech != null
                ? service.commandSpeech : service.releasingCommandSpeech;
        service.endGlobalSession(false);
        service.updateNotification("后台唤醒已让出麦克风");
        Thread oldMic = service.releasingPersonalThread;
        OfflineAgentSpeech oldLocal = service.releasingLocalWake;
        final int epoch = service.wakeEpoch;
        new Thread(() -> {
            boolean released = awaitPersonalMic(oldMic, 4000L);
            if (released && oldLocal != null) released = oldLocal.awaitStopped(4000L);
            if (released && command != null) released = command.awaitStopped(4000L);
            final boolean available = released;
            service.main.post(() -> ready.accept(available && (active != service
                    || (service.pausedForForeground && epoch == service.wakeEpoch))));
        }, "Lunaxy-Dictation-Handoff").start();
    }

    private static boolean awaitPersonalMic(Thread oldMic, long timeoutMs) {
        if (oldMic == null) return true;
        try { oldMic.join(timeoutMs); }
        catch (InterruptedException error) { Thread.currentThread().interrupt(); return false; }
        return !oldMic.isAlive();
    }

    @Override public void onCreate() {
        super.onCreate();
        config = new AgentConfigStore(this);
        active = this;
        ensureChannel();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_PREVIEW_CARD.equals(action)) {
            previewGlobalCardOnly();
            return running ? START_STICKY : START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) {
            endGlobalSession(false);
            config.setWakeEnabled(false);
            running = false; pausedForForeground = false;
            stopListeningSources();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE.equals(action)) {
            endGlobalSession(false);
            pausedForForeground = true;
            stopListeningSources();
            updateNotification("已让出麦克风 · Agent 正在听你说话");
            return START_STICKY;
        }
        if (ACTION_RESUME.equals(action)) {
            if (!config.wakeEnabled()) return START_NOT_STICKY;
            if (globalActive) return START_STICKY;
            // Always release old mic/recognizer first. Otherwise the old personal thread
            // can still be alive when the new listener is requested and wake stays silent.
            boolean wasListening = personalThread != null || recognizer != null;
            stopListeningSources();
            running = true; pausedForForeground = false; speechMode = 0;
            try { startForeground(NOTIFICATION_ID, notification(wakeStatusText())); }
            catch (RuntimeException error) { running = false; config.setWakeEnabled(false); stopSelf(); return START_NOT_STICKY; }
            scheduleWakeStart(wasListening ? 360L : 120L);
            return START_STICKY;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            config.setWakeEnabled(false);
            stopSelf();
            return START_NOT_STICKY;
        }
        config.setWakeEnabled(true);
        // A late START must not tear down an already listening global command.
        if (globalActive || (running && pausedForForeground)) return START_STICKY;
        boolean wasListening = personalThread != null || recognizer != null;
        stopListeningSources(); // Re-read enrolled templates without leaving the old mic open.
        running = true; pausedForForeground = false; speechMode = 0;
        try { startForeground(NOTIFICATION_ID, notification(wakeStatusText())); }
        catch (RuntimeException error) { running = false; config.setWakeEnabled(false); stopSelf(); return START_NOT_STICKY; }
        scheduleWakeStart(wasListening ? 360L : 120L);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        if (active == this) active = null;
        endGlobalSession(false);
        running = false;
        main.removeCallbacksAndMessages(null);
        stopListeningSources();
        if (previewCard != null) { previewCard.hideNow(); previewCard = null; }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private String wakeStatusText() {
        int templates = config == null ? 0 : config.wakeTemplateCount();
        return templates >= 2
                ? "离线个人唤醒 · 等待 “" + config.wakeWord() + "”"
                : "兼容语音唤醒 · 等待 “" + config.wakeWord() + "”";
    }

    private void scheduleWakeStart(long delayMs) {
        final int epoch = wakeEpoch;
        main.postDelayed(() -> {
            if (epoch == wakeEpoch) startListening();
        }, delayMs);
    }

    private void previewGlobalCardOnly() {
        if (!Settings.canDrawOverlays(this)) {
            updateNotification("横幅测试未通过 · 请在 Agent 设置授权悬浮窗");
            return;
        }
        if (previewCard != null) previewCard.hideNow();
        previewCard = new GlobalWakeCard(this, () -> {
            if (previewCard != null) previewCard.hideNow();
            previewCard = null;
        });
        if (previewCard.show()) {
            previewCard.listening("显示测试成功 · 非真实唤醒，不占用麦克风");
            previewCard.finishAfterDelay(5500L);
        } else updateNotification("横幅测试失败 · 请检查系统悬浮窗权限");
    }

    private void startListening() {
        if (!running || pausedForForeground || restarting || globalActive) return;
        if (releasingPersonalThread != null && releasingPersonalThread.isAlive()) {
            scheduleWakeStart(250L);
            return;
        }
        if (releasingCommandSpeech != null && !releasingCommandSpeech.awaitStopped(1L)) {
            scheduleWakeStart(250L);
            return;
        }
        if (releasingLocalWake != null && !releasingLocalWake.awaitStopped(1L)) {
            scheduleWakeStart(250L);
            return;
        }
        releasingPersonalThread = null;
        releasingLocalWake = null;
        releasingCommandSpeech = null;
        if (config.wakeTemplateCount() >= 2) startPersonalWake();
        else startLocalWordWake();
    }

    private void startPersonalWake() {
        stopSpeechRecognizer();
        if (personalThread != null && personalThread.isAlive()) {
            // V137 returned here without retrying; fast PAUSE/RESUME could permanently
            // strand the background listener in an apparently enabled state.
            scheduleWakeStart(250L);
            return;
        }
        List<float[]> templates = config.wakeTemplates();
        if (templates.size() < 2) { startSpeechWake(); return; }
        final int listenerEpoch = wakeEpoch;
        personalWake = new PersonalWakeListener(templates, similarity -> main.post(() -> {
            if (!running || pausedForForeground || globalActive || listenerEpoch != wakeEpoch) return;
            Log.i(TAG, "PERSONAL_WAKE_MATCHED: template confidence=" + similarity);
            updateNotification("已匹配唤醒词 · 正在显示全局横幅");
            launchAgent("");
        }), message -> main.post(() -> {
            if (!running || pausedForForeground || globalActive || listenerEpoch != wakeEpoch) return;
            // Keep V138 listener mechanics; add throttled non-audio event visibility.
            if (message.startsWith("检测到声音")) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastCandidateDiagnosticAt < 3500L) return;
                lastCandidateDiagnosticAt = now;
                Log.i(TAG, "WAKE_CANDIDATE: " + message);
            }
            updateNotification(message);
        }));
        final PersonalWakeListener listener = personalWake;
        personalThread = new Thread(() -> {
            try { listener.runLoop(); }
            catch (Throwable ignored) { }
            finally {
                final Thread finished = Thread.currentThread();
                main.post(() -> {
                    if (personalWake == listener) personalWake = null;
                    if (personalThread == finished) personalThread = null;
                    if (running && !pausedForForeground && !globalActive
                            && listenerEpoch == wakeEpoch && config.wakeEnabled())
                        scheduleWakeStart(900L);
                });
            }
        }, "Lunaxy-Personal-Wake");
        personalThread.setDaemon(true);
        personalThread.start();
        updateNotification(wakeStatusText());
    }

    /** Continuous Vosk avoids repeatedly opening the vendor recognizer while other apps are visible. */
    private void startLocalWordWake() {
        if (localWake != null) return;
        final int epoch = wakeEpoch;
        updateNotification("正在准备本地唤醒识别");
        localWake = new OfflineAgentSpeech(this, true, new OfflineAgentSpeech.Callback() {
            @Override public void onReady() {
                if (epoch == wakeEpoch) updateNotification("本地监听 · 等待 “" + config.wakeWord() + "”");
            }
            @Override public void onLevel(float level) { }
            @Override public void onPartial(String text) { }
            @Override public void onResult(String text) {
                if (epoch != wakeEpoch || !running || pausedForForeground || globalActive) return;
                String command = extractAfterWake(text);
                if (command != null) launchAgent(command);
            }
            @Override public void onError(String error) {
                if (epoch != wakeEpoch || !running || pausedForForeground) return;
                localWake = null; // OfflineAgentSpeech posts errors after releasing AudioRecord.
                updateNotification("本地监听未就绪 · 正在切换系统识别");
                startSpeechWake();
            }
        });
        localWake.start();
    }

    private void startSpeechWake() {
        if (!running || pausedForForeground || restarting) return;
        restarting = true;
        final int queuedEpoch = wakeEpoch;
        main.postDelayed(() -> {
            if (queuedEpoch != wakeEpoch) return;
            restarting = false;
            if (!running || pausedForForeground || globalActive) return;
            try {
                stopSpeechRecognizer();
                boolean onDevice = speechMode >= 3;
                if (onDevice) {
                    if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                        speechMode = 0; scheduleRestart(2500L); return;
                    }
                    recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
                } else {
                    if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                        if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                            speechMode = 3; startSpeechWake(); return;
                        }
                        scheduleRestart(3500L); return;
                    }
                    recognizer = SpeechRecognizer.createSpeechRecognizer(this);
                }
                recognizer.setRecognitionListener(this);
                Intent r = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
                        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 650L);
                if (speechMode == 0) {
                    r.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN");
                    r.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "zh-CN");
                } else if (speechMode == 2) {
                    r.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh_CN");
                }
                // Never force EXTRA_PREFER_OFFLINE: that caused error 12/13 when the OEM local
                // recognizer existed but had no Chinese language pack.
                recognizer.startListening(r);
                updateNotification("兼容语音唤醒 · 模式 " + (speechMode + 1) + " · 等待 “" + config.wakeWord() + "”");
            } catch (Throwable ignored) { scheduleRestart(1600L); }
        }, 260L);
    }

    private void inspect(Bundle results) {
        if (results == null || pausedForForeground) return;
        ArrayList<String> heard = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (heard == null) return;
        for (String phrase : heard) {
            String query = extractAfterWake(phrase);
            if (query != null) { launchAgent(query); return; }
        }
    }

    private String extractAfterWake(String phrase) {
        if (phrase == null) return null;
        String raw = phrase.trim();
        String compactRaw = raw.replace(" ", "");
        String normalized = compactRaw.toLowerCase(Locale.ROOT);
        String custom = config.wakeWord().trim().toLowerCase(Locale.ROOT).replace(" ", "");
        List<String> aliases = "露娜希".equals(custom)
                ? Arrays.asList("lunaxy", "露娜希", "露娜西", "路娜希", "路娜西", "露娜兮")
                : java.util.Collections.singletonList(custom);
        for (String alias : aliases) {
            int at = normalized.indexOf(alias);
            if (at < 0) continue;
            int end = Math.min(compactRaw.length(), at + alias.length());
            return compactRaw.substring(end).replaceFirst("^[，,。.!！?？:：]+", "").trim();
        }
        return null;
    }

    /** A detected wake no longer requires background startActivity() to begin dictation. */
    private void launchAgent(String query) {
        if (globalActive) return;
        pendingNotificationCommand = null;
        globalActive = true;
        final int token = ++globalGeneration;
        pausedForForeground = true;
        stopListeningSources();
        final Thread oldMic = releasingPersonalThread;
        final OfflineAgentSpeech oldLocal = releasingLocalWake;
        Log.i(TAG, "WAKE_HANDOFF: matcher stopped; overlay=" + Settings.canDrawOverlays(this));
        if (globalCard != null) globalCard.hideNow();
        globalCard = null;
        if (Settings.canDrawOverlays(this)) {
            GlobalWakeCard card = new GlobalWakeCard(this, () -> endGlobalSession(true));
            if (card.show()) globalCard = card;
        }
        updateNotification("已唤醒 · 正在准备指令识别");
        // Physical microphone handoff: AudioRecord must be stopped and closed before Vosk starts.
        new Thread(() -> {
            if (!awaitPersonalMic(oldMic, 4000L) || (oldLocal != null && !oldLocal.awaitStopped(4000L))) {
                main.post(() -> finishGlobalError(token, "上一轮录音尚未释放 · 可再次唤醒"));
                return;
            }
            main.post(() -> {
                if (!activeGlobal(token)) return;
                if (query != null && !query.trim().isEmpty()) beginAgentExecution(token, query.trim());
                else startGlobalCommandRecognition(token);
            });
        }, "Lunaxy-Wake-Mic-Handoff").start();
    }

    private boolean activeGlobal(int token) {
        return running && globalActive && globalGeneration == token && config.wakeEnabled();
    }

    private void startGlobalCommandRecognition(int token) {
        if (!activeGlobal(token)) return;
        if (globalCard != null) globalCard.listening("麦克风准备中 · 请稍候");
        commandSpeech = new AgentSpeechRecognizer(this, new AgentSpeechRecognizer.Callback() {
            @Override public void onState(String state) {
                if (activeGlobal(token) && globalCard != null) globalCard.listening(state);
            }
            @Override public void onListening(boolean listening) {
                if (activeGlobal(token) && globalCard != null && listening) globalCard.listening("正在聆听 · 请说出指令");
            }
            @Override public void onLevel(float level) {
                if (activeGlobal(token) && globalCard != null) globalCard.level(level);
            }
            @Override public void onPartial(String text) {
                if (activeGlobal(token) && globalCard != null) globalCard.partial(text);
            }
            @Override public void onFinal(String text) {
                // Vosk's local callback can arrive on its audio worker, not the Android main thread.
                main.post(() -> {
                    if (!activeGlobal(token)) return;
                    AgentSpeechRecognizer completed = commandSpeech;
                    commandSpeech = null;
                    if (completed != null) {
                        completed.cancel();
                        releasingCommandSpeech = completed;
                    }
                    if (globalListeningTimeout != null) main.removeCallbacks(globalListeningTimeout);
                    String command = text == null ? "" : text.trim();
                    if (command.isEmpty()) finishGlobalError(token, "没听清指令，可以再唤醒一次");
                    else beginAgentExecution(token, command);
                });
            }
            @Override public void onFailure(String message, int code) {
                main.post(() -> { if (activeGlobal(token)) finishGlobalError(token, message + "（" + code + "）"); });
            }
        }, true /* same local-Vosk-first path as V137 Agent dictation */);
        commandSpeech.start();
        globalListeningTimeout = () -> {
            if (activeGlobal(token) && commandSpeech != null)
                finishGlobalError(token, "聆听超时 · 请再次说唤醒词");
        };
        main.postDelayed(globalListeningTimeout, 36000L);
    }

    private void beginAgentExecution(int token, String command) {
        if (!activeGlobal(token)) return;
        AgentSpeechRecognizer speech = commandSpeech;
        commandSpeech = null;
        if (speech != null) { speech.cancel(); releasingCommandSpeech = speech; }
        if (globalListeningTimeout != null) { main.removeCallbacks(globalListeningTimeout); globalListeningTimeout = null; }
        if (globalCard != null) globalCard.recognized(command);
        updateNotification("指令已识别 · 正在处理");
        boolean accepted = MainActivity.dispatchGlobalWakeCommand(command, new AgentRuntime.Listener() {
            @Override public void onStatus(String state) {
                if (activeGlobal(token) && globalCard != null) globalCard.state(state);
            }
            @Override public void onTrace(String title, String summary, String detail, boolean done) {
                if (activeGlobal(token) && globalCard != null && summary != null && !summary.isEmpty()) {
                    globalCard.state(summary);
                    globalCard.trace(title, summary, done);
                }
            }
            @Override public void onToolStart(String name, String args) {
                if (activeGlobal(token) && globalCard != null) globalCard.toolStart(name, args);
            }
            @Override public void onToolResult(String name, boolean ok, String output) {
                if (activeGlobal(token) && globalCard != null) globalCard.toolResult(name, ok, output);
            }
            @Override public void onTaskProgress(String stepsJson) {
                if (activeGlobal(token) && globalCard != null) globalCard.taskProgress(stepsJson);
            }
            @Override public void onTaskOutcome(String status) {
                if (activeGlobal(token) && globalCard != null) globalCard.taskOutcome(status);
            }
            @Override public void onAssistant(String answer) {
                if (!activeGlobal(token)) return;
                if (globalCard != null) {
                    globalCard.result(answer);
                    globalCard.finishAfterDelay(5000L);
                }
                releaseGlobalAndRearm(token);
            }
            @Override public void onError(String error) { finishGlobalError(token, error); }
        });
        if (!accepted && activeGlobal(token)) {
            pendingNotificationCommand = command;
            if (globalCard != null) {
                globalCard.error("点语音唤醒通知，可在 Agent 中继续这条指令");
                globalCard.finishAfterDelay(6500L);
            }
            releaseGlobalAndRearm(token);
        }
        else if (activeGlobal(token)) {
            // A destroyed Activity or silent provider must never strand the overlay/microphone.
            globalListeningTimeout = () -> {
                if (activeGlobal(token)) finishGlobalError(token, "本轮 Agent 等待超时 · 已恢复唤醒监听");
            };
            main.postDelayed(globalListeningTimeout, 120000L);
        }
    }

    private void finishGlobalError(int token, String message) {
        if (!activeGlobal(token)) return;
        AgentSpeechRecognizer speech = commandSpeech;
        commandSpeech = null;
        if (speech != null) { speech.cancel(); releasingCommandSpeech = speech; }
        MainActivity.cancelGlobalWakeCommand();
        if (globalCard != null) {
            globalCard.error(message);
            globalCard.finishAfterDelay(6500L);
        }
        updateNotification("语音指令未完成 · 可再次唤醒");
        releaseGlobalAndRearm(token, speech != null ? speech : releasingCommandSpeech);
    }

    /** Re-arm instantly while the completion card waits to fade; a new wake replaces old content. */
    private void releaseGlobalAndRearm(int token) {
        releaseGlobalAndRearm(token, releasingCommandSpeech);
    }

    private void releaseGlobalAndRearm(int token, AgentSpeechRecognizer previousSpeech) {
        if (token != globalGeneration) return;
        ++globalGeneration;
        globalActive = false;
        pausedForForeground = false;
        speechMode = 0;
        releasingCommandSpeech = previousSpeech;
        if (globalListeningTimeout != null) { main.removeCallbacks(globalListeningTimeout); globalListeningTimeout = null; }
        rearmAfterMicRelease(previousSpeech, globalGeneration);
    }

    private void rearmAfterMicRelease(AgentSpeechRecognizer previousSpeech, int id) {
        Runnable ready = () -> {
            if (running && config.wakeEnabled() && !pausedForForeground && !globalActive && id == globalGeneration)
                startListening();
        };
        if (previousSpeech == null) { main.postDelayed(ready, 700L); return; }
        new Thread(() -> {
            boolean released = previousSpeech.awaitStopped(4000L);
            main.postDelayed(() -> {
                if (id != globalGeneration) return;
                if (released) ready.run();
                else {
                    updateNotification("语音录音仍在释放 · 稍后重试唤醒监听");
                    main.postDelayed(ready, 1700L);
                }
            }, 600L);
        }, "Lunaxy-V139-Mic-Rearm").start();
    }

    private void endGlobalSession(boolean rearm) {
        ++globalGeneration; // obsolete async callbacks cannot bring back closed cards
        boolean wasActive = globalActive;
        globalActive = false;
        if (globalListeningTimeout != null) { main.removeCallbacks(globalListeningTimeout); globalListeningTimeout = null; }
        AgentSpeechRecognizer voice = commandSpeech;
        commandSpeech = null;
        if (voice != null) { voice.cancel(); releasingCommandSpeech = voice; }
        AgentSpeechRecognizer released = voice != null ? voice : releasingCommandSpeech;
        releasingCommandSpeech = released;
        if (wasActive) MainActivity.cancelGlobalWakeCommand();
        if (globalCard != null) { globalCard.hideNow(); globalCard = null; }
        if (rearm && wasActive) {
            pausedForForeground = false;
            speechMode = 0;
            rearmAfterMicRelease(released, globalGeneration);
        }
    }

    private void scheduleRestart(long delay) {
        if (!running || pausedForForeground) return;
        scheduleWakeStart(delay);
    }

    private void stopListeningSources() {
        ++wakeEpoch;
        restarting = false;
        stopSpeechRecognizer();
        if (localWake != null) {
            releasingLocalWake = localWake;
            localWake = null;
            releasingLocalWake.stop();
        }
        PersonalWakeListener p = personalWake;
        personalWake = null;
        if (p != null) p.stop();
        Thread t = personalThread;
        personalThread = null;
        if (t != null) { releasingPersonalThread = t; t.interrupt(); }
    }

    private void stopSpeechRecognizer() {
        if (recognizer == null) return;
        try { recognizer.cancel(); } catch (Throwable ignored) { }
        try { recognizer.destroy(); } catch (Throwable ignored) { }
        recognizer = null;
    }

    private void updateNotification(String text) {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIFICATION_ID, notification(text));
        } catch (Throwable ignored) { }
    }

    private Notification notification(String text) {
        Intent open = new Intent(this, MainActivity.class).putExtra(EXTRA_OPEN_AGENT, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (pendingNotificationCommand != null) {
            open.putExtra(EXTRA_QUERY, pendingNotificationCommand);
            text = "点此在 Agent 中继续刚才的语音指令";
        }
        PendingIntent pi = PendingIntent.getActivity(this, 7112, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Lunaxy Agent · 语音唤醒")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setPriority(Notification.PRIORITY_LOW)
                .build();
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Lunaxy Agent 语音唤醒", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("保持 Agent 唤醒监听。训练个人唤醒后可完全离线检测唤醒词。");
        channel.setSound(null, null);
        nm.createNotificationChannel(channel);
    }

    @Override public void onReadyForSpeech(Bundle params) { }
    @Override public void onBeginningOfSpeech() { }
    @Override public void onRmsChanged(float rmsdB) { }
    @Override public void onBufferReceived(byte[] buffer) { }
    @Override public void onEndOfSpeech() { }
    @Override public void onError(int error) {
        if (!running || pausedForForeground) return;
        stopSpeechRecognizer();
        boolean language = error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE || error == ERROR_CANNOT_CHECK_SUPPORT;
        if (language && speechMode < 3) {
            speechMode++;
            updateNotification("当前语音模式不支持中文 · 自动切换兼容模式");
            scheduleRestart(260L);
            return;
        }
        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) scheduleRestart(1200L);
        else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            config.setWakeEnabled(false); running = false; stopSelf();
        } else scheduleRestart(700L);
    }
    @Override public void onResults(Bundle results) { inspect(results); scheduleRestart(480L); }
    @Override public void onPartialResults(Bundle partialResults) { inspect(partialResults); }
    @Override public void onEvent(int eventType, Bundle params) { }
}
