package org.quarkword.persistence.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.lib.wpkses.Emails;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpkses.KsesContext;

/**
 * WordPress's {@code sanitize_option}, which every option write applies before it stores the value. Each option
 * WordPress sanitizes has its rule (the persistence README lists them); other options are stored as given. A refused
 * value leaves the stored value as it was. Text loses lone UTF-16 surrogates first, as WordPress's database drops the
 * invalid bytes of a text and keeps the rest. Every rule looks at each character a bounded number of times, and
 * applying a rule to a value it gave changes nothing.
 */
public final class OptionSanitizing {

    private static final Kses KSES = Kses.wordPress();

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The options WordPress stores as PHP's {@code absint}. */
    private static final Set<String> ABSOLUTE_INTEGERS = Set.of(
            "thumbnail_size_w",
            "thumbnail_size_h",
            "medium_size_w",
            "medium_size_h",
            "medium_large_size_w",
            "medium_large_size_h",
            "large_size_w",
            "large_size_h",
            "mailserver_port",
            "comment_max_links",
            "page_on_front",
            "page_for_posts",
            "rss_excerpt_length",
            "default_category",
            "default_email_category",
            "default_link_category",
            "close_comments_days_old",
            "comments_per_page",
            "thread_comments_depth",
            "users_can_register",
            "start_of_week",
            "site_icon",
            "fileupload_maxk");

    /** The options WordPress stores without tags and with kses's rules for data. */
    private static final Set<String> PLAIN_TEXTS = Set.of(
            "date_format", "time_format", "mailserver_url", "mailserver_login", "mailserver_pass", "upload_path");

    /**
     * The time zone identifiers PHP knows, with the ones it keeps for backward compatibility: the Java runtime's zone
     * database, without its {@code SystemV/} zones, which PHP does not have, and with the names PHP has besides.
     */
    private static final Set<String> TIME_ZONES = timeZones();

    private OptionSanitizing() {}

    /**
     * The value WordPress stores when {@code value} is written to {@code option}, on a site that has no roles (so any
     * {@code default_role} is accepted); empty when WordPress refuses it.
     */
    public static Optional<JsonNode> stored(String option, JsonNode value) {
        return stored(option, value, role -> false);
    }

    /**
     * The value WordPress stores when {@code value} is written to {@code option}; empty when WordPress refuses it,
     * which keeps the stored value (or, for an option that does not exist yet, stores nothing). {@code roles} tells
     * whether the site has a role, for {@code default_role}.
     */
    public static Optional<JsonNode> stored(String option, JsonNode value, Predicate<String> roles) {
        Objects.requireNonNull(option, "option");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(roles, "roles");
        JsonNode given = value.isTextual() ? TextNode.valueOf(validText(value.textValue())) : value;
        if (ABSOLUTE_INTEGERS.contains(option)) {
            return Optional.of(absolute(PhpValues.toLong(given)));
        }
        if (PLAIN_TEXTS.contains(option)) {
            return Optional.of(given.isTextual() ? TextNode.valueOf(plainText(given.textValue())) : given);
        }
        switch (option) {
            case "admin_email", "new_admin_email" -> {
                if (!given.isValueNode() || given.isNull()) {
                    return Optional.empty();
                }
                String email = Emails.sanitizeEmail(PhpValues.toPhpString(given));
                return Emails.isEmail(email) ? Optional.of(TextNode.valueOf(email)) : Optional.empty();
            }
            case "posts_per_page", "posts_per_rss" -> {
                long number = PhpValues.toLong(given);
                if (number == 0) {
                    number = 1;
                }
                return Optional.of(number < -1 ? absolute(number) : integer(number));
            }
            case "default_ping_status", "default_comment_status" -> {
                return Optional.of(closes(given) ? TextNode.valueOf("closed") : given);
            }
            case "blogname", "blogdescription" -> {
                return Optional.of(given.isTextual() ? TextNode.valueOf(escapeHtml(given.textValue())) : given);
            }
            case "blog_charset" -> {
                return Optional.of(TextNode.valueOf(given.isTextual() ? charset(given.textValue()) : ""));
            }
            case "blog_public" -> {
                return Optional.of(given.isNull() ? IntNode.valueOf(1) : integer(PhpValues.toLong(given)));
            }
            case "ping_sites" -> {
                return given.isContainerNode() ? Optional.of(given) : Optional.of(pingSites(given));
            }
            case "gmt_offset" -> {
                return Optional.of(TextNode.valueOf(offset(given)));
            }
            case "siteurl", "home" -> {
                return given.isTextual() && namesHttpAddress(given.textValue())
                        ? Optional.of(TextNode.valueOf(KSES.escUrlRaw(given.textValue())))
                        : Optional.empty();
            }
            case "WPLANG" -> {
                // no language is installed besides WordPress's built-in one: only an empty value is kept
                return PhpValues.isEmpty(given) ? Optional.of(given) : Optional.empty();
            }
            case "illegal_names" -> {
                return Optional.of(listOrEmpty(pieces(given, ' ')));
            }
            case "limited_email_domains", "banned_email_domains" -> {
                List<String> domains = new ArrayList<>();
                for (String domain : pieces(given, '\n')) {
                    if (domainName(domain)) {
                        domains.add(domain);
                    }
                }
                return Optional.of(listOrEmpty(domains));
            }
            case "timezone_string" -> {
                return PhpValues.isEmpty(given) || (given.isTextual() && TIME_ZONES.contains(given.textValue()))
                        ? Optional.of(given)
                        : Optional.empty();
            }
            case "permalink_structure", "category_base", "tag_base" -> {
                if (!given.isValueNode() || given.isNull()) {
                    return Optional.of(given);
                }
                String url = KSES.escUrlRaw(PhpValues.toPhpString(given)).replace("http://", "");
                if (option.equals("permalink_structure") && !url.isEmpty() && !hasStructureTag(url)) {
                    return Optional.empty();
                }
                return Optional.of(TextNode.valueOf(url));
            }
            case "default_role" -> {
                String role = given.isValueNode() ? PhpValues.toPhpString(given) : "";
                // a role the site does not have becomes the subscriber role, when the site has that one
                return Optional.of(
                        !roles.test(role) && roles.test("subscriber") ? TextNode.valueOf("subscriber") : given);
            }
            case "moderation_keys", "disallowed_keys" -> {
                if (!given.isTextual()) {
                    return Optional.of(given);
                }
                Set<String> keys = new LinkedHashSet<>();
                for (String key : given.textValue().split("\n", -1)) {
                    String trimmed = trim(key);
                    if (!phpEmpty(trimmed)) {
                        keys.add(trimmed);
                    }
                }
                return Optional.of(TextNode.valueOf(String.join("\n", keys)));
            }
            default -> {
                return Optional.of(given);
            }
        }
    }

