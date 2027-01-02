package org.quarkword.lib.wphtml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.quarkword.lib.wpkses.Kses;

/** QuarkWord's answer for a case, in the JSON shape the php driver returns for the same {@code fn}. */
final class Functions {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private Functions() {}

    static JsonNode ours(String fn, JsonNode in, JsonNode args) {
        return switch (fn) {
            // Task 1
            case "is_void" -> isVoid(in);
            case "script" -> script(in);
            // Task 2
            case "toks" -> NODES.textNode(toks(in.asText()));
            case "tags" -> NODES.textNode(tags(in.get("html").asText(), in.get("query")));
            default -> throw new IllegalArgumentException("unknown fn " + fn);
        };
    }

    /** Every {@code fn} that {@link #ours} dispatches; each task adds its own. */
    static final Set<String> FNS = Set.of(
            // Task 1
            "is_void",
            "script",
            // Task 2
            "toks",
            "tags");

    /** WP_HTML_Processor::is_void over a list of names. */
    private static JsonNode isVoid(JsonNode in) {
        ArrayNode out = NODES.arrayNode();
        in.forEach(name -> out.add(HtmlElements.isVoid(name.asText())));
        return out;
    }

    /**
     * WordPress's doing-it-wrong notice for each seek refused past the seek limit, as the driver reports it
     * ({@code function: message}); WordPress's text, taken from its output.
     */
    static final String SEEK_NOTICE =
            "WP_HTML_Tag_Processor::seek: Too many calls to seek() - this can lead to performance issues.";

    /**
     * WordPress's doing-it-wrong notice for directives met inside a skipped element named {@code tag}, as the driver
     * reports it; WordPress's text, taken from its output.
     */
    static String skipNotice(String tag) {
        return "WP_Interactivity_API_Directives_Processor::skip_to_tag_closer: Interactivity directives were detected"
                + " inside an incompatible " + tag + " tag."
                + " These directives will be ignored in the server side render.";
    }

    /** One op script's processor and the notices WordPress would have raised so far (the driver's notices op). */
    private static final class Run {
        final HtmlTagProcessor p;
        final List<String> notices = new ArrayList<>();
        private int refusedSeen;

        Run(HtmlTagProcessor p) {
            this.p = p;
        }

        /** Adds a seek notice for every seek refused since the last call. */
        void syncSeeks() {
            for (; refusedSeen < p.refusedSeeks(); refusedSeen++) {
                notices.add(SEEK_NOTICE);
            }
        }
    }

    /** {"html", "ops", "uri_attributes_add"?}: the results of the ops, in order, on one processor. */
    private static JsonNode script(JsonNode in) {
        Run run = new Run(new HtmlTagProcessor(in.get("html").asText(), kses(in.get("uri_attributes_add"))));
        ArrayNode out = NODES.arrayNode();
        for (JsonNode op : in.get("ops")) {
            out.add(op(run, op));
        }
        return out;
    }

    /** Kses.wordPress(), or a Kses whose URI attributes are WordPress's plus {@code additions}. */
    private static Kses kses(JsonNode additions) {
        if (additions == null || additions.isNull()) {
            return Kses.wordPress();
        }
        List<String> uri = new ArrayList<>(Kses.wordPress().uriAttributes());
        additions.forEach(name -> uri.add(name.asText()));
        return Kses.builder().uriAttributes(uri).build();
    }

    /** One op, [name, args...], on the script's processor; its result in WordPress's JSON shape. */
    private static JsonNode op(Run run, JsonNode op) {
        run.syncSeeks();
        JsonNode result = op(run, run.p, op);
        run.syncSeeks();
        return result;
    }

