"""Native UI failure/partial/choice/completion projection with the production receipt classes."""
from pathlib import Path
from tempfile import TemporaryDirectory
from v152_registry_fixture import fixture, put, run, ROOT, MUSIC

sources = [MUSIC / 'ui' / (name + '.java') for name in ('AgentToolOutcome', 'AgentWorkReceipt')]
for src in sources:
    assert src.read_bytes() == (ROOT / 'qa/android-project' / src.relative_to(ROOT)).read_bytes()

with TemporaryDirectory() as tmp:
    _, jar = fixture(Path(tmp))
    put(tmp, 'com/xingyu/music/ui/WorkReceiptCheck.java', r'''package com.xingyu.music.ui;
import org.json.JSONObject;
import static com.xingyu.music.ui.AgentWorkReceipt.Tone.*;

class WorkReceiptCheck {
    static final String OK = "{\"success\":true,\"verified\":true}";
    static final String WAIT = "{\"status\":\"waiting_confirmation\",\"success\":false}";
    static final String SKIP = "{\"status\":\"not_executed\",\"success\":false}";
    static final String UNCERTAIN = "{\"status\":\"unverified\",\"success\":true,\"verified\":false}";
    static final String READ = "{\"success\":true,\"items\":[]}";
    static int checks;

    static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }

    static void expect(AgentWorkReceipt receipt, String outcome, AgentWorkReceipt.Tone tone, String text) {
        AgentWorkReceipt.Result r = receipt.resolve(outcome, false);
        check(r.tone == tone && r.label.equals(text), outcome+" -> "+r.tone+" · "+r.label+" (wanted "+tone+" · "+text+")");
    }

    static void fire(AgentWorkReceipt receipt, String name, boolean success, String json) {
        receipt.beginTool();
        receipt.toolResult(name, success, json);
    }

    static String plan(String queue, String timer) throws Exception {
        return new JSONObject()
                .put("播放队列", new JSONObject().put("state",queue).put("tool","edit_play_queue").put("write",true))
                .put("睡眠定时", new JSONObject().put("state",timer).put("tool","set_sleep_timer").put("write",true))
                .toString();
    }

    public static void main(String[] args) throws Exception {
        AgentWorkReceipt empty = new AgentWorkReceipt();
        empty.toolResult("edit_play_queue",true,OK); // late result without start
        expect(empty, "completed", NEUTRAL, "回复结束");
        expect(empty, "answered", NEUTRAL, "已回复");
        expect(empty, "failed", FAILED, "任务未完成");
        expect(empty, "rejected", NEUTRAL, "操作未执行");
        expect(empty, "cancelled", NEUTRAL, "已取消");
        expect(empty, "paused", NEUTRAL, "已暂停");
        empty.progress(plan("verified","verified"));
        expect(empty,"completed", NEUTRAL, "本轮未调用工具");

        AgentWorkReceipt shape = new AgentWorkReceipt();
        JSONObject goals = new JSONObject();
        JSONObject read = new JSONObject().put("state","pending").put("write",false);
        JSONObject write = new JSONObject().put("state","pending").put("write",true);
        shape.progress(goals.put("读取长期偏好",read).put("检索音乐记忆",read).toString());
        check(!shape.needsPanel(), "one query with two reads stays compact");
        shape.progress(goals.put("分析收听记录",read).toString());
        check(shape.needsPanel(), "three independent read goals use the progress panel");
        shape.progress(goals.put("播放队列",write).toString());
        check(!shape.needsPanel(), "internal reads do not turn a single queue action into Work");
        shape.progress(goals.put("睡眠定时",write).toString());
        check(shape.needsPanel(), "two mutations surface the actual receipt panel");

        AgentWorkReceipt task = new AgentWorkReceipt();
        task.progress(plan("pending","pending"));
        check(task.countLabel().equals("0 / 2 已核验"), "initial native steps");
        task.progress(plan("dispatched","pending"));
        task.beginTool();
        check(task.steps().stream().anyMatch(s -> s.description(false).equals("执行中") && s.description(true).equals("待核验")), "a dispatched write without terminal receipt never lingers running");
        expect(task, "completed", NEUTRAL, "未收到完整回执");
        task.toolResult("edit_play_queue",false,WAIT);
        task.progress(plan("waiting_confirmation","pending"));
        expect(task, "waiting_confirmation", NEUTRAL, "等待确认");
        task.toolResult("edit_play_queue",true,OK); // duplicate ignored
        expect(task, "completed", FAILED, "任务未完成");
        fire(task,"edit_play_queue",true,OK);
        task.progress(plan("verified","pending"));
        check(task.countLabel().equals("1 / 2 已核验"), "denominator counts goals, not tool attempts");
        expect(task,"completed", NEUTRAL, "部分完成");
        fire(task,"set_sleep_timer",true,UNCERTAIN);
        task.progress(plan("verified","unverified"));
        expect(task,"partial", NEUTRAL, "部分完成");
        expect(task,"unverified", NEUTRAL, "结果待核验");
        task.progress(plan("verified","verified"));
        expect(task,"completed", NEUTRAL, "结果待核验"); // missing matching verified timer
        fire(task,"set_sleep_timer",true,OK); // fresh successful read-back
        expect(task,"completed", VERIFIED, "任务完成");
        check(task.resolve("completed",true).tone==FAILED, "exception cannot become green");
        task.progress("{\"wrong\":42}");
        check(task.countLabel().equals("2 / 2 已核验"), "keep last valid snapshot on malformed progress");
        expect(task,"completed", NEUTRAL, "未收到完整回执");

        AgentWorkReceipt resumed = new AgentWorkReceipt();
        resumed.progress(plan("verified","pending")); // prior verified queue edit must not run twice
        fire(resumed,"set_sleep_timer",true,OK);
        resumed.progress(plan("verified","verified"));
        expect(resumed,"completed", VERIFIED, "任务完成");
        AgentWorkReceipt query = new AgentWorkReceipt();
        query.progress("{\"音乐偏好\":{\"state\":\"verified\",\"write\":false,\"tool\":\"read_taste\"}}");
        fire(query,"read_taste",true,READ);
        fire(query,"edit_play_queue",false,SKIP); // stray rejected action must not replace real goal result
        expect(query,"completed", VERIFIED, "任务完成");
        AgentWorkReceipt unrelated = new AgentWorkReceipt();
        unrelated.progress(plan("pending","pending"));
        fire(unrelated,"get_play_queue",true,OK);
        unrelated.progress(plan("verified","verified"));
        expect(unrelated,"completed", NEUTRAL, "结果待核验");
        check(AgentToolOutcome.fromReceipt(true,"{\"success\":false,\"verified\":true}")==AgentToolOutcome.FAILED, "contradictory receipt");
        check(AgentToolOutcome.fromReceipt(true,"{}")==AgentToolOutcome.UNVERIFIED, "empty payload");
        check(AgentToolOutcome.fromReceipt(true,"{\"verified\":true}")==AgentToolOutcome.UNVERIFIED, "missing success flag");
        System.out.println("PASS V156: "+checks+" work receipt, verified outcome & interruption assertions");
    }
}''')
    run(tmp, sources, jar, 'com.xingyu.music.ui.WorkReceiptCheck')
