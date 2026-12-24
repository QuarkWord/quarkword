package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.EvalContext;
import io.quarkus.qute.NamespaceResolver;
import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.ThemeRegistry;

/**
 * The {@code theme:} namespace of theme Qute files: the addresses of the current site's active theme's files, each as
 * WordPress's {@code esc_url} writes it, printed as it is.
 *
 * <ul>
 *   <li>{@code {theme:asset('path')}}: {@code get_theme_file_uri(path)}, the theme's file, else its parent's;
 *   <li>{@code {theme:parentAsset('path')}}: {@code get_parent_theme_file_uri(path)}, always the parent's (the theme's
 *       own when it has no parent);
 *   <li>{@code {theme:templateUri}}: {@code get_template_directory_uri()}, the parent's directory (the theme's own
 *       when it has no parent).
 * </ul>
 *
 * The path is a literal or a value of the page's data, used as given: it is not normalised ({@code ../x} stays) and
 * only its leading slashes are dropped. The addresses are built on the site's address ({@code LinkBuilder.siteUrl()})
 * and the active theme is read on every call. Any other name of the namespace, or another number of parameters,
 * fails the render.
 */
@ApplicationScoped
public class ThemeNamespace implements NamespaceResolver {

    /** The namespace's name. */
    public static final String NAMESPACE = "theme";

    private static final Kses KSES = Kses.wordPress();

    private final ThemeRegistry registry;
    private final LinkBuilder links;

    @Inject
    public ThemeNamespace(ThemeRegistry registry, LinkBuilder links) {
        this.registry = registry;
        this.links = links;
    }

    @Override
    public String getNamespace() {
        return NAMESPACE;
    }

    @Override
    public CompletionStage<Object> resolve(EvalContext context) {
        String name = context.getName();
        int params = context.getParams().size();
        if ("templateUri".equals(name) && params == 0) {
            return CompletableFuture.completedFuture(new RawString(templateUri()));
        }
        if (("asset".equals(name) || "parentAsset".equals(name)) && params == 1) {
            boolean own = "asset".equals(name);
            return context.evaluate(context.getParams().get(0))
                    .thenApply(value -> new RawString(own ? asset(text(value)) : parentAsset(text(value))));
        }
        // a missing member fails the render, as strict rendering fails any other
        return CompletableFuture.failedFuture(new TemplateException("the namespace " + NAMESPACE + ": has no member "
                + name + " with " + params + " parameter(s); it has asset(path), parentAsset(path) and templateUri"));
    }

    /** {@code esc_url(get_theme_file_uri(path))} for the current site's active theme. */
    public String asset(String path) {
        ActiveThemeView theme = registry.active();
        return KSES.escUrl(theme.fileUri(links.siteUrl(), path));
    }

    /** {@code esc_url(get_parent_theme_file_uri(path))} for the current site's active theme. */
    public String parentAsset(String path) {
        ActiveThemeView theme = registry.active();
        return KSES.escUrl(theme.parentFileUri(links.siteUrl(), path));
    }

    /** {@code esc_url(get_template_directory_uri())} for the current site's active theme. */
    public String templateUri() {
        ActiveThemeView theme = registry.active();
        return KSES.escUrl(theme.active().templateDirectoryUri(links.siteUrl()));
    }

    private static String text(Object value) {
        return value instanceof RawString raw ? raw.getValue() : value == null ? "" : value.toString();
    }
}
