package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.RawString;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.function.Supplier;
import org.quarkword.blocksrender.CustomLogo;
import org.quarkword.blocksrender.HeaderImage;
import org.quarkword.core.SiteContext;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.theme.DocumentTitle;
import org.quarkword.theme.qute.RequestApi;
import org.quarkword.theme.qute.SiteApi;

/**
 * The values of the Qute API's {@code site} and {@code request} roots for the current site, made per page and never
 * kept. Each {@code site} member is read from the site when the page first prints it and kept for the page.
 */
@ApplicationScoped
public class PageApi {

    private static final Kses KSES = Kses.wordPress();

    @Inject
    SiteContext site;

    @Inject
    DocumentTitle titles;

    @Inject
    LinkBuilder links;

    @Inject
    CustomLogo logo;

    @Inject
    HeaderImage headerImage;

    /** The {@code site} root of a page of the current site. */
    public SiteApi site() {
        return new PageSite(
                once(() -> new RawString(titles.display(site.options().string("blogname", "")))),
                once(() -> new RawString(titles.display(site.options().string("blogdescription", "")))),
                once(() -> new RawString(KSES.escUrl(links.home() + "/"))),
                once(() -> new RawString(logo.html())),
                once(() -> new RawString(headerImage.html(Map.of()))),
                once(this::charset),
                once(this::language));
    }

    /** The {@code request} root of {@code request}, a request of the current site. */
    public RequestApi request(FrontRequest request) {
        FrontFlags flags = request.flags();
        boolean front = flags.isFrontPage(site.options(), request.queriedObject());
        String search = request.queryVars().get("s").orElse("");
        long paged = Math.max(1, Math.min(request.paged(), Integer.MAX_VALUE));
        return new PageRequest(flags, front, (int) paged, search);
    }

    /** {@code get_bloginfo('charset')}: the {@code blog_charset} option, {@code UTF-8} when empty. */
    public String charset() {
        String charset = site.options().string("blog_charset", "");
        return charset.isEmpty() ? "UTF-8" : charset;
    }

    /**
     * {@code get_bloginfo('language')}: the site's {@code WPLANG} option ({@code en_US} when PHP reads it as empty)
     * with {@code _} written {@code -}.
     */
    public String language() {
        String locale = site.options().string("WPLANG", "");
        if (locale.isEmpty() || locale.equals("0")) {
            locale = "en_US";
        }
        return locale.replace('_', '-');
    }

    private static <T> Supplier<T> once(Supplier<T> value) {
        return new Supplier<>() {
            private T computed;

            @Override
            public T get() {
                if (computed == null) {
                    computed = value.get();
                }
                return computed;
            }
        };
    }

    /** A page's {@code site} root: each member computed when first read. */
    private static final class PageSite implements SiteApi {
        private final Supplier<RawString> name;
        private final Supplier<RawString> description;
        private final Supplier<RawString> url;
        private final Supplier<RawString> customLogo;
        private final Supplier<RawString> headerImage;
        private final Supplier<String> charset;
        private final Supplier<String> language;

        PageSite(
                Supplier<RawString> name,
                Supplier<RawString> description,
                Supplier<RawString> url,
                Supplier<RawString> customLogo,
                Supplier<RawString> headerImage,
                Supplier<String> charset,
                Supplier<String> language) {
            this.name = name;
            this.description = description;
            this.url = url;
            this.customLogo = customLogo;
            this.headerImage = headerImage;
            this.charset = charset;
            this.language = language;
        }

        @Override
        public RawString name() {
            return name.get();
        }

        @Override
        public RawString description() {
            return description.get();
        }

        @Override
        public RawString url() {
            return url.get();
        }

        @Override
        public RawString customLogo() {
            return customLogo.get();
        }

        @Override
        public RawString headerImage() {
            return headerImage.get();
        }

        @Override
        public String charset() {
            return charset.get();
        }

        @Override
        public String language() {
            return language.get();
        }

        /** Nothing a theme can read: the site is printed through its members only. */
        @Override
        public String toString() {
            return "";
        }
    }

    /** A page's {@code request} root. */
    private record PageRequest(FrontFlags flags, boolean frontPage, int pageNumber, String searchText)
            implements RequestApi {

        @Override
        public boolean singular() {
            return flags.singular();
        }

        @Override
        public boolean single() {
            return flags.single();
        }

        @Override
        public boolean page() {
            return flags.page();
        }

        @Override
        public boolean attachment() {
            return flags.attachment();
        }

        @Override
        public boolean home() {
            return flags.home();
        }

        @Override
        public boolean archive() {
            return flags.archive();
        }

        @Override
        public boolean category() {
            return flags.category();
        }

        @Override
        public boolean tag() {
            return flags.tag();
        }

        @Override
        public boolean tax() {
            return flags.tax();
        }

        @Override
        public boolean author() {
            return flags.author();
        }

        @Override
        public boolean date() {
            return flags.date();
        }

        @Override
        public boolean search() {
            return flags.search();
        }

        @Override
        public boolean notFound() {
            return flags.is404();
        }

        @Override
        public boolean paged() {
            return flags.paged();
        }

        @Override
        public RawString searchQuery() {
            return new RawString(Kses.escAttr(searchText));
        }

        /** Nothing a theme can read: the request is printed through its members only. */
        @Override
        public String toString() {
            return "";
        }
    }
}
