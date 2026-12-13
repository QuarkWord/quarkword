package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.coreblocks.runtime.blocks.ArchiveLinks.Format;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostArchives;
import org.quarkword.posts.Posts;

/**
 * {@code core/archives}, as WordPress's render callback writes it from {@code wp_get_archives} (see
 * {@link ArchiveLinks} for the lines):
 *
 * <ul>
 *   <li>a list: {@code <ul wrapper>} (class {@code wp-block-archives-list}) holding the lines, or, without any, {@code
 *       <div wrapper>No archives to show.</div>};
 *   <li>with {@code displayAsDropdown}: {@code <div wrapper>} (class {@code wp-block-archives-dropdown}) holding the
 *       {@code Archives} label (screen-reader text without {@code showLabel}), a select whose first option names the
 *       type ({@code Select Month}, {@code Year}, {@code Day} or {@code Week}, else {@code Select Post}) and then the
 *       lines as options, and the script that follows the selected option; the select's id is the request's next
 *       {@code wp-block-archives-<n>}.
 * </ul>
 *
 * The flags are read as PHP reads them ({@code "false"} is true, {@code "0"} false), and {@code showPostCounts} adds the
 * counts to the date groups. Archives are not capped: every group and every post is listed.
 */
@ApplicationScoped
public class ArchivesRenderer implements BlockRenderer {

    static final String NAME = "core/archives";

    /** The script after the select, before and after its JSON arguments, as WordPress prints it. */
    static final String SCRIPT_HEAD = "<script>\n( ( [ dropdownId, homeUrl ] ) => {\n"
            + "\t\tconst dropdown = document.getElementById( dropdownId );\n"
            + "\t\tfunction onSelectChange() {\n"
            + "\t\t\tsetTimeout( () => {\n"
            + "\t\t\t\tif ( 'escape' === dropdown.dataset.lastkey ) {\n"
            + "\t\t\t\t\treturn;\n"
            + "\t\t\t\t}\n"
            + "\t\t\t\tif ( dropdown.value ) {\n"
            + "\t\t\t\t\tlocation.href = dropdown.value;\n"
            + "\t\t\t\t}\n"
            + "\t\t\t}, 250 );\n"
            + "\t\t}\n"
            + "\t\tfunction onKeyUp( event ) {\n"
            + "\t\t\tif ( 'Escape' === event.key ) {\n"
            + "\t\t\t\tdropdown.dataset.lastkey = 'escape';\n"
            + "\t\t\t} else {\n"
            + "\t\t\t\tdelete dropdown.dataset.lastkey;\n"
            + "\t\t\t}\n"
            + "\t\t}\n"
            + "\t\tfunction onClick() {\n"
            + "\t\t\tdelete dropdown.dataset.lastkey;\n"
            + "\t\t}\n"
            + "\t\tdropdown.addEventListener( 'keyup', onKeyUp );\n"
            + "\t\tdropdown.addEventListener( 'click', onClick );\n"
            + "\t\tdropdown.addEventListener( 'change', onSelectChange );\n"
            + "\t} )( ";

    static final String SCRIPT_TAIL = " );\n//# sourceURL=block_core_archives_build_dropdown_script\n</script>\n";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final PostArchives archives;
    private final Posts posts;
    private final LinkBuilder links;
    private final RenderChains chains;
    private final PostDataBinding dates;
    private final SiteContext site;

    @Inject
    public ArchivesRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            PostArchives archives,
            Posts posts,
            LinkBuilder links,
            RenderChains chains,
            PostDataBinding dates,
            SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.archives = Objects.requireNonNull(archives, "archives");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.links = Objects.requireNonNull(links, "links");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.dates = Objects.requireNonNull(dates, "dates");
        this.site = Objects.requireNonNull(site, "site");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        JsonNode typeValue = attributes.get("type");
        String type = typeValue != null && typeValue.isTextual() ? typeValue.textValue() : "monthly";
        boolean counts = PhpValues.truthy(attributes.get("showPostCounts"));
        ArchiveLinks.Reads reads = new ArchiveLinks.Reads(
                archives,
                posts,
                links,
                chains,
                dates.zone(),
                site.options().string("date_format", ""),
                site.options().get("start_of_week"));
        Optional<org.quarkword.core.PostId> current = scope.currentPost().map(RenderPost::id);

        if (PhpValues.truthy(attributes.get("displayAsDropdown"))) {
            String id = scope.uniqueId("wp-block-archives-");
            String labelClass = "wp-block-archives__label"
                    + (PhpValues.truthy(attributes.get("showLabel")) ? "" : " screen-reader-text");
            String options = ArchiveLinks.lines(type, counts, Format.OPTION, reads, scope.mainQuery(), current);
            return "<div " + wrapper.attributes(Map.of("class", "wp-block-archives-dropdown")) + "><label for=\"" + id
                    + "\" class=\"" + labelClass + "\">Archives</label>\n\t\t<select id=\"" + id
                    + "\" name=\"archive-dropdown\">\n\t\t<option value=\"\">" + placeholder(type) + "</option>"
                    + options + "</select>" + script(id) + "</div>";
        }
        String lines = ArchiveLinks.lines(type, counts, Format.HTML, reads, scope.mainQuery(), current);
        String attributesText = wrapper.attributes(Map.of("class", "wp-block-archives-list"));
        if (lines.isEmpty()) {
            return "<div " + attributesText + ">No archives to show.</div>";
        }
        return "<ul " + attributesText + ">" + lines + "</ul>";
    }

    /** The select's first option, by the saved type as it is. */
    static String placeholder(String type) {
        return switch (type) {
            case "monthly" -> "Select Month";
            case "yearly" -> "Select Year";
            case "daily" -> "Select Day";
            case "weekly" -> "Select Week";
            default -> "Select Post";
        };
    }

    /** The script that follows the select {@code id}, its arguments the id and the home URL. */
    private String script(String id) {
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        JsonNode arguments = nodes.arrayNode().add(id).add(links.home());
        // both are texts, which PHP always encodes
        String json = PhpJsonEncode.tryEncode(arguments, true, true).orElse("null");
        return SCRIPT_HEAD + json + SCRIPT_TAIL;
    }
}
