package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.BlockTemplatesView.TemplateView;
import org.quarkword.restwp.Fields;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.runtime.ContextFilter;
import org.quarkword.restwp.runtime.RestJson;

/**
 * What WordPress's template routes print of a template: the object in its field order, where it originally comes
 * from, its id as the routes read it, and the errors the routes answer.
 */
final class TemplateRecords {

    private TemplateRecords() {}

    /** A template's dates as WordPress's {@code mysql_to_rfc3339} prints them, without a zone. */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private static final String BLOCK_DELIMITER = "<!-- wp:";

    /**
     * The texts of a template object the routes compute: its content as they print it (its pattern blocks resolved,
     * written again in the canonical block form), its rendered title and its author's text.
     */
    record Texts(String content, String renderedTitle, JsonNode authorText) {}

    /**
     * The template as the routes of {@code postType} print it, its fields selected by {@code fields} and filtered by
     * {@code context}: {@code id, theme, content{raw, block_version}, slug, source, origin, type, description,
     * title{raw, rendered}, status, wp_id, has_theme_file}, {@code is_custom} on the templates' routes, {@code author},
     * {@code area} for a template part, {@code modified, date, author_text, original_source}.
     */
    static JsonNode prepare(
            TemplateView template, String postType, Fields.Selection fields, String context, Texts texts) {
        ObjectNode data = RestJson.NODES.objectNode();
        if (fields.includes("id")) {
            data.put("id", template.id());
        }
        if (fields.includes("theme")) {
            data.put("theme", template.theme());
        }
        if (fields.includes("content")) {
            ObjectNode content = data.putObject("content");
            if (fields.includes("content.raw")) {
                content.put("raw", texts.content());
            }
            if (fields.includes("content.block_version")) {
                content.put("block_version", texts.content().contains(BLOCK_DELIMITER) ? 1 : 0);
            }
        }
        if (fields.includes("slug")) {
            data.put("slug", template.slug());
        }
        if (fields.includes("source")) {
            data.put("source", template.source());
        }
        if (fields.includes("origin")) {
            optional(data, "origin", template.origin());
        }
        if (fields.includes("type")) {
            data.put("type", template.type());
        }
        if (fields.includes("description")) {
            data.put("description", template.description());
        }
        if (fields.includes("title")) {
            ObjectNode title = data.putObject("title");
            if (fields.includes("title.raw")) {
                title.put("raw", template.title());
            }
            if (fields.includes("title.rendered")) {
                title.put("rendered", texts.renderedTitle());
            }
        }
        if (fields.includes("status")) {
            data.put("status", template.status());
        }
        if (fields.includes("wp_id")) {
            data.put("wp_id", template.wpId().map(PostId::value).orElse(0L));
        }
        if (fields.includes("has_theme_file")) {
            data.put("has_theme_file", template.hasThemeFile());
        }
        // the parts' schema has no is_custom, so only the templates' routes select it
        if (fields.includes("is_custom")) {
            data.put("is_custom", template.isCustom());
        }
        if (fields.includes("author")) {
            data.put("author", template.author().map(UserId::value).orElse(0L));
        }
        if (fields.includes("area") && TemplatesController.PART.equals(template.type())) {
            optional(data, "area", template.area());
        }
        if (fields.includes("modified")) {
            optional(data, "modified", template.modified().map(DATE::format));
        }
        if (fields.includes("date")) {
            optional(data, "date", template.date().map(DATE::format));
        }
        if (fields.includes("author_text")) {
            data.set("author_text", texts.authorText());
        }
        if (fields.includes("original_source")) {
            data.put("original_source", originalSource(template));
        }
        return ContextFilter.apply(data, TemplateSchema.of(postType), context);
    }

    private static void optional(ObjectNode data, String name, Optional<String> value) {
        if (value.isPresent()) {
            data.put(name, value.get());
        } else {
            data.putNull(name);
        }
    }

    /**
     * Where a template originally comes from, as WordPress tells it: {@code theme} for a template with a theme file
     * whose origin is {@code theme} or empty (so a theme's file, and a row saved from it before origins were stored);
     * else {@code plugin} for the origin {@code plugin}; else {@code site} for a stored template without theme file
     * and without author; else {@code user}.
     */
    static String originalSource(TemplateView template) {
        boolean noOrigin = template.origin().map(TemplateRecords::phpEmpty).orElse(true);
        if (template.hasThemeFile()
                && (template.origin().filter("theme"::equals).isPresent()
                        || (noOrigin
                                && (template.source().equals("theme")
                                        || template.source().equals("custom"))))) {
            return "theme";
        }
        if (template.origin().filter("plugin"::equals).isPresent()) {
            return "plugin";
        }
        if (!template.hasThemeFile()
                && template.source().equals("custom")
                && template.author().isEmpty()) {
            return "site";
        }
        return "user";
    }

    /** PHP's {@code empty()} of a text: {@code ""} and {@code "0"}. */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }

    /**
     * WordPress's id of a template route: the route's value read as WordPress's id sanitiser reads it, which
     * URL-decodes it once ({@code +} as a space) and, when its last {@code /} is not preceded by another {@code /},
     * doubles that slash ({@code theme/slug} reads as {@code theme//slug}); for a last slash at the start WordPress
     * looks at the value's last character instead, as PHP's {@code substr} reads a position of -1. Over HTTP the route
     * WordPress matches is the path as sent, so that one decoding is the only one; this server's route is the path
     * decoded once already, so only the {@code +} is left to read.
     */
    static String sanitizeId(String id) {
        String decoded = id.replace('+', ' ');
        int last = decoded.lastIndexOf('/');
        if (last < 0) {
            return decoded;
        }
        char before = decoded.charAt(last == 0 ? decoded.length() - 1 : last - 1);
        if (before == '/') {
            return decoded;
        }
        return decoded.substring(0, last) + "/" + decoded.substring(last);
    }

    /** The refusal of every read to a caller who may not read templates, and of every write to one who may not edit. */
    static RestError cannotManage(int status) {
        return RestError.of(
                "rest_cannot_manage_templates",
                "Sorry, you are not allowed to access the templates on this site.",
                status);
    }

    static RestError notFound() {
        return RestError.of("rest_template_not_found", "No templates exist with that id.", 404);
    }

    /** The refusal of every write: templates and template parts are served read-only. */
    static RestError readOnly() {
        return RestError.of("rest_not_implemented", "Templates are read-only.", 501);
    }
}
