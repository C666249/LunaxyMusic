package com.xingyu.music.agent;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** HTTP boundary for Agent providers. A turn uses exactly one provider snapshot. */
final class AgentModelClient {
    private static final int AGENT_CONNECT_MS = 9000;
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;

    JSONObject complete(AgentConfigStore.Provider provider, JSONObject payload, int readMs) throws Exception {
        String base = provider.baseUrl().replaceAll("/+$", "");
        URL endpoint = new URL(base + "/chat/completions");
        if (!"https".equalsIgnoreCase(endpoint.getProtocol()) || endpoint.getUserInfo() != null
                || endpoint.getQuery() != null || endpoint.getRef() != null || endpoint.getHost().isEmpty()) {
            throw new IllegalArgumentException("模型接口需要使用有效的 HTTPS 地址");
        }
        if (provider.deepSeek()) {
            payload.put("thinking", new JSONObject().put("type", "disabled"));
        }
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        for (int attempt = 0; attempt < 2; attempt++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
            int code;
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(AGENT_CONNECT_MS);
                connection.setReadTimeout(readMs);
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Authorization", "Bearer " + provider.apiKey());
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream output = connection.getOutputStream()) { output.write(body); }
                code = connection.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (InputStream input = connection.getInputStream()) {
                        try {
                            org.json.JSONTokener parser=new org.json.JSONTokener(readBounded(input));
                            Object response=parser.nextValue();
                            if(!(response instanceof JSONObject)||parser.nextClean()!=0)throw new org.json.JSONException("incomplete envelope");
                            return (JSONObject)response;
                        }
                        catch(org.json.JSONException invalid){throw new IllegalStateException("服务商响应格式无效，请重试");}
                    }
                }
            } catch (SocketTimeoutException error) {
                throw new SocketTimeoutException(provider.name() + " 响应超时");
            } finally {
                connection.disconnect();
            }
            boolean temporary = code == 429 || code == 500 || code == 502 || code == 503 || code == 520;
            if (!temporary || attempt == 1) throw new IllegalStateException(statusMessage(provider.name(), code));
            Thread.sleep(520L);
        }
        throw new IllegalStateException("模型接口未返回结果");
    }

    private static String readBounded(InputStream input) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int size; (size = input.read(buffer)) != -1;) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (out.size() + size > MAX_RESPONSE_BYTES) throw new IllegalStateException("模型回复超出大小限制");
            out.write(buffer, 0, size);
        }
        return AgentEvidence.decode(out.toByteArray());
    }

    private static String statusMessage(String provider, int code) {
        String hint = switch (code) {
            case 401, 403 -> "请检查 API Key 与模型访问权限";
            case 402 -> "请检查账户余额";
            case 400, 404, 422 -> "请核对接口和模型名称";
            case 429 -> "请求太频繁，请稍后重试";
            default -> "接口暂不可用";
        };
        return provider + " HTTP " + code + " · " + hint;
    }
}
