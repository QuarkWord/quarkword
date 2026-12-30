package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.theme.GlobalStylesData.ThemeFileLink;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Links;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.runtime.RestJson;

/**
 * What WordPress's global styles routes print besides the data itself: the item schema and the revision schema as
 * WordPress describes them, the routes' arguments, the {@code wp:theme-file} links of a theme.json document and the
 * errors the routes answer.
 */
final class GlobalStylesRecords {

    private GlobalStylesRecords() {}

    /** The item schema of {@code /wp/v2/global-styles/<id>}, which also filters the theme item by context. */
    static final ObjectNode SCHEMA = TypesController.parse("""
            {
              "$schema": "http://json-schema.org/draft-04/schema#",
              "title": "wp_global_styles",
              "type": "object",
              "properties": {
                "id": {"description": "ID of global styles config.", "type": "integer", "context": ["embed", "view", "edit"], "readonly": true},
                "styles": {"description": "Global styles.", "type": ["object"], "context": ["view", "edit"]},
                "settings": {"description": "Global settings.", "type": ["object"], "context": ["view", "edit"]},
                "title": {
                  "description": "Title of the global styles variation.",
                  "type": ["object", "string"],
                  "default": "",
                  "context": ["embed", "view", "edit"],
                  "properties": {
                    "raw": {"description": "Title for the global styles variation, as it exists in the database.", "type": "string", "context": ["view", "edit", "embed"]},
                    "rendered": {"description": "HTML title for the post, transformed for display.", "type": "string", "context": ["view", "edit", "embed"], "readonly": true}
                  }
                }
              }
            }
            """);

    /** The item schema of the global styles revisions routes. */
    static final ObjectNode REVISION_SCHEMA = TypesController.parse("""
            {
              "$schema": "http://json-schema.org/draft-04/schema#",
              "title": "wp_global_styles-revision",
              "type": "object",
              "properties": {
                "author": {"description": "The ID for the author of the revision.", "type": "integer", "context": ["view", "edit", "embed"]},
                "date": {"description": "The date the revision was published, in the site's timezone.", "type": "string", "format": "date-time", "context": ["view", "edit", "embed"]},
                "date_gmt": {"description": "The date the revision was published, as GMT.", "type": "string", "format": "date-time", "context": ["view", "edit"]},
                "id": {"description": "ID of global styles config.", "type": "integer", "context": ["embed", "view", "edit"], "readonly": true},
                "modified": {"description": "The date the revision was last modified, in the site's timezone.", "type": "string", "format": "date-time", "context": ["view", "edit"]},
                "modified_gmt": {"description": "The date the revision was last modified, as GMT.", "type": "string", "format": "date-time", "context": ["view", "edit"]},
                "parent": {"description": "The ID for the parent of the revision.", "type": "integer", "context": ["view", "edit", "embed"]},
                "styles": {"description": "Global styles.", "type": ["object"], "context": ["view", "edit"]},
                "settings": {"description": "Global settings.", "type": ["object"], "context": ["view", "edit"]}
              }
            }
            """);

    /** The relation of a theme file a document's styles name. */
    static final String THEME_FILE = "https://api.w.org/theme-file";

    /** The theme routes' one argument, the stylesheet. */
    static Arg stylesheetArg() {
        return routeArg("stylesheet", "The theme identifier", "string");
    }

    /** The item route's GET argument, the post id. */
    static Arg idArg() {
        return routeArg("id", "ID of global styles config.", "integer");
    }

    /** A route argument of {@code type}, checked and sanitized by its schema while the arguments are sanitized. */
    static Arg routeArg(String name, String description, String type) {
        ObjectNode schema = RestJson.NODES.objectNode();
        schema.put("description", description);
        schema.put("type", type);
        return new Arg(name, schema, false, Optional.empty(), Arg.Phase.SANITIZE, Optional.empty());
    }

