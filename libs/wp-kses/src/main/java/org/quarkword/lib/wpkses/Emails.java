package org.quarkword.lib.wpkses;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * WordPress's e-mail address check ({@code is_email}) and cleaning ({@code sanitize_email}), as hand-written scans that
 * look at every character a bounded number of times. An address the check accepts is one the cleaning leaves
 * unchanged. One difference: WordPress's
 * {@code is_email} accepts a local part ending in a line feed ({@code "a\n@b.co"}, which {@code sanitize_email} then
 * turns into {@code a@b.co}); this check refuses it.
 */
public final class Emails {

    private Emails() {}

    /**
     * Whether {@code text} is an e-mail address as {@code is_email} decides it: at least 6 characters; an '@' after the
     * first character; a local part of letters, digits and {@code !#$%&'*+/=?^_`{|}~.-}; a domain of at least two
     * dot-separated labels, without "..", not starting or ending with a dot or whitespace, each label of ASCII
     * letters, digits and '-' and not starting or ending with '-'. Nothing is trimmed.
     *
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public static boolean isEmail(String text) {
        Objects.requireNonNull(text, "text");
        if (text.length() < 6) {
            return false;
        }
        int at = text.indexOf('@');
        if (at < 1) {
            return false;
        }
        for (int i = 0; i < at; i++) {
            if (!localChar(text.charAt(i))) {
                return false;
            }
        }
        int start = at + 1;
        int labels = 0;
        int labelStart = start;
        for (int i = start; i <= text.length(); i++) {
            if (i == text.length() || text.charAt(i) == '.') {
                if (!label(text, labelStart, i)) {
                    return false;
                }
                labels++;
                labelStart = i + 1;
            } else if (!domainChar(text.charAt(i))) {
                return false;
            }
        }
        return labels >= 2;
    }

    /**
     * WordPress's {@code sanitize_email}: the text cleaned into an address, or {@code ""} when nothing usable is left.
     * Text shorter than 6 bytes (UTF-8) or without an '@' after its first character gives {@code ""}. The local part
     * (before the first '@', even when the text starts with it) keeps only the characters an address allows there. The
     * domain loses every run of two or more dots, then white space, NUL and dots at its ends; each dot-separated label
     * loses white space, NUL and '-' at its ends and every character but ASCII letters, digits and '-'; empty labels
     * are dropped, and fewer than two labels give {@code ""}. The text is not checked further: {@link #isEmail} tells
     * whether the result is an address.
     *
     * @throws NullPointerException if {@code text} is {@code null}
     */
    public static String sanitizeEmail(String text) {
        Objects.requireNonNull(text, "text");
        if (text.getBytes(StandardCharsets.UTF_8).length < 6) {
            return "";
        }
        if (text.indexOf('@', 1) < 0) {
            return "";
        }
        // the parts split at the first '@', which may be the first character
        int at = text.indexOf('@');
        StringBuilder local = new StringBuilder(at);
        for (int i = 0; i < at; i++) {
            char c = text.charAt(i);
            if (localChar(c)) {
                local.append(c);
            }
        }
        if (local.isEmpty()) {
            return "";
        }
        String domain = withoutDotRuns(text.substring(at + 1));
        domain = trim(domain, ".");
        if (domain.isEmpty()) {
            return "";
        }
        List<String> labels = new ArrayList<>();
        int count = 0;
        int start = 0;
        for (int i = 0; i <= domain.length(); i++) {
            if (i == domain.length() || domain.charAt(i) == '.') {
                count++;
                String label = trim(domain.substring(start, i), "-");
                StringBuilder kept = new StringBuilder(label.length());
                for (int j = 0; j < label.length(); j++) {
                    char c = label.charAt(j);
                    if (domainChar(c)) {
                        kept.append(c);
                    }
                }
                if (!kept.isEmpty()) {
                    labels.add(kept.toString());
                }
                start = i + 1;
            }
        }
        if (count < 2 || labels.size() < 2) {
            return "";
        }
        return local + "@" + String.join(".", labels);
    }

    /** The text without any run of two or more dots. */
    private static String withoutDotRuns(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            if (text.charAt(i) == '.') {
                int end = i;
                while (end < text.length() && text.charAt(end) == '.') {
                    end++;
                }
                if (end - i == 1) {
                    out.append('.');
                }
                i = end;
            } else {
                out.append(text.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    /** PHP's {@code trim} with white space, NUL and vertical tab, plus {@code extra}. */
    private static String trim(String text, String extra) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start), extra)) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1), extra)) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c, String extra) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == 0x0B || extra.indexOf(c) >= 0;
    }

    private static boolean label(String text, int start, int end) {
        if (start == end) {
            return false;
        }
        return text.charAt(start) != '-' && text.charAt(end - 1) != '-';
    }

    private static boolean localChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || digit(c) || "!#$%&'*+/=?^_`{|}~.-".indexOf(c) >= 0;
    }

    private static boolean domainChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || digit(c) || c == '-';
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }
}
