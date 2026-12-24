package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.MultiResultNode;
import io.quarkus.qute.ResolutionContext;
import io.quarkus.qute.ResultNode;
import io.quarkus.qute.SectionBlock;
import io.quarkus.qute.SectionHelper;
import io.quarkus.qute.SectionHelperFactory;
import io.quarkus.qute.TemplateException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;
import org.quarkword.theme.qute.PostApi;
import org.quarkword.theme.qute.ThemeQuteApi;

/**
 * The {@code {#loop}...{#else}...{/loop}} section of theme Qute files, WordPress's
 * {@code if ( have_posts() ) : while ( have_posts() ) : the_post(); ... endwhile; else: ... endif;}: its block once per
 * post of the page's main query ({@code posts}), in order, each rendered inside the loop item of that post
 * ({@link PostApis.PagePosts#loop}), with {@code post} naming the item's post; the {@code {#else}} block when the
 * page shows no post. The section takes no parameter.
 *
 * <p>Qute renders a section's block on the calling thread, in document order, so each item's block is done before
 * the item ends. A {@code {#loop}} inside a running {@code {#loop}} prints nothing, neither its block nor its
 * {@code {#else}}: WordPress's loop nested in the loop rewinds the main query and never ends. A file whose kind has no
 * {@code posts} root (a pattern) fails the render.
 */
public final class LoopSectionFactory implements SectionHelperFactory<LoopSectionFactory.Loop> {

    private static final String ELSE = "else";

    @Override
    public List<String> getDefaultAliases() {
        return List.of(ThemeQuteApi.LOOP);
    }

    @Override
    public List<String> getBlockLabels() {
        return List.of(ELSE);
    }

    @Override
    public ParametersInfo getParameters() {
        return ParametersInfo.EMPTY;
    }

    @Override
    public Loop initialize(SectionInitContext context) {
        if (!context.getParameters().isEmpty()) {
            throw new TemplateException(
                    "the section {#" + ThemeQuteApi.LOOP + "} takes no parameter, in {#" + ThemeQuteApi.LOOP + " "
                            + String.join(" ", context.getParameters().values()) + "}");
        }
        SectionBlock main = context.getBlocks().get(0);
        SectionBlock otherwise = context.getBlocks().size() > 1 ? context.getBlock(ELSE) : null;
        return new Loop(main, otherwise);
    }

    /** One {@code {#loop}} of a parsed file. */
    public static final class Loop implements SectionHelper {

        private final SectionBlock main;
        private final SectionBlock otherwise;

        Loop(SectionBlock main, SectionBlock otherwise) {
            this.main = main;
            this.otherwise = otherwise;
        }

        @Override
        public CompletionStage<ResultNode> resolve(SectionResolutionContext context) {
            Optional<PostApis.PagePosts> found = posts(context.resolutionContext());
            if (found.isEmpty()) {
                return CompletableFuture.failedFuture(new TemplateException(
                        "the section {#" + ThemeQuteApi.LOOP + "} is not available to this file: it has no posts"));
            }
            PostApis.PagePosts posts = found.get();
            if (posts.running()) {
                return ResultNode.NOOP;
            }
            if (posts.empty()) {
                return otherwise == null ? ResultNode.NOOP : context.execute(otherwise, context.resolutionContext());
            }
            List<ResultNode> items;
            try {
                items = posts.loop(post -> {
                    ResolutionContext child = context.resolutionContext().createChild(new Frame(post), null);
                    // resolved now, on this thread, while the item is set up
                    return context.execute(main, child).toCompletableFuture().join();
                });
            } catch (CompletionException e) {
                return CompletableFuture.failedFuture(e.getCause() == null ? e : e.getCause());
            } catch (RuntimeException e) {
                return CompletableFuture.failedFuture(e);
            }
            @SuppressWarnings("unchecked")
            Supplier<ResultNode>[] nodes = items.stream()
                    .map(node -> (Supplier<ResultNode>) () -> node)
                    .toArray(Supplier[]::new);
            return CompletableFuture.completedFuture(new MultiResultNode(nodes));
        }

        /** The page's posts, from the data the file was rendered with. */
        private static Optional<PostApis.PagePosts> posts(ResolutionContext context) {
            ResolutionContext root = context;
            while (root.getParent() != null) {
                root = root.getParent();
            }
            if (!(root.getData() instanceof QutePage page)) {
                return Optional.empty();
            }
            return page.root("posts")
                    .filter(PostApis.PagePosts.class::isInstance)
                    .map(PostApis.PagePosts.class::cast);
        }
    }

    /** The data of one item of a loop: the root {@code post}, the item's post; every other name is the page's. */
    record Frame(PostApi post) {

        /** Nothing a theme can read. */
        @Override
        public String toString() {
            return "";
        }
    }
}
