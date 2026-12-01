package com.xingyu.music.ui;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.URLSpan;
import android.widget.TextView;

/** Lightweight native Markdown renderer for Agent answers. No WebView or new Gradle dependency. */
public final class MarkdownRenderer {
    private MarkdownRenderer() { }

    public static void apply(TextView view, String markdown) {
        if (view == null) return;
        String source = markdown == null ? "" : markdown.replace("\r\n", "\n");
        SpannableStringBuilder out = new SpannableStringBuilder();
        boolean codeBlock = false;
        String[] lines = source.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.startsWith("```")) {
                codeBlock = !codeBlock;
                continue;
            }
            int lineStart = out.length();
            if (codeBlock) {
                out.append(line);
                if (i < lines.length - 1) out.append('\n');
                int lineEnd = out.length();
                out.setSpan(new TypefaceSpan("monospace"), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new BackgroundColorSpan(Color.argb(42, 128, 128, 160)), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }

            int heading = headingLevel(line);
            String content = line;
            boolean quote = false;
            if (heading > 0) content = line.substring(Math.min(line.length(), heading + 1)).trim();
            else if (trimmed.startsWith("> ")) { quote = true; content = "│ " + trimmed.substring(2); }
            else if (trimmed.matches("^[-+*]\\s+.*")) content = "• " + trimmed.substring(2).trim();
            else if (trimmed.equals("---") || trimmed.equals("***") || trimmed.equals("___")) content = "────────";

            appendInline(out, content);
            int lineEnd = out.length();
            if (heading > 0 && lineEnd > lineStart) {
                out.setSpan(new StyleSpan(Typeface.BOLD), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new RelativeSizeSpan(heading == 1 ? 1.26f : heading == 2 ? 1.16f : 1.08f), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (quote && lineEnd > lineStart) {
                out.setSpan(new ForegroundColorSpan(Ui.TEXT_2), lineStart, lineEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (i < lines.length - 1) out.append('\n');
        }
        view.setText(out, TextView.BufferType.SPANNABLE);
        view.setMovementMethod(LinkMovementMethod.getInstance());
        view.setLinksClickable(true);
    }

    private static int headingLevel(String line) {
        int n = 0;
        while (n < line.length() && n < 6 && line.charAt(n) == '#') n++;
        return n > 0 && n < line.length() && Character.isWhitespace(line.charAt(n)) ? n : 0;
    }

    private static void appendInline(SpannableStringBuilder out, String text) {
        int i = 0;
        while (i < text.length()) {
            if (text.startsWith("**", i) || text.startsWith("__", i)) {
                String marker = text.substring(i, i + 2);
                int end = text.indexOf(marker, i + 2);
                if (end > i + 2) {
                    int start = out.length();
                    appendInline(out, text.substring(i + 2, end));
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 2; continue;
                }
            }
            char c = text.charAt(i);
            if ((c == '*' || c == '_') && i + 1 < text.length()) {
                int end = text.indexOf(c, i + 1);
                if (end > i + 1) {
                    int start = out.length();
                    appendInline(out, text.substring(i + 1, end));
                    out.setSpan(new StyleSpan(Typeface.ITALIC), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1; continue;
                }
            }
            if (c == '`') {
                int end = text.indexOf('`', i + 1);
                if (end > i + 1) {
                    int start = out.length();
                    out.append(text, i + 1, end);
                    out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new BackgroundColorSpan(Color.argb(38, 128, 128, 160)), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = end + 1; continue;
                }
            }
            if (c == '[') {
                int close = text.indexOf(']', i + 1);
                if (close > i + 1 && close + 1 < text.length() && text.charAt(close + 1) == '(') {
                    int urlEnd = text.indexOf(')', close + 2);
                    if (urlEnd > close + 2) {
                        String label = text.substring(i + 1, close);
                        String url = text.substring(close + 2, urlEnd).trim();
                        int start = out.length();
                        out.append(label);
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            out.setSpan(new URLSpan(url), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                            out.setSpan(new ForegroundColorSpan(Ui.CYAN), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                            out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                        i = urlEnd + 1; continue;
                    }
                }
            }
            if (c == '\\' && i + 1 < text.length() && "*_[`]#>".indexOf(text.charAt(i + 1)) >= 0) {
                out.append(text.charAt(i + 1)); i += 2; continue;
            }
            out.append(c);
            i++;
        }
    }
}
