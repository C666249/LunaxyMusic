package com.xingyu.music.ui;

import org.json.JSONObject;

/** Display state projected from the real tool receipt, never from model-authored chat. */
enum AgentToolOutcome {
    SUCCESS("已核验"), READ("已读取"), NOT_EXECUTED("未执行"), FAILED("失败"),
    UNVERIFIED("待核验"), WAITING("待确认");

    final String label;
    AgentToolOutcome(String label) { this.label = label; }

    static AgentToolOutcome fromReceipt(boolean success, String preview) {
        try {
            JSONObject result = new JSONObject(preview == null ? "" : preview);
            switch (result.optString("status")) {
                case "not_executed": case "rejected": return NOT_EXECUTED;
                case "unverified": case "unconfirmed": case "executed_unverified": return UNVERIFIED;
                case "waiting_confirmation": case "confirmation_required": return WAITING;
                case "failed": case "error": return FAILED;
            }
            if (result.has("success") && !result.optBoolean("success", false)) return FAILED;
            if (!result.has("success")) return success ? UNVERIFIED : FAILED;
            if (result.optBoolean("verified", false)) return success ? SUCCESS : FAILED;
            if (success && result.has("verified")) return UNVERIFIED;
        } catch (Exception ignored) { return success ? UNVERIFIED : FAILED; }
        return success ? READ : FAILED;
    }
}
