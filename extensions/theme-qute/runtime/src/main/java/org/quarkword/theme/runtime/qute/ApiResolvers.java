package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.EvalContext;
import io.quarkus.qute.RawString;
import io.quarkus.qute.ValueResolver;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.quarkword.theme.qute.AuthorApi;
import org.quarkword.theme.qute.PostApi;
import org.quarkword.theme.qute.PostsApi;
import org.quarkword.theme.qute.RequestApi;
import org.quarkword.theme.qute.SiteApi;
import org.quarkword.theme.qute.TermApi;
import org.quarkword.theme.qute.ThemeQuteApi;

/**
 * The value resolvers of the Qute API: each answers the members of one API type by name, without reflection. A name
 * the type does not have, or one given parameters, is answered by none of them, so the render fails (rendering is
 * strict).
 */
public final class ApiResolvers {

    private ApiResolvers() {}

    /**
     * The resolvers of the page's roots, a loop item's {@code post}, {@link SiteApi}, {@link RequestApi},
     * {@link PostsApi}, {@link PostApi}, {@link TermApi} and {@link AuthorApi}.
     */
    public static List<ValueResolver> all() {
        return List.of(
                new PageResolver(),
                new FrameResolver(),
                new SiteResolver(),
                new RequestResolver(),
                new PostsResolver(),
                new PostResolver(),
                new TermResolver(),
                new AuthorResolver());
    }

    private static boolean plain(EvalContext context) {
        return context.getParams().isEmpty();
    }

    /** The roots of a page, as the file's kind may print them. */
    static final class PageResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof QutePage page && plain(context) && page.has(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            QutePage page = (QutePage) context.getBase();
            return CompletableFuture.completedFuture(
                    page.root(context.getName()).orElse(null));
        }
    }

    /** The members of {@link SiteApi}. */
    static final class SiteResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof SiteApi
                    && plain(context)
                    && ThemeQuteApi.SITE_MEMBERS.contains(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            SiteApi site = (SiteApi) context.getBase();
            Object value = switch (context.getName()) {
                case "name" -> site.name();
                case "description" -> site.description();
                case "url" -> site.url();
                case "customLogo" -> site.customLogo();
                case "headerImage" -> site.headerImage();
                case "charset" -> site.charset();
                case "language" -> site.language();
                default -> throw new IllegalStateException("not a site member: " + context.getName());
            };
            return CompletableFuture.completedFuture(value);
        }
    }

    /** The members of {@link RequestApi}. */
    static final class RequestResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof RequestApi
                    && plain(context)
                    && ThemeQuteApi.REQUEST_MEMBERS.contains(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            RequestApi request = (RequestApi) context.getBase();
            Object value = switch (context.getName()) {
                case "singular" -> request.singular();
                case "single" -> request.single();
                case "page" -> request.page();
                case "attachment" -> request.attachment();
                case "home" -> request.home();
                case "frontPage" -> request.frontPage();
                case "archive" -> request.archive();
                case "category" -> request.category();
                case "tag" -> request.tag();
                case "tax" -> request.tax();
                case "author" -> request.author();
                case "date" -> request.date();
                case "search" -> request.search();
                case "notFound" -> request.notFound();
                case "paged" -> request.paged();
                case "pageNumber" -> request.pageNumber();
                case "searchQuery" -> request.searchQuery();
                case "searchText" -> request.searchText();
                default -> throw new IllegalStateException("not a request member: " + context.getName());
            };
            return CompletableFuture.completedFuture(value);
        }
    }

    /** The root {@code post} of a loop item; every other name is left to the page. */
    static final class FrameResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof LoopSectionFactory.Frame
                    && plain(context)
                    && "post".equals(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            return CompletableFuture.completedFuture(((LoopSectionFactory.Frame) context.getBase()).post());
        }
    }

    /** The members of {@link PostsApi}. */
    static final class PostsResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof PostsApi
                    && plain(context)
                    && ThemeQuteApi.POSTS_MEMBERS.contains(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            PostsApi posts = (PostsApi) context.getBase();
            Object value = switch (context.getName()) {
                case "empty" -> posts.empty();
                case "size" -> posts.size();
                case "found" -> posts.found();
                case "maxPages" -> posts.maxPages();
                default -> throw new IllegalStateException("not a posts member: " + context.getName());
            };
            return CompletableFuture.completedFuture(value);
        }
    }

    /** The members of {@link PostApi}; {@code terms} with its one parameter, every other member without one. */
    static final class PostResolver implements ValueResolver {

        private static final String TERMS = "terms";

        @Override
        public boolean appliesTo(EvalContext context) {
            if (!(context.getBase() instanceof PostApi) || !ThemeQuteApi.POST_MEMBERS.contains(context.getName())) {
                return false;
            }
            return TERMS.equals(context.getName()) ? context.getParams().size() == 1 : plain(context);
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            PostApi post = (PostApi) context.getBase();
            if (TERMS.equals(context.getName())) {
                return context.evaluate(context.getParams().get(0)).thenApply(taxonomy -> post.terms(text(taxonomy)));
            }
            Object value = switch (context.getName()) {
                case "title" -> post.title();
                case "titleAttribute" -> post.titleAttribute();
                case "permalink" -> post.permalink();
                case "content" -> post.content();
                case "excerpt" -> post.excerpt();
                case "classes" -> post.classes();
                case "thumbnail" -> post.thumbnail();
                case "id" -> post.id();
                case "type" -> post.type();
                case "slug" -> post.slug();
                case "author" -> post.author();
                default -> throw new IllegalStateException("not a post member: " + context.getName());
            };
            return CompletableFuture.completedFuture(value);
        }

        /** A parameter's value as text: a raw value's markup, {@code null} as {@code ""}. */
        private static String text(Object value) {
            return value instanceof RawString raw ? raw.getValue() : value == null ? "" : value.toString();
        }
    }

    /** The members of {@link TermApi}. */
    static final class TermResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof TermApi
                    && plain(context)
                    && ThemeQuteApi.TERM_MEMBERS.contains(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            TermApi term = (TermApi) context.getBase();
            Object value = switch (context.getName()) {
                case "name" -> term.name();
                case "slug" -> term.slug();
                case "link" -> term.link();
                default -> throw new IllegalStateException("not a term member: " + context.getName());
            };
            return CompletableFuture.completedFuture(value);
        }
    }

    /** The members of {@link AuthorApi}. */
    static final class AuthorResolver implements ValueResolver {

        @Override
        public boolean appliesTo(EvalContext context) {
            return context.getBase() instanceof AuthorApi
                    && plain(context)
                    && ThemeQuteApi.AUTHOR_MEMBERS.contains(context.getName());
        }

        @Override
        public CompletionStage<Object> resolve(EvalContext context) {
            AuthorApi author = (AuthorApi) context.getBase();
            Object value = switch (context.getName()) {
                case "name" -> author.name();
                case "link" -> author.link();
                default -> throw new IllegalStateException("not an author member: " + context.getName());
            };
            return CompletableFuture.completedFuture(value);
        }
    }
}
