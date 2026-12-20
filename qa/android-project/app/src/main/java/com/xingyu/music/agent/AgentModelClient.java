package com.xingyu.music.agent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/** Per-turn HTTP boundary. One provider, one route, no writes or chat history here. */
final class AgentModelClient {
    private static final int AGENT_CONNECT_MS=9000;
    private static final int MAX_RESPONSE_BYTES=2*1024*1024;
    private static final long NETWORK_NANOS=180_000_000_000L;
    private int requests, requestBytes;
    private long remaining=NETWORK_NANOS;
    private boolean retryable=true;
    private Boolean preferred;
    interface Guard { void check() throws InterruptedException; }
    private Guard guard=()->{};
    void beginTurn(Guard active) {
        guard=active;
        preferred=null;
        requests=requestBytes=0;
        remaining=NETWORK_NANOS;
        retryable=true;
    }
    int requests(){return requests;}
    void allowRetry(boolean safe){retryable=safe;}

    JSONObject complete(AgentConfigStore.Provider provider, JSONObject payload,int readMs)throws Exception{
        String base=provider.baseUrl().replaceAll("/+$","");
        URL endpoint=new URL(base+"/chat/completions");
        if (!"https".equalsIgnoreCase(endpoint.getProtocol()) || endpoint.getUserInfo()!=null
                || endpoint.getQuery()!=null || endpoint.getRef()!=null || endpoint.getHost().isEmpty()) {
            throw new IllegalArgumentException("模型接口需要使用有效的 HTTPS 地址");
        }
        AgentNativeWire.Profile profile=AgentNativeWire.profile(provider.deepSeek(),endpoint.getHost());
        if (provider.deepSeek()) payload.put("thinking",new JSONObject().put("type","disabled"));
        boolean nativeCalls=payload.has("tools");
        String proposal="";
        if(profile==AgentNativeWire.Profile.AGNES&&nativeCalls&&payload.getJSONArray("tools").length()==1){
            String name=payload.getJSONArray("tools").getJSONObject(0).getJSONObject("function").optString("name");
            if("propose_music_intent".equals(name)||"propose_playlist_pick".equals(name)){
                proposal=name;
                payload.put("parallel_tool_calls",false).put("max_tokens",320);
            }
        }
        boolean stream=nativeCalls && (preferred!=null ? preferred : provider.deepSeek());
        long start=System.nanoTime();
        long deadline=start+Math.min(remaining,90_000_000_000L);
        try {
            for (int attempt=0;attempt<2;attempt++) {
                check(deadline);
                boolean alternate=attempt==0 && retryable;
                byte[] body=payload.put("stream",stream).toString().getBytes(StandardCharsets.UTF_8);
                if (requests>=16 || body.length>600*1024 || requestBytes+body.length>4*1024*1024)
                    throw new IllegalStateException("本次模型请求次数或上下文已达上限，未继续发送");
                HttpURLConnection connection=(HttpURLConnection)endpoint.openConnection();
                int code;
                try {
                    connection.setInstanceFollowRedirects(false);
                    connection.setConnectTimeout(timeout(AGENT_CONNECT_MS,deadline));
                    connection.setReadTimeout(timeout(readMs,deadline));
                    connection.setRequestMethod("POST");
                    connection.setRequestProperty("Authorization","Bearer "+provider.apiKey());
                    connection.setRequestProperty("Content-Type","application/json; charset=UTF-8");
                    connection.setRequestProperty("Accept",stream?"text/event-stream, application/json":"application/json, text/event-stream");
                    connection.setDoOutput(true);
                    connection.setFixedLengthStreamingMode(body.length);
                    check(deadline);
                    requests++;
                    requestBytes+=body.length;
                    try(OutputStream output=connection.getOutputStream()) {output.write(body);}
                    code=connection.getResponseCode();
                    if (code>=200 && code<300) {
                        String type=connection.getContentType();
                        boolean sse=type!=null && "text/event-stream".equalsIgnoreCase(type.split(";",2)[0].trim());
                        String raw;
                        try(InputStream input=connection.getInputStream()){raw=readBounded(input,deadline);}
                        try {
                            // Non-executing, first-turn proposals only. Some Agnes
                            // completions repeat the same function until length.
                            // Restart once as JSON without replaying any fragment.
                            if(attempt==0&&requests==1&&!sse&&!proposal.isEmpty()&&payload.getJSONArray("messages").length()==2
                                    &&AgentNativeWire.repeatedProposal(raw,proposal)){
                                payload=new JSONObject(payload.toString());
                                JSONObject system=payload.getJSONArray("messages").getJSONObject(0);
                                system.put("content",system.getString("content")+
                                        "\n上次返回了重复调用，已全部作废。请只输出一个函数调用，按参数定义完整填写一次，随后结束。");
                                payload.put("tool_choice","auto").put("temperature",0);
                                stream=false;
                                continue;
                            }
                            JSONObject result=AgentNativeWire.decode(raw,sse,profile,nativeCalls);
                            check(deadline);
                            if(nativeCalls)preferred=stream;
                            return result;
                        } catch(AgentNativeWire.Invalid malformed) {
                            if(!alternate || !nativeCalls || profile!=AgentNativeWire.Profile.AGNES) throw malformed;
                            // Retry only this unaccepted model response. No partial batch
                            // escaped the decoder and the endpoint and tools remain pinned.
                            stream=!stream;
                            continue;
                        }
                    }
                } catch(SocketTimeoutException timeout) {
                    // AgentRuntime owns the sole pre-dispatch timeout retry. Never
                    // stack it on a transport fallback or on a completed mutation.
                    if (!alternate) throw new IllegalStateException(provider.name()+" 响应超时，未继续请求");
                    throw timeout;
                } finally {
                    connection.disconnect();
                }
                if (alternate && nativeCalls && (code==400 || code==415 || code==422)) {
                    stream=!stream;
                    continue;
                }
                if (alternate && (code==500 || code==502 || code==503 || code==504 || code==520)) {
                    Thread.sleep(520L);
                    continue;
                }
                throw new IllegalStateException(statusMessage(provider.name(),code));
            }
            throw new IllegalStateException("模型接口未返回结果");
        } finally {
            remaining-=System.nanoTime()-start;
        }
    }

