package com.xingyu.music.ui;

/** Safe UTF-16 reveal boundaries and timings for already-rendered rich answers.
 * The full Markdown is parsed once before this UI-only animation starts.
 */
public final class AgentAnswerReveal {
    private AgentAnswerReveal() { }

    /** Never split a surrogate pair or place the caret before a combining mark. */
    public static int safeEnd(String text, int proposed) {
        if (text == null) return 0;
        final int len = text.length();
        int n = Math.max(0, Math.min(proposed, len));
        if (n > 0 && n < len && Character.isHighSurrogate(text.charAt(n - 1))
                && Character.isLowSurrogate(text.charAt(n))) n++;
        // Keep combining accents and variation selectors attached to the previous codepoint.
        while (n < len) {
            int codepoint = text.codePointAt(n);
            int type = Character.getType(codepoint);
            if (type != Character.NON_SPACING_MARK && type != Character.COMBINING_SPACING_MARK
                    && type != Character.ENCLOSING_MARK && codepoint != 0xFE0F) break;
            n += Character.charCount(codepoint);
        }
        return Math.min(n, len);
    }

    /** Fast and restrained: progressive, not an artificial 20-second letter-by-letter wait. */
    public static long durationMillis(int count) {
        return Math.max(620L, Math.min(3800L, Math.round(count * 2.25d)));
    }
}
