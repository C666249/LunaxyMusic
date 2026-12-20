package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.StringReader;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Only the returned, terminal assistant message is eligible for dispatch. Fragments
 * are not commands. No transport details, provider errors or reasoning go to UI.
 */
final class AgentNativeWire {
    enum Profile { DEEPSEEK, AGNES, COMPATIBLE }
    static final int MAX_CALLS = 8;
    static final class Invalid extends IllegalStateException {
        Invalid(String code) { super("模型响应不完整或协议无效（"+code+"），本次返回未执行"); }
    }
    private static Invalid invalid(String code) { return new Invalid(code); }
    private static final Pattern FAKE_TOOL = Pattern.compile(
            "(?i)</?(?:tool_call|tool_response|function_call|tool_calls)(?:[>\\s])"
            + "|[\"'](?:tool_calls|function_call)[\"']\\s*:");
    private final Profile profile;
    private final boolean allowCalls;
    private final StringBuilder text=new StringBuilder(), reasoning=new StringBuilder();
    private final Part[] calls=new Part[MAX_CALLS];
    private int count;
    private String finish;

    private static final class Part {
        String id;
        boolean function, buffered;
        final StringBuilder name=new StringBuilder(), args=new StringBuilder();
    }

    private AgentNativeWire(Profile profile, boolean allowCalls) {
        this.profile=profile;
        this.allowCalls=allowCalls;
    }

    /** Keep an explicit allow-list for Agnes compatibility exceptions. A user-defined
     * compatible gateway is not entitled to weaker SSE terminal requirements. */
    static Profile profile(boolean deepSeek, String host) {
        if (deepSeek) return Profile.DEEPSEEK;
        return switch (host.toLowerCase(java.util.Locale.ROOT)) {
            case "apihub.agnes-ai.com","apihub.agnes-ai.cn","api.agnes-ai.cn" -> Profile.AGNES;
            default -> Profile.COMPATIBLE;
        };
    }

    /** Detect a provider loop only to discard it. Never extract or execute its
     * arguments. A mixed batch or a partial stream cannot use this recovery. */
    static boolean repeatedProposal(String body,String offered)throws Exception{
        JSONObject packet=Json.object(body);
        JSONArray choices=packet.optJSONArray("choices");
        if(!packet.isNull("error")||choices==null||choices.length()!=1)return false;
        JSONObject choice=choices.optJSONObject(0);
        if(choice==null||!choice.isNull("index")&&!Integer.valueOf(0).equals(choice.opt("index")))return false;
        String end=choice.optString("finish_reason","");
        if(!"length".equals(end)&&!"tool_calls".equals(end))return false;
        JSONObject message=choice.optJSONObject("message");
        if(message==null||!"assistant".equals(message.optString("role"))||!message.isNull("refusal"))return false;
        JSONArray calls=message.optJSONArray("tool_calls");
        if(calls==null||calls.length()<2)return false;
        for(int i=0;i<calls.length();i++){
            JSONObject call=calls.optJSONObject(i);
            JSONObject fn=call==null?null:call.optJSONObject("function");
            if(fn==null||!offered.equals(fn.optString("name")))return false;
        }
        return true;
    }

    static JSONObject decode(String body, boolean stream, Profile profile, boolean allowCalls) throws Exception {
        AgentNativeWire wire=new AgentNativeWire(profile,allowCalls);
        if (stream) wire.stream(body);
        else wire.add(Json.object(body),false);
        return wire.envelope();
    }

    private void stream(String raw) throws Exception {
        BufferedReader reader=new BufferedReader(new StringReader(raw));
        StringBuilder data=new StringBuilder();
        boolean done=false;
        String line;
        int packets=0;
        do {
            line=reader.readLine();
            if (line==null || line.isEmpty()) {
                if (data.length()==0) continue;
                String packet=data.toString().trim();
                data.setLength(0);
                if ("[DONE]".equals(packet)) done=true;
                else {
                    if (++packets>16384) throw invalid("SSE_LIMIT");
                    add(Json.object(packet),true);
                }
            } else if (done) throw invalid("SSE_TRAILING");
            else if (line.startsWith("data:")) data.append(line,5,line.length()).append('\n');
            else if (!line.startsWith(":") && !line.startsWith("id:") && !line.startsWith("retry:")
                    && !line.equals("event: message") && !line.equals("event:message")) throw invalid("SSE_FIELD");
        } while(line!=null);
        if (!done && profile!=Profile.AGNES) throw invalid("DONE_MISSING");
        // Agnes alone permits EOF without [DONE]; the semantic finish is still required.
    }

