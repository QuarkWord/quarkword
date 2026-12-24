package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.EvalContext;
import io.quarkus.qute.ValueResolver;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.quarkword.theme.qute.RequestApi;
import org.quarkword.theme.qute.SiteApi;
import org.quarkword.theme.qute.ThemeQuteApi;

/**
 * The value resolvers of the Qute API: each answers the members of one API type by name, without reflection. A name
 * the type does not have, or one given parameters, is answered by none of them, so the render fails (rendering is
 * strict).
 */
public final class ApiResolvers {

    private ApiResolvers() {}

    /** The resolvers of the page's roots, {@link SiteApi} and {@link RequestApi}. */
    public static List<ValueResolver> all() {
        return List.of(new PageResolver(), new SiteResolver(), new RequestResolver());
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
}
