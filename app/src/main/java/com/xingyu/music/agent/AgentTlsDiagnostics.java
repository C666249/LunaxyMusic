package com.xingyu.music.agent;

import java.util.Locale;

/** Diagnostic only. Never replaces the platform TLS trust manager or hostname verifier. */
public final class AgentTlsDiagnostics {
    private AgentTlsDiagnostics() { }

    public static boolean isCertificateTrustFailure(Throwable error) {
        int depth = 0;
        for (Throwable e = error; e != null && depth++ < 12; e = e.getCause()) {
            String name = e.getClass().getName();
            String message = e.getMessage();
            String lower = message == null ? "" : message.toLowerCase(Locale.ROOT);
            if ("java.security.cert.CertPathValidatorException".equals(name)
                    || "java.security.cert.CertPathBuilderException".equals(name)
                    || lower.contains("trust anchor for certification path not found")
                    || lower.contains("unable to find valid certification path")
                    || lower.contains("certification path not found")) return true;
        }
        return false;
    }

    public static String userMessage(Throwable error) {
        if (!isCertificateTrustFailure(error)) return null;
        return "Agnes HTTPS 证书无法通过手机系统验证，尚未开始调用音乐工具。"
                + "请检查系统日期时间，暂时关闭 VPN/代理/HTTPS 扫描并尝试移动数据；"
                + "若仍失败，可在 Agent 设置中明确选择 Agnes 官方备用线路后保存测试。"
                + "Lunaxy 不会跳过证书验证，也不会自动向其他域名发送 API Key。";
    }
}
