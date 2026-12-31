package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Paging;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestException;
import org.quarkword.restwp.runtime.RestJson;
import org.quarkword.restwp.runtime.SchemaValidator;

/**
 * WordPress's item schemas of the template and template part routes, and the routes' arguments: those of the
 * collection, the lookup and the item, and the write arguments WordPress derives from the item schema.
 */
final class TemplateSchema {

    private TemplateSchema() {}

    /** The item schema of {@code /wp/v2/templates}. */
    static final ObjectNode TEMPLATE = TypesController.parse("""
            {
              "$schema": "http://json-schema.org/draft-04/schema#",
              "title": "wp_template",
              "type": "object",
              "properties": {
                "id": {"description": "ID of template.", "type": "string", "context": ["embed", "view", "edit"], "readonly": true},
                "slug": {"description": "Unique slug identifying the template.", "type": "string", "context": ["embed", "view", "edit"], "required": true, "minLength": 1, "pattern": "[a-zA-Z0-9_\\\\%-]+"},
                "theme": {"description": "Theme identifier for the template.", "type": "string", "context": ["embed", "view", "edit"]},
                "type": {"description": "Type of template.", "type": "string", "context": ["embed", "view", "edit"]},
                "source": {"description": "Source of template", "type": "string", "context": ["embed", "view", "edit"], "readonly": true},
                "origin": {"description": "Source of a customized template", "type": "string", "context": ["embed", "view", "edit"], "readonly": true},
                "content": {"description": "Content of template.", "type": ["object", "string"], "default": "", "context": ["embed", "view", "edit"], "properties": {"raw": {"description": "Content for the template, as it exists in the database.", "type": "string", "context": ["view", "edit"]}, "block_version": {"description": "Version of the content block format used by the template.", "type": "integer", "context": ["edit"], "readonly": true}}},
                "title": {"description": "Title of template.", "type": ["object", "string"], "default": "", "context": ["embed", "view", "edit"], "properties": {"raw": {"description": "Title for the template, as it exists in the database.", "type": "string", "context": ["view", "edit", "embed"]}, "rendered": {"description": "HTML title for the template, transformed for display.", "type": "string", "context": ["view", "edit", "embed"], "readonly": true}}},
                "description": {"description": "Description of template.", "type": "string", "default": "", "context": ["embed", "view", "edit"]},
                "status": {"description": "Status of template.", "type": "string", "enum": ["publish", "future", "draft", "pending", "private"], "default": "publish", "context": ["embed", "view", "edit"]},
                "wp_id": {"description": "Post ID.", "type": "integer", "context": ["embed", "view", "edit"], "readonly": true},
                "has_theme_file": {"description": "Theme file exists.", "type": "bool", "context": ["embed", "view", "edit"], "readonly": true},
                "author": {"description": "The ID for the author of the template.", "type": "integer", "context": ["view", "edit", "embed"]},
                "modified": {"description": "The date the template was last modified, in the site's timezone.", "type": ["string", "null"], "format": "date-time", "context": ["view", "edit"], "readonly": true},
                "author_text": {"type": "string", "description": "Human readable text for the author.", "readonly": true, "context": ["view", "edit", "embed"]},
                "original_source": {"description": "Where the template originally comes from e.g. 'theme'", "type": "string", "readonly": true, "context": ["view", "edit", "embed"], "enum": ["theme", "plugin", "site", "user"]},
                "date": {"description": "The date the template was published, in the site's timezone.", "type": ["string", "null"], "format": "date-time", "context": ["view", "edit"], "readonly": true},
                "is_custom": {"description": "Whether a template is a custom template.", "type": "bool", "context": ["embed", "view", "edit"], "readonly": true},
                "plugin": {"type": "string", "description": "Plugin that registered the template.", "readonly": true, "context": ["view", "edit", "embed"]}
              }
            }
            """);