    private int timeout(int ms,long deadline) {
        return (int)Math.max(1L,Math.min(ms,(deadline-System.nanoTime())/1_000_000L));
    }
    private void check(long deadline)throws InterruptedException {
        if (Thread.currentThread().isInterrupted())throw new InterruptedException();
        guard.check();
        if (deadline-System.nanoTime()<=0)throw new IllegalStateException("模型等待超过本轮时间上限，已停止后续操作");
    }
    private String readBounded(InputStream input,long deadline)throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        for(int size;(size=input.read(buffer))!=-1;) {
            check(deadline);
            if (out.size()+size>MAX_RESPONSE_BYTES) throw new IllegalStateException("模型回复超出大小限制");
            out.write(buffer,0,size);
        }
        return AgentEvidence.decode(out.toByteArray());
    }

    /** Explicit settings test. Two requests at most, one random post-call receipt.
     * No app tools, device data, history, model-switching or implicit retries. */
    void probe(AgentConfigStore.Provider provider,int readMs)throws Exception{
        allowRetry(false);
        JSONObject schema=new JSONObject().put("type","object").put("properties",new JSONObject())
                .put("required",new JSONArray()).put("additionalProperties",false);
        JSONObject probe=new JSONObject().put("name","probe_receipt").put("description","读取一次性联调回执，不涉及音乐或个人数据。")
                .put("parameters",schema);
        JSONArray messages=new JSONArray().put(new JSONObject().put("role","user")
                .put("content","先调用一次 probe_receipt，参数为空对象。收到结果后，只原样返回 receipt 字段的字符串，无引号或解释。"));
        JSONObject payload=new JSONObject().put("messages",messages).put("model",provider.model())
                .put("tools",new JSONArray().put(new JSONObject().put("type","function").put("function",probe)))
                .put("tool_choice","auto").put("max_tokens",256);
        JSONObject first=complete(provider,payload,readMs).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
        JSONArray calls=first.optJSONArray("tool_calls");
        if (calls==null || calls.length()!=1) throw new IllegalStateException("未收到单个原生工具请求");
        JSONObject call=calls.getJSONObject(0),fn=call.getJSONObject("function");
        if (!"probe_receipt".equals(fn.getString("name")) || new JSONObject(fn.getString("arguments")).length()!=0)
            throw new IllegalStateException("工具联调请求不匹配");
        byte[] random=new byte[12];
        new SecureRandom().nextBytes(random);
        StringBuilder token=new StringBuilder();
        for(byte b:random) token.append(Integer.toHexString((b&255)+256).substring(1));
        messages.put(first).put(new JSONObject().put("role","tool").put("tool_call_id",call.getString("id"))
                .put("content",new JSONObject().put("receipt",token.toString()).toString()));
        JSONObject last=complete(provider,payload,readMs).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
        if (last.has("tool_calls") || !token.toString().equals(last.optString("content","").trim()))
            throw new IllegalStateException("模型未原样读回本轮工具回执");
    }

    private static String statusMessage(String provider,int code) {
        String hint=switch(code) {
            case 401,403 -> "请检查 API Key 与模型访问权限";
            case 402 -> "请检查账户余额";
            case 400,404,415,422 -> "请核对接口、模型及工具调用支持";
            case 429 -> "请求太频繁，请稍后重试";
            default -> "接口暂不可用";
        };
        return provider+" HTTP "+code+" · "+hint;
    }
}