    private static JsonNode op(Run run, HtmlTagProcessor p, JsonNode op) {
        String name = op.get(0).asText();
        return switch (name) {
            // Task 1
            case "html" -> NODES.textNode(p.getUpdatedHtml());
            case "string" -> NODES.textNode(p.toString());
            // Task 2
            case "next_tag" -> NODES.booleanNode(p.nextTag(query(op.get(1))));
            case "next_token" -> NODES.booleanNode(p.nextToken());
            case "get_tag" -> text(p.getTag());
            case "is_tag_closer" -> NODES.booleanNode(p.isTagCloser());
            case "has_self_closing_flag" -> NODES.booleanNode(p.hasSelfClosingFlag());
            case "paused" -> NODES.booleanNode(p.pausedAtIncompleteToken());
            case "token_type" ->
                text(p.tokenType() == null ? null : p.tokenType().wordPressName());
            case "token_name" -> text(p.tokenName());
            case "text" -> text(p.modifiableText());
            case "comment_type" ->
                text(p.commentType() == null ? null : p.commentType().wordPressName());
            case "each_tag" -> {
                TagQuery q = op.size() < 3 ? TagQuery.any() : query(op.get(1));
                JsonNode ops = op.get(op.size() - 1);
                int count = 0;
                while (p.nextTag(q)) {
                    count++;
                    ops.forEach(inner -> op(run, inner));
                }
                yield NODES.numberNode(count);
            }
            case "each_token" -> {
                int count = 0;
                while (p.nextToken()) {
                    count++;
                    op.get(1).forEach(inner -> op(run, inner));
                }
                yield NODES.numberNode(count);
            }
            // Task 3
            case "get" -> {
                String attribute = op.get(1).asText();
                String value = p.getAttribute(attribute);
                yield value == null && p.hasAttribute(attribute) ? NODES.booleanNode(true) : text(value);
            }
            case "has_class" ->
                p.tokenType() == TokenType.TAG
                        ? NODES.booleanNode(p.hasClass(op.get(1).asText()))
                        : NODES.nullNode();
            case "class_list" -> list(p.classList());
            // null on every closer, </br> included
            case "names" ->
                p.onOpener() ? list(p.getAttributeNamesWithPrefix(op.get(1).asText())) : NODES.nullNode();
            // Task 4
            case "set" -> NODES.booleanNode(set(p, op.get(1).asText(), op.get(2)));
            case "remove" -> NODES.booleanNode(p.removeAttribute(op.get(1).asText()));
            case "add_class" -> NODES.booleanNode(p.addClass(op.get(1).asText()));
            case "remove_class" -> NODES.booleanNode(p.removeClass(op.get(1).asText()));
            case "copy" -> copy(p, op.get(1).asText());
            // Task 5
            case "bookmark" -> NODES.booleanNode(p.setBookmark(op.get(1).asText()));
            case "has_bookmark" -> NODES.booleanNode(p.hasBookmark(op.get(1).asText()));
            case "release" -> NODES.booleanNode(p.releaseBookmark(op.get(1).asText()));
            case "seek" -> NODES.booleanNode(p.seek(op.get(1).asText()));
            case "span" -> span(p, op.get(1).asText());
            // the balanced-tag methods of WordPress's interactivity directives processor
            case "names_or_null" ->
                p.attributeNamesIfOpener(op.get(1).asText())
                        .map(Functions::list)
                        .orElse(NODES.nullNode());
            case "visits_closer" -> NODES.booleanNode(p.hasAndVisitsItsCloserTag());
            case "next_balanced_closer" -> NODES.booleanNode(p.nextBalancedTagCloserTag());
            case "skip_to_closer" -> {
                String tag = p.getTag();
                yield NODES.booleanNode(p.skipToTagCloser(() -> run.notices.add(skipNotice(tag == null ? "" : tag))));
            }
            case "template_content" ->
                p.contentBetweenBalancedTemplateTags()
                        .<JsonNode>map(NODES::textNode)
                        .orElse(NODES.nullNode());
            case "set_balanced_content" ->
                NODES.booleanNode(p.setContentBetweenBalancedTags(op.get(1).asText()));
            case "append_after_template" ->
                NODES.booleanNode(
                        p.appendContentAfterTemplateTagCloser(op.get(1).asText()));
            case "notices" -> list(run.notices);
            default -> throw new IllegalArgumentException("unknown op " + name);
        };
    }

    /**
     * set_attribute with WordPress's JSON value: text, true/false, an integer (beyond PHP's integer range a float, as
     * json_decode gives it), a float, or null.
     */
    private static boolean set(HtmlTagProcessor p, String name, JsonNode value) {
        if (value == null || value.isNull()) {
            return p.setAttribute(name, (String) null);
        }
        if (value.isBoolean()) {
            return p.setAttribute(name, value.booleanValue());
        }
        if (value.isIntegralNumber()) {
            return value.canConvertToLong()
                    ? p.setAttribute(name, value.longValue())
                    : p.setAttribute(name, value.doubleValue());
        }
        if (value.isNumber()) {
            return p.setAttribute(name, value.doubleValue());
        }
        return p.setAttribute(name, value.asText());
    }

