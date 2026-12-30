package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.blocks.BlockPatternCategoryRegistry;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocks.HeaderList;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.HumanTimeDiff;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.phpurl.PaginateArgs;
import org.quarkword.lib.phpurl.PaginateLinks;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostSnapshot;

/**
 * The render parity harness's probe blocks, written for this harness on QuarkWord's side, the twins of the WordPress
 * side's (see the harness's README): {@code qw-test/probe} prints what a renderer reads of the request (the global
 * post, the block context, the main query, its conditional tags, {@code $_GET}, the date functions, {@code uniqid} and
 * the password verdict); {@code qw-test/loop} renders its inner blocks once per post of the main query, as a loop item;
 * {@code qw-test/chains} prints the shared post chains (title, password check and form, excerpt) for its context's
 * post and the main query's page links; {@code qw-test/patterns} prints the block pattern registry and the pattern
 * category registry of the site. As on WordPress's side they are on only when the case's option
 * {@code qw_render_probes} is {@code "1"}; otherwise they render their saved markup, as a block of an unregistered type
 * does.
 */
public final class ProbeBlocks {

    static final String PROBE = "qw-test/probe";
    static final String LOOP = "qw-test/loop";
    static final String CHAINS = "qw-test/chains";
    static final String PATTERNS = "qw-test/patterns";

    private ProbeBlocks() {}

