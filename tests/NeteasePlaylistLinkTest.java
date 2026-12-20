package com.xingyu.music.data;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

public final class NeteasePlaylistLinkTest {
    private static int checks;
    private static void same(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
        checks++;
    }
    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
        checks++;
    }
    private static void fails(String input, NeteasePlaylistLink.RedirectFetcher transport, String reason) throws Exception {
        try { NeteasePlaylistLink.resolve(input, transport); }
        catch (IOException e) {
            check(e.getMessage().contains(reason), e.getMessage());
            return;
        }
        throw new AssertionError("Expected failure for " + input);
    }
    public static void main(String[] args) throws Exception {
        NeteasePlaylistLink.RedirectFetcher noNetwork = uri -> { throw new AssertionError("Unexpected request: " + uri); };
        same("6660000001", NeteasePlaylistLink.resolve("分享歌单: 示例 https://music.163.com/m/playlist?id=6660000001&creatorId=123456789", noNetwork));
        same("6660000002", NeteasePlaylistLink.resolve("https://music.163.com/#/playlist?id=6660000002", noNetwork));
        same("6660000003", NeteasePlaylistLink.resolve("https://y.music.163.com/playlist/6660000003。", noNetwork));
        same("6660000004", NeteasePlaylistLink.resolve("https://music.163.com/playlist?userid=9999999&amp;id=6660000004", noNetwork));
        same("6660000005", NeteasePlaylistLink.resolve("https://163cn.tv/ExampleA https://music.163.com/playlist?id=6660000005", noNetwork));
        same("6660000006", NeteasePlaylistLink.resolve("6660000006", noNetwork));
        List<URI> requests = new ArrayList<>();
        same("17400000001", NeteasePlaylistLink.resolve("分享by: 示例创建的歌单：冬: https://163cn.tv/ExampleA (来自@网易云音乐)", uri -> {
            requests.add(uri);
            return "https://y.music.163.com/m/playlist?id=17400000001&userid=289000000&creatorId=289000000";
        }));
        check(requests.size() == 1 && requests.get(0).toString().equals("https://163cn.tv/ExampleA"), "Short URL must be expanded once");
        requests.clear();
        same("17400000002", NeteasePlaylistLink.resolve("http://163cn.tv/ExampleB！", uri -> {
            requests.add(uri);
            if (requests.size() == 1) return "/Next";
            return "//music.163.com/#/playlist?id=17400000002";
        }));
        check(requests.size() == 2 && requests.get(0).toString().startsWith("https:"), "HTTPS upgrade and relative redirect");
        fails("https://163cn.tv/ExampleC", uri -> null, "未返回歌单地址");
        fails("https://163cn.tv/ExampleD", uri -> { throw new IOException("timeout"); }, "访问失败");
        fails("https://163cn.tv/ExampleE", uri -> "/ExampleE", "循环跳转");
        fails("https://163cn.tv/ExampleF", uri -> "https://evil.example/playlist?id=17400000003", "非官方地址");
        fails("https://163cn.tv.evil.example/playlist?id=17400000003", noNetwork, "无法识别");
        fails("https://music.163.com/song?id=17400000003", noNetwork, "无法识别");
        fails("https://music.163.com/m/playlist?userid=123456789&creatorId=987654321", noNetwork, "无法识别");
        fails("https://music.163.com@evil.example/m/playlist?id=123456789", noNetwork, "无法识别");
        requests.clear();
        fails("https://163cn.tv/ExampleG", uri -> {
            requests.add(uri);
            return "/Next" + requests.size();
        }, "跳转次数过多");
        check(requests.size() == 5, "Max five network requests");
        System.out.println("PASS: " + checks + " NetEase playlist link checks");
        if (args.length == 1) System.out.println("Live resolved playlist ID: " + NeteasePlaylistLink.resolve(args[0]));
    }
}