    /**
     * post-featured-image's copy: every attribute of the first tag of {@code source}, in source order, set on the
     * current tag with the value get_attribute gives; the set results.
     */
    private static JsonNode copy(HtmlTagProcessor p, String source) {
        HtmlTagProcessor from = new HtmlTagProcessor(source);
        from.nextTag();
        ArrayNode out = NODES.arrayNode();
        for (String name : from.getAttributeNamesWithPrefix("")) {
            String value = from.getAttribute(name);
            out.add(value == null ? p.setAttribute(name, true) : p.setAttribute(name, value));
        }
        return out;
    }

    /**
     * The driver's qw_span: a bookmark's [start, length] in UTF-8 bytes of the processor's current document, as
     * WordPress counts them; null for an unknown name.
     */
    private static JsonNode span(HtmlTagProcessor p, String name) {
        return p.bookmarkSpan(name)
                .<JsonNode>map(span -> {
                    String document = p.document();
                    int start = utf8Length(document, 0, span.start());
                    return NODES.arrayNode().add(start).add(utf8Length(document, span.start(), span.end()));
                })
                .orElse(NODES.nullNode());
    }

    /** The number of UTF-8 bytes of {@code s[from, to)}; a surrogate pair is one 4-byte character. */
    static int utf8Length(String s, int from, int to) {
        int bytes = 0;
        for (int i = from; i < to; i++) {
            char c = s.charAt(i);
            if (c < 0x80) {
                bytes++;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < to && Character.isLowSurrogate(s.charAt(i + 1))) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    /** lib.php's toks(): every token's name ("/" before a closer), {text} for a non-tag, [type] for a comment. */
    static String toks(String html) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        StringBuilder out = new StringBuilder();
        while (p.nextToken()) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            TokenType type = p.tokenType();
            if (type == TokenType.TAG && p.isTagCloser()) {
                out.append('/');
            }
            out.append(p.tokenName());
            if (type != TokenType.TAG) {
                out.append('{').append(p.modifiableText()).append('}');
            }
            if (type == TokenType.COMMENT) {
                out.append('[').append(p.commentType().wordPressName()).append(']');
            }
        }
        if (p.pausedAtIncompleteToken()) {
            out.append(out.isEmpty() ? "" : " ").append("INCOMPLETE");
        }
        return out.toString();
    }

    /** lib.php's tags(): every tag next_tag(query) finds, "/" before a closer. */
    static String tags(String html, JsonNode query) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        TagQuery q = query(query);
        StringBuilder out = new StringBuilder();
        while (p.nextTag(q)) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(p.isTagCloser() ? "/" : "").append(p.getTag());
        }
        return out.toString();
    }

    /**
     * WordPress's next_tag argument as a query: absent or null is any opener, text is a tag name, an object takes
     * tag_name and class_name when they are text, match_offset when it is integral and tag_closers when it is
     * exactly "visit"; any other value is no restriction.
     */
    static TagQuery query(JsonNode q) {
        if (q == null || q.isNull()) {
            return TagQuery.any();
        }
        if (q.isTextual()) {
            return TagQuery.tag(q.asText());
        }
        if (!q.isObject()) {
            return TagQuery.any();
        }
        TagQuery query = TagQuery.any();
        JsonNode tagName = q.get("tag_name");
        if (tagName != null && tagName.isTextual()) {
            query = query.withTagName(tagName.asText());
        }
        JsonNode className = q.get("class_name");
        if (className != null && className.isTextual()) {
            query = query.withClassName(className.asText());
        }
        // an integer beyond PHP's range is a float to json_decode, so WordPress's is_int check ignores it (Task 6)
        JsonNode offset = q.get("match_offset");
        if (offset != null && offset.isIntegralNumber() && offset.canConvertToLong()) {
            query = query.withMatchOffset(
                    offset.canConvertToInt() ? offset.asInt() : offset.longValue() < 0 ? 1 : Integer.MAX_VALUE);
        }
        JsonNode closers = q.get("tag_closers");
        if (closers != null && closers.isTextual() && closers.asText().equals("visit")) {
            query = query.visitingClosers();
        }
        return query;
    }

    static JsonNode list(List<String> items) {
        ArrayNode out = NODES.arrayNode();
        items.forEach(out::add);
        return out;
    }

    private static JsonNode text(String s) {
        return s == null ? NODES.nullNode() : NODES.textNode(s);
    }
}