    /** WordPress's HTML escaping of text: '&' not encoded again where it starts a character reference. */
    static String escapeHtml(String text) {
        String special = Kses.specialChars(validText(text));
        if (special.indexOf('"') < 0 && special.indexOf('\'') < 0) {
            return special;
        }
        StringBuilder out = new StringBuilder(special.length() + 16);
        for (int i = 0; i < special.length(); i++) {
            char c = special.charAt(i);
            switch (c) {
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#039;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** A date or time format, a mail server setting or the upload path: tags removed, then kses for data. */
    static String plainText(String text) {
        return KSES.sanitize(Kses.stripTags(validText(text)), KsesContext.DATA);
    }

    /**
     * Whether the text holds, anywhere and in any case, {@code http://} or {@code https://} followed by a character
     * other than a line feed: what WordPress asks of a site address before it sanitizes it as a URL.
     */
    static boolean namesHttpAddress(String text) {
        for (int i = 0; i + 7 < text.length(); i++) {
            if (!text.regionMatches(true, i, "http", 0, 4)) {
                continue;
            }
            int after = i + 4;
            if (after < text.length() && (text.charAt(after) == 's' || text.charAt(after) == 'S')) {
                after++;
            }
            if (text.startsWith("://", after) && after + 3 < text.length() && text.charAt(after + 3) != '\n') {
                return true;
            }
        }
        return false;
    }

    /** The text without lone UTF-16 surrogates, which stand for bytes that are not UTF-8: the rest is kept. */
    static String validText(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean pair = Character.isHighSurrogate(c)
                    && i + 1 < text.length()
                    && Character.isLowSurrogate(text.charAt(i + 1));
            boolean lone = !pair && Character.isSurrogate(c);
            if (lone && out == null) {
                out = new StringBuilder(text.length());
                out.append(text, 0, i);
            }
            if (!lone && out != null) {
                out.append(c);
                if (pair) {
                    out.append(text.charAt(i + 1));
                }
            }
            if (pair) {
                i++;
            }
        }
        return out == null ? text : out.toString();
    }

    /**
     * WordPress closes comments or pings on {@code "0"}, {@code ""} and a number PHP writes as "0" (0 and 0.0, not
     * -0.0); false and null are kept.
     */
    private static boolean closes(JsonNode value) {
        if (value.isTextual()) {
            return value.textValue().equals("0") || value.textValue().isEmpty();
        }
        return value.isNumber() && PhpValues.toPhpString(value).equals("0");
    }

    /** A character set name: only ASCII letters, digits, '_' and '-' are kept. */
    private static String charset(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The update services: one URL per line, trimmed and sanitized, empty lines (and "0") dropped. */
    private static JsonNode pingSites(JsonNode value) {
        String text = value.isNull() ? "" : PhpValues.toPhpString(value);
        List<String> urls = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            String trimmed = trim(line);
            if (phpEmpty(trimmed)) {
                continue;
            }
            String url = KSES.escUrlRaw(trimmed);
            if (!phpEmpty(url)) {
                urls.add(url);
            }
        }
        return TextNode.valueOf(String.join("\n", urls));
    }

    /** The offset from UTC: a number as PHP writes it, with every character but digits, ':', '.' and '-' removed. */
    private static String offset(JsonNode value) {
        boolean numeric = value.isNumber() || (value.isTextual() && PhpValues.isNumeric(value.textValue()));
        if (!numeric) {
            return "";
        }
        String text = PhpValues.toPhpString(value);
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '0' && c <= '9') || c == ':' || c == '.' || c == '-') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * The trimmed, non-empty pieces of a list: a JSON array's or object's values, or a text split at {@code separator};
     * pieces that are empty or "0" are dropped.
     */
    private static List<String> pieces(JsonNode value, char separator) {
        List<String> raw = new ArrayList<>();
        if (value.isContainerNode()) {
            value.forEach(item -> raw.add(item.isValueNode() ? PhpValues.toPhpString(item) : "Array"));
        } else {
            String text = value.isNull() ? "" : PhpValues.toPhpString(value);
            int start = 0;
            for (int i = 0; i <= text.length(); i++) {
                if (i == text.length() || text.charAt(i) == separator) {
                    raw.add(text.substring(start, i));
                    start = i + 1;
                }
            }
        }
        List<String> kept = new ArrayList<>();
        for (String piece : raw) {
            String trimmed = trim(piece);
            if (!phpEmpty(trimmed)) {
                kept.add(trimmed);
            }
        }
        return kept;
    }

    private static JsonNode listOrEmpty(List<String> items) {
        if (items.isEmpty()) {
            return TextNode.valueOf("");
        }
        ArrayNode list = NODES.arrayNode();
        items.forEach(list::add);
        return list;
    }

    /**
     * A domain of an e-mail domain list: ASCII letters, digits, '-' and '.', without "--" or "..". Any length is
     * checked (README D1: WordPress's pattern gives up on thousands of characters and drops the domain).
     */
    private static boolean domainName(String domain) {
        if (domain.contains("--") || domain.contains("..")) {
            return false;
        }
        for (int i = 0; i < domain.length(); i++) {
            char c = domain.charAt(i);
            boolean allowed =
                    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' || c == '.';
            if (!allowed) {
                return false;
            }
        }
        return !domain.isEmpty();
    }

    /** Whether a permalink structure holds a structure tag: '%', at least one character but '/' and '%', '%'. */
    private static boolean hasStructureTag(String structure) {
        int open = -1;
        for (int i = 0; i < structure.length(); i++) {
            char c = structure.charAt(i);
            if (c == '%') {
                if (open >= 0 && i > open + 1) {
                    return true;
                }
                open = i;
            } else if (c == '/') {
                open = -1;
            }
        }
        return false;
    }

    /** PHP's {@code trim}: spaces, tabs, line breaks, NUL and vertical tabs at both ends. */
    private static String trim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0 || c == 0x0B;
    }

    /** PHP's {@code empty} of a text: "" and "0". */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }

    /** An integer as the options hold one: an int node when it fits. */
    private static JsonNode integer(long number) {
        return number == (int) number ? IntNode.valueOf((int) number) : LongNode.valueOf(number);
    }

    /** PHP's {@code abs} of an integer: the smallest one has no integer opposite and becomes a float. */
    private static JsonNode absolute(long number) {
        if (number == Long.MIN_VALUE) {
            return DoubleNode.valueOf(-(double) Long.MIN_VALUE);
        }
        return integer(Math.abs(number));
    }

    private static Set<String> timeZones() {
        Set<String> zones = new HashSet<>();
        for (String zone : ZoneId.getAvailableZoneIds()) {
            if (!zone.startsWith("SystemV/")) {
                zones.add(zone);
            }
        }
        zones.addAll(Set.of("EST", "MST", "HST", "ROC", "GMT+0", "GMT-0", "Factory"));
        return Set.copyOf(zones);
    }
}