    /** The item schema of {@code /wp/v2/template-parts}. */
    static final ObjectNode PART = TypesController.parse("""
            {
              "$schema": "http://json-schema.org/draft-04/schema#",
              "title": "wp_template_part",
              "type": "object",
              "properties": {
                "id": {"description": "ID of template.", "type": "string", "context": ["embed", "view", "edit"], "readonly": true},
                "slug": {"description": "Unique slug identifying the template.", "type": "string", "context": ["embed", "view", "edit"], "required": true, "minLength": 1, "pattern": "[a-zA-Z0-9_\\\\%-]+"},
                "theme": {"description": "Theme identifier for the template.", "type": "string", "context": ["embed", "view", "edit"]},
                "type": {"description": "Type of template.", "type": "string", "context": ["embed", "view", "edit"]},
                "source": {"description": "Source of template", "type": "string", "context": ["embed", "view", "edit"], "readonly": true},
                "origin": {"description": "Source of a customized template", "type": "string", "context": ["embed", "view", "edit"], "readonly": true},
                "content": {"description": "Content of template.", "type": ["object", "string"], "default": "", "context": ["embed", "view", "edit"], "properties": {"raw": {"description": "Content for the template, as it exists in the database.", "type": "string", "context": ["view", "edit"]}, "block_version": {"description": "Version of the content block format used by the template.", "type": "integer", "context": ["edit"], "readonly": true}}},
                "title": {"description": "Title of template.", "type": ["object", "string"], "default": "", "context": ["embed", "view", "edit"], "properties": {"raw": {"description": "Title for the template, as it exists in the database.", "type": "string", "context": ["view", "edit", "embed"]}, "rendered": {"description": "HTML title for the template, transformed for display.", "type": "string", "context": ["view", "edit", "embed"], "readonly": true}}},
                "description": {"description": "Description of template.", "type": "string", "default": "", "context": ["embed", "view", "edit"]},
                "status": {"description": "Status of template.", "type": "string", "enum": ["publish", "future", "draft", "pending", "private"], "default": "publish", "context": ["embed", "view", "edit"]},
                "wp_id": {"description": "Post ID.", "type": "integer", "context": ["embed", "view", "edit"], "readonly": true},
                "has_theme_file": {"description": "Theme file exists.", "type": "bool", "context": ["embed", "view", "edit"], "readonly": true},
                "author": {"description": "The ID for the author of the template.", "type": "integer", "context": ["view", "edit", "embed"]},
                "modified": {"description": "The date the template was last modified, in the site's timezone.", "type": ["string", "null"], "format": "date-time", "context": ["view", "edit"], "readonly": true},
                "author_text": {"type": "string", "description": "Human readable text for the author.", "readonly": true, "context": ["view", "edit", "embed"]},
                "original_source": {"description": "Where the template originally comes from e.g. 'theme'", "type": "string", "readonly": true, "context": ["view", "edit", "embed"], "enum": ["theme", "plugin", "site", "user"]},
                "date": {"description": "The date the template was published, in the site's timezone.", "type": ["string", "null"], "format": "date-time", "context": ["view", "edit"], "readonly": true},
                "area": {"description": "Where the template part is intended for use (header, footer, etc.)", "type": "string", "context": ["embed", "view", "edit"]}
              }
            }
            """);

    private static final ObjectNode TEMPLATE_REVISION = revision(TEMPLATE);

    private static final ObjectNode PART_REVISION = revision(PART);

    /** The slug's expression in the schema: a slug holds at least one of these characters. */
    private static final String SLUG_PATTERN = "[a-zA-Z0-9_\\%-]+";

    /**
     * The keywords WordPress copies from a schema property into the argument it derives from it, in its order (the
     * default comes first, and for a create only).
     */
    private static final List<String> COPIED = List.of(
            "title",
            "description",
            "type",
            "format",
            "enum",
            "items",
            "properties",
            "additionalProperties",
            "patternProperties",
            "minProperties",
            "maxProperties",
            "minimum",
            "maximum",
            "exclusiveMinimum",
            "exclusiveMaximum",
            "multipleOf",
            "minLength",
            "maxLength",
            "pattern",
            "minItems",
            "maxItems",
            "uniqueItems",
            "anyOf",
            "oneOf");

    /** The item schema of the routes of {@code postType}. */
    static ObjectNode of(String postType) {
        return TemplatesController.PART.equals(postType) ? PART : TEMPLATE;
    }

    /** The collection's GET arguments in WordPress's order: context, wp_id, area, post_type. */
    static List<Arg> listArgs(ObjectNode schema) {
        return List.of(
                Paging.contextArg(schema),
                GlobalStylesRecords.routeArg("wp_id", "Limit to the specified post id.", "integer"),
                GlobalStylesRecords.routeArg("area", "Limit to the specified template part area.", "string"),
                GlobalStylesRecords.routeArg("post_type", "Post type to get the templates for.", "string"));
    }

