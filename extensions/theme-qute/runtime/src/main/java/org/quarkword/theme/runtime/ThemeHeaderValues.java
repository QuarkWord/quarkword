package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpkses.Allowlist;
import org.quarkword.lib.wpkses.Kses;

/**
 * The header values of a theme's {@code style.css} as WordPress's {@code WP_Theme} gives them: {@link #get()} with
 * each header sanitised, {@link #display()} with markup added on top. Immutable; never throws for any input.
 */
public final class ThemeHeaderValues {

    /** The headers of a theme style sheet, key -> header name, in WordPress's order. */
    public static final Map<String, String> STYLE_HEADERS = styleHeaders();

    /**
     * WordPress's bundled default themes, directory -> Name. A theme with one of these names in another directory has
     * its directory appended to its name.
     */
    private static final Map<String, String> DEFAULT_THEMES = Map.ofEntries(
            Map.entry("classic", "WordPress Classic"),
            Map.entry("default", "WordPress Default"),
            Map.entry("twentyten", "Twenty Ten"),
            Map.entry("twentyeleven", "Twenty Eleven"),
            Map.entry("twentytwelve", "Twenty Twelve"),
            Map.entry("twentythirteen", "Twenty Thirteen"),
            Map.entry("twentyfourteen", "Twenty Fourteen"),
            Map.entry("twentyfifteen", "Twenty Fifteen"),
            Map.entry("twentysixteen", "Twenty Sixteen"),
            Map.entry("twentyseventeen", "Twenty Seventeen"),
            Map.entry("twentynineteen", "Twenty Nineteen"),
            Map.entry("twentytwenty", "Twenty Twenty"),
            Map.entry("twentytwentyone", "Twenty Twenty-One"),
            Map.entry("twentytwentytwo", "Twenty Twenty-Two"),
            Map.entry("twentytwentythree", "Twenty Twenty-Three"),
            Map.entry("twentytwentyfour", "Twenty Twenty-Four"),
            Map.entry("twentytwentyfive", "Twenty Twenty-Five"));

    /** The tags a theme's Name and Status may hold. */
    private static final Allowlist HEADER_TAGS = Allowlist.builder()
            .attribute("abbr", "title")
            .attribute("acronym", "title")
            .element("code")
            .element("em")
            .element("strong")
            .build();

    /** The tags a theme's Author and Description may hold: the header tags and links. */
    private static final Allowlist HEADER_TAGS_WITH_LINKS = HEADER_TAGS.toBuilder()
            .attribute("a", "href")
            .attribute("a", "title")
            .build();

    private static final String PUBLISH = "publish";
    private static final String ANONYMOUS = "Anonymous";

    private final Map<String, String> get;
    private final Map<String, String> display;
    private final JsonNode tags;

    private ThemeHeaderValues(Map<String, String> get, Map<String, String> display, JsonNode tags) {
        this.get = get;
        this.display = display;
        this.tags = tags;
    }

