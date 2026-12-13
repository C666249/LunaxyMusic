package com.xingyu.music.ui;

import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.List;

/**
 * Projection for both the conversation and the voice overlay. Never consumes an
 * assistant message, elapsed time, or a model proposal as evidence of execution.
 * Every instance belongs to exactly one turn.
 */
public final class AgentWorkReceipt {
    public enum Tone { NEUTRAL, VERIFIED, FAILED }

    public static final class Result {
        public final Tone tone;
        public final String label;

        private Result(Tone tone, String label) {
            this.tone = tone;
            this.label = label;
        }
    }

    static final class Step {
        final String label;
        final String state;
        final boolean write;
        final String tool;

        Step(String label, JSONObject data) throws Exception {
            this.label = label;
            state = data.getString("state");
            write = data.optBoolean("write", true);
            tool = data.optString("tool", "");
        }

        String description(boolean ended) {
            return switch (state) {
                case "verified" -> "已核验";
                case "partial" -> "部分完成";
                case "failed", "error" -> "失败";
                case "rejected", "not_executed" -> "未执行";
                case "waiting_confirmation", "confirmation_required" -> "待确认";
                case "in_flight", "dispatched" -> ended ? "待核验" : "执行中";
                case "running", "in_progress" -> ended ? "未完成" : "执行中";
                case "pending" -> ended ? "未完成" : "待执行";
                case "cancelled" -> "已取消";
                default -> "待核验";
            };
        }
    }

    private List<Step> steps = Collections.emptyList();
    private int verifiedSteps;
    private int started;
    private int results;
    private int verifiedResults;
    private int readResults;
    private boolean snapshotValid = true;
    private final Set<String> verifiedTools = new HashSet<>();
    private final Set<String> currentWrites = new HashSet<>();

    public void beginTool() { started++; }

    public void toolResult(String tool, boolean success, String preview) {
        record(tool, AgentToolOutcome.fromReceipt(success, preview));
    }

    void record(String tool, AgentToolOutcome state) {
        if (results >= started) return;
        results++;
        if (state == AgentToolOutcome.SUCCESS) {
            verifiedResults++;
            if (tool != null && !tool.isEmpty()) verifiedTools.add(tool);
        } else if (state == AgentToolOutcome.READ) {
            readResults++;
        }
    }

    /** Only a complete native snapshot can replace the last one. No user input
     * or argument JSON is included in this model or its copyable summary. */
    public void progress(String json) {
        snapshotValid = false;
        if (json == null || json.length() > 16384) return;
        try {
            JSONObject map = new JSONObject(json);
            if (map.length() > 48 || map.length() == 0) return;
            List<Step> next = new ArrayList<>(map.length());
            int verified = 0;
            Iterator<String> keys = map.keys();
            while (keys.hasNext()) {
                String label = keys.next();
                if (label.trim().isEmpty() || label.length() > 64 || label.indexOf('\n') >= 0) return;
                Step step = new Step(label, map.getJSONObject(label));
                next.add(step);
                if ("verified".equals(step.state)) verified++;
            }
            for (Step step : next) {
                if (step.write && !"verified".equals(step.state)) currentWrites.add(step.label);
            }
            steps = Collections.unmodifiableList(next);
            verifiedSteps = verified;
            snapshotValid = true;
        } catch (Exception ignored) {
            // Keep the previous known snapshot. Malformed data is never proof.
        }
    }

    List<Step> steps() { return steps; }
    /** Intermediate reads do not inflate a single mutation into a Work task. */
    boolean needsPanel() {
        int writes = 0;
        for (Step step : steps) if (step.write) writes++;
        return writes >= 2 || (writes == 0 && steps.size() >= 3);
    }

    int started() { return started; }
    String countLabel() { return verifiedSteps + " / " + steps.size() + " 已核验"; }

    private static Result info(String label) { return new Result(Tone.NEUTRAL, label); }
    private static Result failed() { return new Result(Tone.FAILED, "任务未完成"); }

    public Result resolve(String outcome, boolean error) {
        String status = outcome == null ? "" : outcome;
        if (error && !"partial".equals(status) && !"unverified".equals(status)
                && !"cancelled".equals(status) && !"rejected".equals(status)) return failed();
        return switch (status) {
            case "completed" -> {
                // A provider saying "done" or a successful read by itself cannot
                // convert a queued write into a green success. Choices may span
                // turns, so earlier verified steps need not be dispatched again.
                if (!snapshotValid || started != results) yield info("未收到完整回执");
                if (steps.isEmpty()) yield info(verifiedResults == 0 ? "回复结束" : "已收到工具回执");
                if (verifiedSteps != steps.size()) yield verifiedSteps > 0 ? info("部分完成") : failed();
                if (started == 0) yield info("本轮未调用工具");
                if (verifiedResults == 0 && readResults == 0) yield info("结果待核验");
                for (Step step : steps) {
                    // A new write must have a matching native receipt. A write
                    // already verified when a choice resumes need not run twice.
                    if (step.write && currentWrites.contains(step.label) && !verifiedTools.contains(step.tool))
                        yield info("结果待核验");
                }
                yield new Result(Tone.VERIFIED, "任务完成");
            }
            case "answered" -> info("已回复");
            case "partial" -> info(verifiedSteps > 0 || verifiedResults > 0 ? "部分完成" : "尚未完成");
            case "unverified", "unconfirmed" -> info("结果待核验");
            case "not_executed", "rejected" -> info("操作未执行");
            case "waiting_confirmation", "waiting_selection" -> info("等待确认");
            case "paused" -> info("已暂停");
            case "cancelled" -> info("已取消");
            case "failed", "error" -> failed();
            default -> info(started > 0 ? "结果待核验" : "回复结束");
        };
    }
}
