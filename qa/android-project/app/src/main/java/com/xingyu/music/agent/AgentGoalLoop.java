package com.xingyu.music.agent;

import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

/**
 * Host-side continuation of the same task graph the provider sees. It decides
 * what is still ready, not what the previous tool ought to be followed by.
 * A resolver may propose the exact bound action, including a read that proves
 * an effect already holds. Only dispatch + native verification can settle it.
 */
final class AgentGoalLoop {
    record Call(String name, JSONObject args) {}
    interface Resolver { Call bind(String effect) throws Exception; }
    interface Host { JSONObject dispatch(Call call) throws Exception; }

    /** No hidden retry loop: an unknown write is a barrier, the total budget
     * includes earlier model/picker dispatches, and an unchanged call is never
     * rerun. A failed branch does not consume another ready branch's budget. */
    static void drive(AgentTask task, int limit, Resolver resolver, Host host) throws Exception {
        Set<String> stalled=new HashSet<>();
        Set<String> attempted=new HashSet<>();
        while(!task.complete()&&!task.hasUncertain()&&!task.awaiting&&!task.state.optBoolean("choice_pending")){
            String stage=task.nextStep(stalled);
            if(stage.isEmpty())return;
            if(task.state.optInt("calls")>=limit){
                task.state.put("reason","本轮调用次数已达上限，未执行剩余步骤。");return;
            }
            Call call=resolver.bind(stage);
            if(call==null){stalled.add(stage);continue;}
            // A named proposal is not an authorization, even on a native path.
            if(!stage.equals(task.stepFor(call.name(),call.args()))||!task.permitted(call.name(),call.args()))
                throw new IllegalStateException("候选工具与待完成步骤不一致，已停止操作");
            String key=stage+":"+call.name()+":"+AgentToolRegistry.canonicalArguments(call.args());
            if(!attempted.add(key)){stalled.add(stage);continue;}
            task.state.put("active_effect",stage);
            try{host.dispatch(call);}
            finally{task.state.remove("active_effect");}
            if(task.verified.contains(stage))continue;
            // Alternative read strategies are allowed, never repeat a write
            // because a tool returned an error, timed out, or lost its reply.
            if(AgentToolRegistry.isMutation(call.name(),call.args()))stalled.add(stage);
        }
    }
}
