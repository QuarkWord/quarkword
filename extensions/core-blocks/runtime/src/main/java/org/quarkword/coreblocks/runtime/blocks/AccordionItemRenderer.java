package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * {@code core/accordion-item}, as WordPress's render callback writes it. Empty content comes back as it is and draws
 * no id; {@code "0"} is content like any other here. Otherwise, after its inner blocks rendered:
 *
 * <ol>
 *   <li>The id {@code accordion-item-<n>} is drawn from the request's shared counter, whatever the content holds.
 *   <li>The {@code core/accordion} state gets {@code isOpen}. WordPress stores a function there, which its JSON shows
 *       as {@code {}}; that is what is recorded. Working the open state out on the server ({@code aria-expanded}) is
 *       the directive processing's, which QuarkWord does not run yet.
 *   <li>The first tag with the class {@code wp-block-accordion-item} (the item), the first after it with the class
 *       {@code wp-block-accordion-heading__toggle} (the toggle) and the first after that with the class
 *       {@code wp-block-accordion-panel} (the panel), tags of any name, are found in one pass. Only when all three are
 *       found do they get their directives: the item {@code data-wp-class--is-open}, {@code data-wp-context}
 *       ({@code { "id": "<id>", "openByDefault": <true|false> }}, WordPress's spacing), {@code data-wp-init} and
 *       {@code data-wp-on-window--hashchange}; the toggle {@code aria-controls="<id>-panel"},
 *       {@code data-wp-bind--aria-expanded}, {@code data-wp-on--click} and {@code id="<id>"}; the panel
 *       {@code aria-labelledby="<id>"}, {@code data-wp-bind--hidden}, {@code data-wp-on--beforematch} and
 *       {@code id="<id>-panel"}. A value the tag has is replaced where it stands.
 *   <li>When the prepared {@code openByDefault} is false as PHP reads it, every {@code img} of the result gets
 *       {@code fetchpriority="low"}, replacing a value it has, whether or not the directives were written.
 * </ol>
 *
 * The panel's {@code hidden} is bound to a state only the browser computes, so without JavaScript every panel shows.
 */
@ApplicationScoped
public class AccordionItemRenderer implements BlockRenderer {

    static final String NAME = "core/accordion-item";

    static final String ID_PREFIX = "accordion-item-";

    private static final TagQuery ITEM = TagQuery.ofClass("wp-block-accordion-item");

    private static final TagQuery TOGGLE = TagQuery.ofClass("wp-block-accordion-heading__toggle");

    private static final TagQuery PANEL = TagQuery.ofClass("wp-block-accordion-panel");

    private final BlockRenders renders;

    @Inject
    public AccordionItemRenderer(BlockRenders renders) {
        this.renders = Objects.requireNonNull(renders, "renders");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        if (content.isEmpty()) {
            return content;
        }
        RenderScope scope = renders.scope();
        String id = scope.uniqueId(ID_PREFIX);
        writeIsOpen(scope);
        boolean open = PhpValues.truthy(context.attributes().get("openByDefault"));
        String html = withDirectives(content, id, open);
        return open ? html : withLowPriorityImages(html);
    }

    /**
     * Puts {@code isOpen} in the {@code core/accordion} state as WordPress's JSON shows its function, {@code {}}, once
     * per request: WordPress replaces the function with an equal one for each item, but the state merges objects as
     * PHP merges arrays, and two empty ones merged would read as an empty list ({@code []}).
     */
    private static void writeIsOpen(RenderScope scope) {
        ObjectNode current =
                scope.interactivity().state(AccordionRenderer.NAMESPACE, JsonNodeFactory.instance.objectNode());
        JsonNode isOpen = current.get("isOpen");
        if (isOpen != null && isOpen.isObject() && isOpen.isEmpty()) {
            return;
        }
        ObjectNode state = JsonNodeFactory.instance.objectNode();
        state.putObject("isOpen");
        scope.interactivity().state(AccordionRenderer.NAMESPACE, state);
    }

    /** The item, toggle and panel with their directives, or {@code content} itself when one of them is missing. */
    static String withDirectives(String content, String id, boolean open) {
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(ITEM)) {
            return content;
        }
        processor.setBookmark("item");
        if (!processor.nextTag(TOGGLE)) {
            return content;
        }
        processor.setBookmark("toggle");
        if (!processor.nextTag(PANEL)) {
            return content;
        }
        processor.setAttribute("aria-labelledby", id);
        processor.setAttribute("data-wp-bind--hidden", "state.isHidden");
        processor.setAttribute("data-wp-on--beforematch", "actions.handleBeforeMatch");
        processor.setAttribute("id", id + "-panel");
        processor.seek("item");
        processor.setAttribute("data-wp-class--is-open", "state.isOpen");
        processor.setAttribute("data-wp-context", "{ \"id\": \"" + id + "\", \"openByDefault\": " + open + " }");
        processor.setAttribute("data-wp-init", "callbacks.initAccordionItems");
        processor.setAttribute("data-wp-on-window--hashchange", "callbacks.hashChange");
        processor.seek("toggle");
        processor.setAttribute("aria-controls", id + "-panel");
        processor.setAttribute("data-wp-bind--aria-expanded", "state.isOpen");
        processor.setAttribute("data-wp-on--click", "actions.toggle");
        processor.setAttribute("id", id);
        return processor.getUpdatedHtml();
    }

    /** Every {@code img} of {@code html} with {@code fetchpriority="low"}. */
    static String withLowPriorityImages(String html) {
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        boolean changed = false;
        while (processor.nextTag("img")) {
            processor.setAttribute("fetchpriority", "low");
            changed = true;
        }
        return changed ? processor.getUpdatedHtml() : html;
    }
}