    /**
     * The values of the theme in directory {@code stylesheet} ({@code group/theme} for a nested theme) whose
     * {@code style.css} headers are {@code raw}, as {@link org.quarkword.theme.FileHeaders#read} gives them for
     * {@link #STYLE_HEADERS}. A missing or null header reads as "".
     */
    public static ThemeHeaderValues of(String stylesheet, Map<String, String> raw) {
        String directory = stylesheet == null ? "" : stylesheet;
        Map<String, String> headers = new LinkedHashMap<>();
        for (String key : STYLE_HEADERS.keySet()) {
            String value = raw == null ? null : raw.get(key);
            headers.put(key, value == null ? "" : value);
        }
        String name = headers.get("Name");
        for (Map.Entry<String, String> theme : DEFAULT_THEMES.entrySet()) {
            if (theme.getValue().equals(name) && !theme.getKey().equals(baseName(directory))) {
                headers.put("Name", name + "/" + directory);
            }
        }

        Kses kses = Kses.wordPress();
        Map<String, String> get = new LinkedHashMap<>();
        List<String> tagValues = new ArrayList<>();
        List<Integer> tagIndexes = new ArrayList<>();
        for (Map.Entry<String, String> header : headers.entrySet()) {
            String value = header.getValue();
            switch (header.getKey()) {
                case "Name" -> get.put("Name", kses.sanitize(value, HEADER_TAGS));
                case "Status" -> get.put("Status", falsy(value) ? PUBLISH : kses.sanitize(value, HEADER_TAGS));
                case "Author", "Description" -> get.put(header.getKey(), kses.sanitize(value, HEADER_TAGS_WITH_LINKS));
                case "ThemeURI", "AuthorURI" -> get.put(header.getKey(), kses.escUrlRaw(value));
                case "Version", "RequiresWP", "RequiresPHP", "UpdateURI" ->
                    get.put(header.getKey(), Kses.stripTags(value));
                case "Tags" -> {
                    String[] parts = Kses.stripTags(value).split(",", -1);
                    for (int i = 0; i < parts.length; i++) {
                        String tag = phpTrim(parts[i]);
                        if (!falsy(tag)) {
                            tagIndexes.add(i);
                            tagValues.add(tag);
                        }
                    }
                }
                default -> get.put(header.getKey(), value);
            }
        }

        Map<String, String> display = new LinkedHashMap<>();
        for (String key : STYLE_HEADERS.keySet()) {
            switch (key) {
                case "Name" -> display.put(key, falsy(get.get(key)) ? Kses.escAttr(directory) : get.get(key));
                case "Description" -> display.put(key, Texturize.wordPress().apply(get.get(key)));
                case "Author" -> {
                    String author = get.get(key);
                    String authorUri = get.get("AuthorURI");
                    if (!falsy(authorUri)) {
                        display.put(key, "<a href=\"" + kses.escUrl(authorUri) + "\">" + author + "</a>");
                    } else {
                        display.put(key, falsy(author) ? ANONYMOUS : author);
                    }
                }
                case "ThemeURI", "AuthorURI" -> display.put(key, kses.escUrl(get.get(key)));
                case "Tags" -> display.put(key, String.join(", ", tagValues));
                default -> display.put(key, get.get(key));
            }
        }
        return new ThemeHeaderValues(
                Collections.unmodifiableMap(get),
                Collections.unmodifiableMap(display),
                tagsNode(tagIndexes, tagValues));
    }

    /**
     * The sanitised headers in {@link #STYLE_HEADERS} order, without Tags (see {@link #tags()}): Name and Status keep
     * only {@code abbr}, {@code acronym}, {@code code}, {@code em} and {@code strong}, and a Status header that is
     * empty or {@code 0} as written is {@code publish} (one that holds only removed tags stays empty); Author and
     * Description also keep links; the URIs are sanitised as URLs; Version and the Requires and Update headers lose
     * their tags; Template, Text Domain and Domain Path are as written.
     */
    public Map<String, String> get() {
        return get;
    }

    /**
     * The headers with markup, in {@link #STYLE_HEADERS} order: an empty Name shows the escaped directory, the
     * Description is texturized, the Author is linked to the Author URI (or reads "Anonymous" when both are empty), the
     * Tags are joined with ", " and the URIs are escaped for HTML.
     */
    public Map<String, String> display() {
        return display;
    }

    /**
     * The Tags header split on commas, each tag trimmed, empty ones dropped: a list when no tag was dropped, else an
     * object keyed by each tag's original position, as WordPress's JSON writes it. A copy; callers may change it.
     */
    public JsonNode tags() {
        return tags.deepCopy();
    }

    private static JsonNode tagsNode(List<Integer> indexes, List<String> values) {
        boolean list = true;
        for (int i = 0; i < indexes.size(); i++) {
            if (indexes.get(i) != i) {
                list = false;
                break;
            }
        }
        if (list) {
            ArrayNode array = JsonNodeFactory.instance.arrayNode();
            values.forEach(array::add);
            return array;
        }
        ObjectNode object = JsonNodeFactory.instance.objectNode();
        for (int i = 0; i < indexes.size(); i++) {
            object.put(String.valueOf(indexes.get(i)), values.get(i));
        }
        return object;
    }

    /** PHP's truth test for a string: "" and "0" are false. */
    private static boolean falsy(String value) {
        return value == null || value.isEmpty() || value.equals("0");
    }

    private static String baseName(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    /** PHP's trim with its default characters: space, tab, LF, CR, NUL and vertical tab. */
    private static String phpTrim(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && trimmed(value.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }

    private static Map<String, String> styleHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Name", "Theme Name");
        headers.put("ThemeURI", "Theme URI");
        headers.put("Description", "Description");
        headers.put("Author", "Author");
        headers.put("AuthorURI", "Author URI");
        headers.put("Version", "Version");
        headers.put("Template", "Template");
        headers.put("Status", "Status");
        headers.put("Tags", "Tags");
        headers.put("TextDomain", "Text Domain");
        headers.put("DomainPath", "Domain Path");
        headers.put("RequiresWP", "Requires at least");
        headers.put("RequiresPHP", "Requires PHP");
        headers.put("UpdateURI", "Update URI");
        return Collections.unmodifiableMap(headers);
    }
}