    private void add(JSONObject packet,boolean stream) throws Exception {
        JSONArray choices=packet.optJSONArray("choices");
        if (!packet.isNull("error") || choices==null) throw invalid("RESPONSE");
        if (stream && choices.length()==0 && (packet.optJSONObject("usage")!=null || profile==Profile.AGNES)) return;
        JSONObject choice=choices.optJSONObject(0);
        if (choices.length()!=1 || choice==null || finish!=null
                || !choice.isNull("index") && !Integer.valueOf(0).equals(choice.opt("index"))) throw invalid("CHOICE");
        if (!choice.isNull("finish_reason")) {
            if (!(choice.opt("finish_reason") instanceof String end)) throw invalid("FINISH_TYPE");
            finish=end;
        }
        JSONObject d=choice.optJSONObject(stream?"delta":"message");
        if (d==null && stream && profile==Profile.AGNES && finish!=null && choice.isNull("delta")
                && choice.isNull("message")) return;
        if (d==null || !d.isNull("role") && !"assistant".equals(d.opt("role"))
                || !d.isNull("function_call") || !d.isNull("refusal") || !d.isNull("server_tool_calls")
                || !d.isNull("tool_call_id") || !choice.isNull(stream?"message":"delta")) throw invalid("MESSAGE");
        append(text,d,"content",30000);
        if (!d.isNull("reasoning_content") && !(d.opt("reasoning_content") instanceof String)) throw invalid("REASON_TYPE");
        if (profile==Profile.DEEPSEEK) append(reasoning,d,"reasoning_content",64000);
        if (d.isNull("tool_calls")) return;
        JSONArray array=d.optJSONArray("tool_calls");
        if (array==null || array.length()>MAX_CALLS || !allowCalls && array.length()>0) throw invalid("CALL_ARRAY");
        for (int i=0;i<array.length();i++) {
            JSONObject part=array.optJSONObject(i);
            if (part==null || !part.isNull("type") && !"function".equals(part.opt("type"))) throw invalid("CALL_TYPE");
            JSONObject fn=part.optJSONObject("function");
            if (!part.isNull("function") && fn==null) throw invalid("CALL_FORMAT");
            boolean buffered=stream && profile==Profile.AGNES && part.isNull("index");
            int index=i;
            if (buffered) {
                if (fn==null || part.isNull("id") || fn.isNull("name") || fn.isNull("arguments")) throw invalid("CALL_INCOMPLETE");
                index=count;
            } else if (stream || !part.isNull("index")) {
                if (!(part.opt("index") instanceof Integer n) || !stream && n!=i) throw invalid("CALL_INDEX");
                index=n;
            }
            if (index<0 || index>=MAX_CALLS) throw invalid("CALL_INDEX");
            Part call=calls[index];
            if (call==null) { call=calls[index]=new Part(); count++; }
            else if (buffered || call.buffered) throw invalid("CALL_BUFFERED");
            call.buffered=buffered;
            if (!part.isNull("type")) call.function=true;
            if (!part.isNull("id")) {
                if (!(part.opt("id") instanceof String id) || id.length()>256 || id.trim().isEmpty()
                        || id.matches("(?s).*[\\s\\p{Cntrl}].*") || call.id!=null && !id.equals(call.id)) throw invalid("CALL_ID");
                call.id=id;
            }
            if (fn!=null) {
                append(call.name,fn,"name",128);
                append(call.args,fn,"arguments",30000);
            }
        }
    }

    private static void append(StringBuilder dst,JSONObject source,String key,int max) {
        if (source.isNull(key)) return;
        if (!(source.opt(key) instanceof String fragment) || dst.length()+fragment.length()>max) throw invalid("FIELD");
        dst.append(fragment);
    }

