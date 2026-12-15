package com.xingyu.music.data;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Lightweight validation for aggregate-source audio candidates. */
public final class AudioUrlProbe {
    public static final class Result {
        public final boolean checked;
        public final boolean playable;
        public final int statusCode;
        public final String finalUrl;
        public final String contentType;
        public final String reason;

        Result(boolean checked, boolean playable, int statusCode, String finalUrl, String contentType, String reason) {
            this.checked = checked;
            this.playable = playable;
            this.statusCode = statusCode;
            this.finalUrl = finalUrl == null ? "" : finalUrl;
            this.contentType = contentType == null ? "" : contentType;
            this.reason = reason == null ? "" : reason;
        }
    }

    private AudioUrlProbe() { }

    public static Result check(String url) {
        if (url == null || !url.startsWith("http")) return new Result(true, false, -1, "", "", "URL 无效");
        try {
            Map<String,String> headers = new LinkedHashMap<>();
            headers.put("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36");
            headers.put("Accept", "audio/*,*/*;q=0.8");
            headers.put("Connection", "close");
            Http.Response r = Http.getNoBody(url, headers);
            String type = header(r.headers, "Content-Type");
            boolean okCode = (r.code >= 200 && r.code < 300) || r.code == 416;
            // 416 can mean the server understood Range but the object is tiny/edge-cached;
            // let Media3 make the final decision in that rare case.
            if (r.code == 204 || r.code == 205 || (okCode && suspiciousContentType(type) && confirmedText(r.body))) {
                return new Result(true, false, r.code, r.finalUrl, type, "响应不是音频");
            }
            if (okCode) return new Result(true, true, r.code, r.finalUrl, type, "");
            if (r.code == 401 || r.code == 403 || r.code == 404 || r.code == 410 || r.code == 429) {
                return new Result(true, false, r.code, r.finalUrl, type, "HTTP " + r.code);
            }
            // Network oddities / 5xx are not authoritative enough to discard a candidate;
            // Media3 remains the final judge.
            return new Result(false, true, r.code, r.finalUrl, type, "probe inconclusive");
        } catch (java.net.SocketTimeoutException timeout) {
            // No response headers. Do not hand a stalled socket to Media3 for
            // another long wait or teach the health store a permanent failure.
            return new Result(false, false, -1, "", "", "probe timeout");
        } catch (Exception e) {
            return new Result(false, true, -1, url, "", e.getMessage() == null ? "probe error" : e.getMessage());
        }
    }

    static boolean suspiciousContentType(String value) {
        String type = value == null ? "" : value.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
        return type.equals("application/json") || type.endsWith("+json")
                || type.equals("text/json") || type.equals("text/html") || type.equals("application/xhtml+xml");
    }

    private static boolean confirmedText(String value) {
        if (value == null) return false;
        String prefix = value.startsWith("\uFEFF") ? value.substring(1).trim() : value.trim();
        if (prefix.length() < 2) return false;
        if (prefix.charAt(0) == '{') {
            String following = prefix.substring(1).trim();
            char next = following.isEmpty() ? 0 : following.charAt(0);
            return next == '"' || next == '}';
        }
        if (prefix.charAt(0) == '[') {
            char next = prefix.charAt(1);
            return next == ']' || next == '{' || next == '"' || next == '[' || Character.isDigit(next);
        }
        return prefix.startsWith("<!") || prefix.regionMatches(true, 0, "<html", 0, 5)
                || prefix.regionMatches(true, 0, "<?xml", 0, 5);
    }

    private static String header(Map<String,String> headers, String key) {
        if (headers == null) return "";
        for (Map.Entry<String,String> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().toLowerCase(Locale.ROOT).equals(key.toLowerCase(Locale.ROOT))) {
                return e.getValue() == null ? "" : e.getValue();
            }
        }
        return "";
    }
}