    /** The four probe types; the probe and the chains use the context's {@code postId} and {@code postType}. */
    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(
                    BlockType.builder(PROBE)
                            .usesContext(List.of("postId", "postType"))
                            .build(),
                    BlockType.builder(LOOP).build(),
                    BlockType.builder(CHAINS)
                            .usesContext(List.of("postId", "postType"))
                            .build(),
                    BlockType.builder(PATTERNS).build());
        }
    }

    /** What the probes share: whether they are on, and the posts the request knows. */
    abstract static class Probe implements BlockRenderer {

        @Inject
        SiteContext site;

        @Inject
        RenderScope scope;

        /** Whether the case's options turn the probes on. */
        boolean on() {
            return site.options().string("qw_render_probes", "").equals("1");
        }

        /** The global post, WordPress's {@code get_post()}. */
        Optional<PostSnapshot> globalPost() {
            return scope.currentPost().flatMap(post -> scope.post(post.id()));
        }

        /**
         * WordPress's {@code get_post(postId)} of the context's {@code postId}: the global post when it is absent or
         * PHP-empty ({@code 0}, {@code "0"}, {@code ""}, {@code false}); otherwise the post of its integer value
         * ({@code (int)} as PHP converts it), none when that is not positive ({@code "abc"}) or no post has it.
         */
        Optional<PostSnapshot> contextPost(BlockRenderContext context) {
            JsonNode id = context.blockContext().get("postId");
            if (id == null || id.isNull() || PhpValues.isEmpty(id)) {
                return globalPost();
            }
            long value = PhpValues.toLong(id);
            return value <= 0 ? Optional.empty() : scope.post(PostId.of(value));
        }

        @Override
        public final String render(BlockRenderContext context) {
            return on() ? renderOn(context) : context.content();
        }

        abstract String renderOn(BlockRenderContext context);
    }

    /** {@code qw-test/probe}. */
    @ApplicationScoped
    public static class ProbeRenderer extends Probe {

        static final List<String> CONDITIONALS =
                List.of("is_home", "is_singular", "is_archive", "is_category", "is_search", "is_paged");

        @Inject
        RenderChains chains;

        @Inject
        QuarkWordClock clock;

        @Override
        public String blockName() {
            return PROBE;
        }

        @Override
        String renderOn(BlockRenderContext context) {
            Optional<PostSnapshot> post = globalPost();
            Optional<MainQuery> main = scope.mainQuery();
            List<String> fields = new ArrayList<>();
            fields.add(post.map(p -> Long.toString(p.id().value())).orElse("0"));
            fields.add(post.map(chains::title).orElse(""));
            JsonNode postId = context.blockContext().get("postId");
            fields.add(postId == null || postId.isNull() ? "" : postId.asText());
            fields.add(main.map(q -> Long.toString(q.found())).orElse("0"));
            fields.add(main.map(q -> Integer.toString(q.maxPages())).orElse("0"));
            fields.add(main.map(q -> Long.toString(q.paged())).orElse(""));
            List<String> conditionals = new ArrayList<>();
            for (String conditional : CONDITIONALS) {
                if (main.map(q -> q.is(conditional)).orElse(false)) {
                    conditionals.add(conditional);
                }
            }
            fields.add(String.join(" ", conditionals));
            Object page = main.map(MainQuery::get).orElse(Map.of()).get("query-1-page");
            fields.add(page == null ? "(unset)" : page instanceof Map<?, ?> ? "(array)" : page.toString());
            Optional<Instant> timestamp = post.map(this::timestamp);
            fields.add(timestamp
                    .map(at -> WpDates.wpDate("F j, Y g:i a", at, site.zone(), DateLocale.enUs()))
                    .orElse(""));
            fields.add(timestamp
                    .map(at -> HumanTimeDiff.between(
                            at.getEpochSecond(), clock.now().getEpochSecond()))
                    .orElse(""));
            fields.add(scope.uniqid(""));
            fields.add(post.map(chains::passwordRequired).orElse(false) ? "1" : "0");
            return "<p class=\"qw-probe\">" + Kses.escAttr(String.join("|", fields)) + "</p>";
        }

        /** WordPress's {@code get_post_timestamp}: the GMT date, else the local date in the site's zone. */
        private Instant timestamp(PostSnapshot post) {
            ZoneId zone = site.zone();
            return post.publishedAt()
                    .orElseGet(() -> post.localDate(zone).atZone(zone).toInstant());
        }
    }

    /** {@code qw-test/loop}. */
    @ApplicationScoped
    public static class LoopRenderer extends Probe {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return LOOP;
        }

        @Override
        String renderOn(BlockRenderContext context) {
            BlockInstance block = context.block().orElseThrow();
            StringBuilder items = new StringBuilder();
            for (PostSnapshot post : scope.mainQuery().map(MainQuery::posts).orElse(List.of())) {
                ObjectNode overrides = JsonNodeFactory.instance.objectNode();
                overrides.put("postId", post.id().value());
                overrides.put("postType", post.type());
                items.append("<li>")
                        .append(renders.withLoopPost(post.renderPost(), () -> renders.renderInner(block, overrides)))
                        .append("</li>");
            }
            return "<ul class=\"qw-loop\">" + items + "</ul>";
        }
    }

    /** {@code qw-test/chains}. */
    @ApplicationScoped
    public static class ChainsRenderer extends Probe {

        @Inject
        RenderChains chains;

        @Inject
        MainQueryView view;

        @Override
        public String blockName() {
            return CHAINS;
        }

        @Override
        String renderOn(BlockRenderContext context) {
            Optional<PostSnapshot> found = contextPost(context);
            if (found.isEmpty()) {
                return "<div class=\"qw-chains\"></div>";
            }
            PostSnapshot post = found.get();
            List<String> lines = new ArrayList<>();
            lines.add("title: " + chains.title(post));
            lines.add("required: " + (chains.passwordRequired(post) ? "1" : "0"));
            lines.add("form: " + chains.passwordForm(post));
            lines.add("excerpt: " + chains.getExcerpt(post, RenderChains.ExcerptOverrides.NONE));
            lines.add("pagenum: " + view.pagenumLink(2));
            lines.add("paginate: " + paginate());
            return "<div class=\"qw-chains\">" + String.join("\n", lines) + "</div>";
        }

        /** {@code paginate_links()} with its defaults for the main query. */
        private String paginate() {
            Optional<MainQuery> main = scope.mainQuery();
            int total = main.map(MainQuery::maxPages).orElse(0);
            int current = (int) Math.min(
                    Integer.MAX_VALUE, Math.max(1, main.map(MainQuery::paged).orElse(0L)));
            return PaginateLinks.render(PaginateArgs.forRequest(
                    view.pagenumLink(1), site.options().string("permalink_structure", ""), total, current));
        }
    }

    /**
     * {@code qw-test/patterns}: inside {@code <pre class="qw-probe-patterns">}, one line per registered pattern in
     * registry order, its name, title, description, categories, keywords, block types, post types, template types,
     * inserter, viewport width and source joined by {@code |}; then inside {@code <pre class="qw-probe-categories">},
     * one line per registered category, its name, label and description joined by {@code |}. A list is joined by
     * {@code ,}, a flag is {@code 1} or {@code 0}, an absent value is {@code -}, and each field is escaped as
     * {@code esc_html} escapes it.
     */
    @ApplicationScoped
    public static class PatternsRenderer extends Probe {

        @Inject
        BlockPatternRegistry patterns;

        @Inject
        BlockPatternCategoryRegistry categories;

        @Override
        public String blockName() {
            return PATTERNS;
        }

        @Override
        String renderOn(BlockRenderContext context) {
            List<String> patternLines = new ArrayList<>();
            for (BlockPattern pattern : patterns.all()) {
                patternLines.add(String.join(
                        "|",
                        field(Optional.of(pattern.name())),
                        field(Optional.of(pattern.title())),
                        field(pattern.description()),
                        list(pattern.categories().map(HeaderList::values)),
                        list(pattern.keywords().map(HeaderList::values)),
                        list(pattern.blockTypes().map(HeaderList::values)),
                        list(pattern.postTypes().map(HeaderList::values)),
                        list(pattern.templateTypes().map(HeaderList::values)),
                        field(pattern.inserter().map(on -> on ? "1" : "0")),
                        field(pattern.viewportWidth().map(String::valueOf)),
                        field(pattern.source())));
            }
            List<String> categoryLines = new ArrayList<>();
            for (BlockPatternCategory category : categories.all()) {
                categoryLines.add(String.join(
                        "|",
                        field(Optional.of(category.name())),
                        field(category.label()),
                        field(category.description())));
            }
            return "<pre class=\"qw-probe-patterns\">" + String.join("\n", patternLines)
                    + "</pre><pre class=\"qw-probe-categories\">" + String.join("\n", categoryLines) + "</pre>";
        }

        private static String field(Optional<String> value) {
            return value.map(Kses::escAttr).orElse("-");
        }

        private static String list(Optional<List<String>> value) {
            return field(value.map(items -> String.join(",", items)));
        }
    }
}