    /** The lookup's arguments: the slug (required), is_custom and template_prefix. */
    static List<Arg> lookupArgs() {
        Arg slug = GlobalStylesRecords.routeArg("slug", "The slug of the template to get the fallback for", "string");
        return List.of(
                new Arg(slug.name(), slug.schema(), true, Optional.empty(), slug.phase(), Optional.empty()),
                GlobalStylesRecords.routeArg(
                        "is_custom", "Indicates if a template is custom or part of the template hierarchy", "boolean"),
                GlobalStylesRecords.routeArg(
                        "template_prefix",
                        "The template prefix for the created template. This is used to extract the main template type,"
                                + " e.g. in `taxonomy-books` extracts the `taxonomy`",
                        "string"));
    }

    /** The item route's {@code id}: a text, read through {@code sanitize} (WordPress's id sanitizer) alone. */
    static Arg idArg(UnaryOperator<JsonNode> sanitize) {
        return idArg("id", sanitize);
    }

    /** A route's template id named {@code name}: a text, read through {@code sanitize} alone. */
    static Arg idArg(String name, UnaryOperator<JsonNode> sanitize) {
        Arg id = GlobalStylesRecords.routeArg(name, "The id of a template", "string");
        return new Arg(id.name(), id.schema(), false, Optional.empty(), Arg.Phase.SANITIZE, Optional.of(sanitize));
    }

    /**
     * The item schema of the revisions and autosaves routes of {@code postType}: the template's, then {@code parent},
     * the id of the stored template the revision belongs to.
     */
    static ObjectNode revisionOf(String postType) {
        return TemplatesController.PART.equals(postType) ? PART_REVISION : TEMPLATE_REVISION;
    }

    private static ObjectNode revision(ObjectNode schema) {
        ObjectNode copy = schema.deepCopy();
        ObjectNode parent = ((ObjectNode) copy.get("properties")).putObject("parent");
        parent.put("description", "The ID for the parent of the revision.");
        parent.put("type", "integer");
        parent.putArray("context").add("view").add("edit").add("embed");
        return copy;
    }

    /**
     * The write arguments WordPress derives from {@code schema}: one per property that is not read-only, in the
     * schema's order, each checked by its schema with the other arguments before any is sanitized, with the keywords
     * WordPress copies; a create's also take the property's {@code default} (first) and {@code required}. The slug's
     * expression is applied by its own check, after its schema's other keywords.
     */
    static List<Arg> writeArgs(ObjectNode schema, boolean create) {
        List<Arg> args = new ArrayList<>();
        for (Map.Entry<String, JsonNode> property : schema.get("properties").properties()) {
            JsonNode described = property.getValue();
            if (described.path("readonly").asBoolean(false)) {
                continue;
            }
            ObjectNode arg = RestJson.NODES.objectNode();
            Optional<JsonNode> defaultValue = Optional.empty();
            if (create && described.has("default")) {
                arg.set("default", described.get("default").deepCopy());
                defaultValue = Optional.of(described.get("default").deepCopy());
            }
            for (String keyword : COPIED) {
                if (described.has(keyword)) {
                    arg.set(keyword, described.get(keyword).deepCopy());
                }
            }
            boolean required = create && described.path("required").asBoolean(false);
            String name = property.getKey();
            args.add(
                    name.equals("slug")
                            ? new Arg(
                                    name,
                                    arg,
                                    required,
                                    defaultValue,
                                    Arg.Phase.VALIDATE,
                                    Optional.empty(),
                                    Optional.of(value -> validSlug(value, arg)))
                            : new Arg(name, arg, required, defaultValue, Arg.Phase.VALIDATE, Optional.empty()));
        }
        return List.copyOf(args);
    }

    /**
     * WordPress's check of a slug: its schema, then its expression, which a text matches when it holds one of its
     * characters ({@code rest_invalid_pattern} otherwise).
     */
    private static boolean validSlug(JsonNode value, ObjectNode schema) {
        ObjectNode withoutPattern = schema.deepCopy();
        withoutPattern.remove("pattern");
        Optional<RestError> invalid = SchemaValidator.validate(value, withoutPattern, "slug");
        if (invalid.isPresent()) {
            throw new RestException(invalid.get());
        }
        if (value.isTextual() && !holdsSlugCharacter(value.textValue())) {
            throw new RestException(
                    RestError.noStatus("rest_invalid_pattern", "slug does not match pattern " + SLUG_PATTERN + "."));
        }
        return true;
    }

    /** Whether {@code text} holds one of {@code a-z A-Z 0-9 _ % -}. */
    private static boolean holdsSlugCharacter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '_'
                    || c == '%'
                    || c == '-') {
                return true;
            }
        }
        return false;
    }

    /** The delete endpoint's arguments: the id, then {@code force}. */
    static List<Arg> deleteArgs(Arg id) {
        return List.of(id, PostSchema.forceArg());
    }
}
