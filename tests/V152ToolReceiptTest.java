package com.xingyu.music.ui;

public final class V152ToolReceiptTest {
    private static void expect(AgentToolOutcome expected, boolean ok, String receipt) {
        AgentToolOutcome actual = AgentToolOutcome.fromReceipt(ok, receipt);
        if (actual != expected) throw new AssertionError("expected " + expected + " got " + actual + " for " + receipt);
    }
    public static void main(String... ignored) {
        expect(AgentToolOutcome.READ, true, "{\"success\":true,\"items\":[]}");
        expect(AgentToolOutcome.NOT_EXECUTED, false, "{\"success\":false,\"status\":\"not_executed\",\"error\":\"未明确授权\"}");
        expect(AgentToolOutcome.FAILED, false, "{\"success\":false,\"status\":\"failed\"}");
        expect(AgentToolOutcome.SUCCESS, true, "{\"success\":true,\"verified\":true}");
        expect(AgentToolOutcome.UNVERIFIED, true, "{\"success\":true,\"verified\":false}");
        expect(AgentToolOutcome.WAITING, false, "{\"success\":false,\"status\":\"waiting_confirmation\"}");
        expect(AgentToolOutcome.FAILED, false, "未返回合法回执");
        expect(AgentToolOutcome.UNVERIFIED, true, "未返回合法回执");
        System.out.println("PASS: 8 structured V152 tool receipt cases");
    }
}