    private JSONObject envelope() throws Exception {
        if ("length".equals(finish) || "content_filter".equals(finish)) AgentEvidence.checkFinish(finish,count>0);
        if (!(count>0?"tool_calls":"stop").equals(finish)) throw invalid("FINISH");
        String content=text.toString();
        if (count==0 && (content.trim().isEmpty() || FAKE_TOOL.matcher(content).find())) throw invalid("TEXT");
        JSONObject message=new JSONObject().put("role","assistant").put("content",content.isEmpty()?JSONObject.NULL:content);
        if (count>0) {
            JSONArray ordered=new JSONArray();
            Set<String> ids=new HashSet<>();
            for (int i=0;i<count;i++) {
                Part c=calls[i];
                if (c==null || c.id==null || !ids.add(c.id) || !c.function && profile!=Profile.AGNES
                        || !c.name.toString().matches("[A-Za-z_][A-Za-z0-9_-]{0,127}")) throw invalid("CALL_INCOMPLETE");
                String args=c.args.toString();
                Json.object(args); // A broken *last* tool invalidates the whole batch before the first write.
                ordered.put(new JSONObject().put("id",c.id).put("type","function").put("function",
                        new JSONObject().put("name",c.name.toString()).put("arguments",args)));
            }
            message.put("tool_calls",ordered);
            if (reasoning.length()>0) message.put("reasoning_content",reasoning.toString());
        }
        return new JSONObject().put("choices",new JSONArray().put(
                new JSONObject().put("message",message).put("finish_reason",finish)));
    }

    /**
     * Android JSONTokener accepts comments, bare keys, duplicate names and trailing
     * separators. Check the JSON grammar before parsing either envelope or arguments;
     * cap nesting rather than accepting a recursive parser stack overflow.
     */
    private static final class Json {
        private final String s;
        private int p,nodes;
        private Json(String s){this.s=s;}
        static JSONObject object(String s) {
            Json reader=new Json(s);
            reader.space();
            if (reader.peek()!='{') throw invalid("JSON_OBJECT");
            reader.value(0);
            reader.space();
            if (reader.p!=s.length()) throw invalid("JSON_TRAILING");
            try { return new JSONObject(s); }
            catch (JSONException | NumberFormatException bad) { throw invalid("JSON_FORMAT"); }
        }
        char peek(){return p<s.length()?s.charAt(p):'\0';}
        void space(){while (" \t\r\n".indexOf(peek())>=0) p++;}
        boolean take(char c){if (peek()!=c) return false;p++;return true;}
        void require(char c){if (!take(c)) throw invalid("JSON_SYNTAX");}
        void value(int depth) {
            if (depth>40 || ++nodes>64000) throw invalid("JSON_LIMIT");
            space();
            if (take('{')) {
                space();
                if (take('}')) return;
                Set<String> keys=new HashSet<>();
                do {
                    space();
                    String key=string(true);
                    if (!keys.add(key)) throw invalid("DUPLICATE_KEY");
                    space(); require(':'); value(depth+1); space();
                } while(take(','));
                require('}');
            } else if (take('[')) {
                space(); if (take(']')) return;
                do {value(depth+1);space();} while(take(','));
                require(']');
            } else if (peek()=='"') string(false);
            else if (s.startsWith("true",p) || s.startsWith("null",p)) p+=4;
            else if (s.startsWith("false",p)) p+=5;
            else {
                int start=p;
                take('-');
                if (!take('0')) digits();
                if (take('.')) digits();
                if (take('e')||take('E')) {if (!take('+')) take('-');digits();}
                if (p-start>80) throw invalid("JSON_NUMBER");
            }
        }
        void digits(){
            int start=p;
            while(peek()>='0' && peek()<='9') p++;
            if (start==p) throw invalid("JSON_NUMBER");
        }
        String string(boolean key) {
            require('"');
            StringBuilder name=key?new StringBuilder():null;
            while(!take('"')) {
                char c=peek();
                if (c<' ') throw invalid("JSON_STRING");
                p++;
                if (c=='\\') {
                    char escape=peek(); p++;
                    if (escape=='u') {
                        int code=0;
                        for(int i=0;i<4;i++) {
                            char h=peek();p++;
                            int digit=h>127?-1:Character.digit(h,16);
                            if(digit<0) throw invalid("JSON_ESCAPE");
                            code=code*16+digit;
                        }
                        c=(char)code;
                    } else {
                        int at="\"\\/bfnrt".indexOf(escape);
                        if (at<0) throw invalid("JSON_ESCAPE");
                        c="\"\\/\b\f\n\r\t".charAt(at);
                    }
                }
                if (name!=null) name.append(c);
            }
            return name==null?"":name.toString();
        }
    }
}
