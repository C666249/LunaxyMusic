package com.xingyu.music.data;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Import-only resolver. Never sends credentials or follows links outside NetEase. */
public final class NeteasePlaylistLink {
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\\\"'，。；！？、（）【】《》]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern PLAYLIST_PATH = Pattern.compile("(?:^|/)playlist(?:/(\\d{5,}))?/?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMERIC_ID = Pattern.compile("[0-9]{5,}");
    private static final int MAX_REDIRECTS = 5;

    private NeteasePlaylistLink() {}

    public static String resolve(String input) throws Exception {
        return resolve(input, NeteasePlaylistLink::fetchRedirect);
    }

    // Injected transport for deterministic regression tests; production uses HTTPS only.
    interface RedirectFetcher {
        String redirect(URI uri) throws IOException;
    }

    static String resolve(String input, RedirectFetcher fetcher) throws Exception {
        String text = input == null ? "" : input.trim();
        if (NUMERIC_ID.matcher(text).matches()) return text;
        Matcher matcher = URL.matcher(text.replace("&amp;", "&"));
        URI shortLink = null;
        // Prefer explicit playlist IDs: no additional request for existing full links.
        while (matcher.find()) {
            URI uri = parse(trimTrailingPunctuation(matcher.group()));
            if (!official(uri)) continue;
            String id = playlistId(uri);
            if (id != null) return id;
            if (shortLink == null && isShortHost(uri.getHost())) shortLink = uri;
        }
        if (shortLink == null) throw new IOException("无法识别网易云歌单 ID");
        return expand(shortLink, fetcher);
    }

    private static String expand(URI first, RedirectFetcher fetcher) throws Exception {
        URI current = first;
        Set<URI> visited = new HashSet<>();
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("网易云短链接解析已取消");
            if (!official(current)) throw new IOException("网易云短链接跳转到非官方地址");
            String id = playlistId(current);
            if (id != null) return id;
            if (!"https".equalsIgnoreCase(current.getScheme())) {
                // Accept copied http short links, but use HTTPS on the network.
                current = URI.create("https:" + current.toString().substring(current.getScheme().length() + 1));
            }
            if (!visited.add(current)) throw new IOException("网易云短链接循环跳转");
            if (hop == MAX_REDIRECTS) break;
            String location;
            try { location = fetcher.redirect(current); }
            catch (IOException e) { throw new IOException("网易云短链接访问失败：" + (e.getMessage() == null ? "网络错误" : e.getMessage()), e); }
            if (location == null || location.trim().isEmpty()) {
                throw new IOException("网易云短链接未返回歌单地址（可能已失效或并非歌单分享）");
            }
            try { current = current.resolve(location.trim().replace("&amp;", "&")); }
            catch (IllegalArgumentException e) { throw new IOException("网易云短链接返回了无效跳转地址", e); }
        }
        throw new IOException("网易云短链接跳转次数过多");
    }

    private static String playlistId(URI uri) {
        if (!official(uri) || isShortHost(uri.getHost())) return null;
        String id = idFromRoute(uri.getPath(), uri.getRawQuery());
        if (id != null) return id;
        // Browser-format music.163.com/#/playlist?id=... routes.
        String fragment = uri.getRawFragment();
        if (fragment != null && fragment.startsWith("/")) {
            URI route = parse(fragment);
            if (route != null) return idFromRoute(route.getPath(), route.getRawQuery());
        }
        return null;
    }

    private static String idFromRoute(String path, String query) {
        if (path == null) return null;
        Matcher playlist = PLAYLIST_PATH.matcher(path);
        if (!playlist.find()) return null;
        if (playlist.group(1) != null) return playlist.group(1);
        if (query != null) for (String parameter : query.split("&")) {
            int equal = parameter.indexOf('=');
            if (equal > 0 && "id".equalsIgnoreCase(parameter.substring(0, equal))) {
                String value = parameter.substring(equal + 1);
                if (NUMERIC_ID.matcher(value).matches()) return value;
            }
        }
        return null;
    }

    private static boolean official(URI uri) {
        if (uri == null || uri.getHost() == null || uri.getUserInfo() != null || uri.getPort() != -1) return false;
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) return false;
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return isShortHost(host) || host.equals("music.163.com") || host.endsWith(".music.163.com");
    }

    private static boolean isShortHost(String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(Locale.ROOT);
        return lower.equals("163cn.tv") || lower.endsWith(".163cn.tv");
    }

    private static URI parse(String text) {
        try { return URI.create(text); }
        catch (IllegalArgumentException e) { return null; }
    }

    private static String trimTrailingPunctuation(String value) {
        int end = value.length();
        while (end > 0 && ",.;!?) ]}".indexOf(value.charAt(end - 1)) >= 0) end--;
        return value.substring(0, end);
    }

    private static String fetchRedirect(URI uri) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(6000);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/125 Safari/537.36");
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*");
            int status = connection.getResponseCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                return connection.getHeaderField("Location");
            }
            if (status < 200 || status >= 300) throw new IOException("HTTP " + status);
            return null;
        } finally {
            connection.disconnect();
        }
    }
}