    /**
     * The write endpoint's arguments in WordPress's order, each checked by its schema with the other arguments before
     * any is sanitized: {@code styles} and {@code settings} (objects) and {@code title} (an object or a text).
     */
    static List<Arg> writeArgs() {
        ObjectNode styles = SCHEMA.at("/properties/styles").deepCopy();
        styles.remove("context");
        ObjectNode settings = SCHEMA.at("/properties/settings").deepCopy();
        settings.remove("context");
        ObjectNode title = RestJson.NODES.objectNode();
        JsonNode described = SCHEMA.at("/properties/title");
        title.set("description", described.get("description").deepCopy());
        title.set("type", described.get("type").deepCopy());
        title.set("properties", described.get("properties").deepCopy());
        return List.of(written("styles", styles), written("settings", settings), written("title", title));
    }

    private static Arg written(String name, ObjectNode schema) {
        return new Arg(name, schema, false, Optional.empty(), Arg.Phase.VALIDATE, Optional.empty());
    }

    /**
     * The {@code wp:theme-file} links of {@code links} added to {@code to} in order, each with its {@code name},
     * {@code target} and {@code type}: the MIME type {@code types} (the caller's file types, extension patterns such as
     * {@code jpg|jpeg|jpe} with their MIME types, in lookup order) gives the file's extension, or false when none does.
     */
    static Links withThemeFiles(Links to, List<ThemeFileLink> links, List<Map.Entry<String, String>> types) {
        Links all = to;
        for (ThemeFileLink link : links) {
            Map<String, JsonNode> attributes = new LinkedHashMap<>();
            attributes.put("name", TextNode.valueOf(link.name()));
            attributes.put("target", TextNode.valueOf(link.target()));
            attributes.put(
                    "type",
                    fileType(link.href(), types)
                            .<JsonNode>map(TextNode::valueOf)
                            .orElse(BooleanNode.FALSE));
            all = all.add(THEME_FILE, link.href(), attributes);
        }
        return all;
    }

    /**
     * WordPress's {@code wp_check_filetype} type of {@code file}: the type of the first pattern one of whose extensions
     * ends the name after a dot, ignoring ASCII case; none when no pattern does.
     */
    static Optional<String> fileType(String file, List<Map.Entry<String, String>> types) {
        // the end of the name also matches before one final line feed, as the pattern's $ does
        String name = file.endsWith("\n") ? file.substring(0, file.length() - 1) : file;
        for (Map.Entry<String, String> type : types) {
            String pattern = type.getKey();
            int start = 0;
            while (start <= pattern.length()) {
                int bar = pattern.indexOf('|', start);
                int end = bar < 0 ? pattern.length() : bar;
                String suffix = "." + pattern.substring(start, end);
                if (end > start && name.length() >= suffix.length() && sameIgnoringAsciiCase(name, suffix)) {
                    return Optional.of(type.getValue());
                }
                start = end + 1;
            }
        }
        return Optional.empty();
    }

    /** Whether {@code name} ends with {@code suffix}, ASCII letters compared ignoring case and nothing else. */
    private static boolean sameIgnoringAsciiCase(String name, String suffix) {
        int offset = name.length() - suffix.length();
        for (int i = 0; i < suffix.length(); i++) {
            char a = name.charAt(offset + i);
            char b = suffix.charAt(i);
            if (a != b && lowerAscii(a) != lowerAscii(b)) {
                return false;
            }
        }
        return true;
    }

    private static char lowerAscii(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + 32) : c;
    }

    /** A theme.json-shaped object holding {@code styles}, as the theme file links read a document. */
    static ObjectNode withStyles(JsonNode styles) {
        ObjectNode document = RestJson.NODES.objectNode();
        document.set("styles", styles);
        return document;
    }

    /** The refusal of every write: global styles are served read-only. */
    static RestError readOnly() {
        return RestError.of("rest_not_implemented", "Global styles are read-only.", 501);
    }

    static RestError notFound() {
        return RestError.of("rest_global_styles_not_found", "No global styles config exists with that ID.", 404);
    }

    static RestError noRevisions() {
        return RestError.of("rest_global_styles_not_found", "Cannot find user global styles revisions.", 404);
    }
}
