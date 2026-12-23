package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.core.RenderedAssets;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * What a page prints for the assets the request's rendering collected, where WordPress 7.1.3 prints them. A classic
 * theme renders its content after {@code wp_head}, and WordPress's template buffer moves every style printed after the
 * head into it: right before {@code </head>} come the style queue with the stored styles ({@code core-block-supports}
 * and {@code wp-style-engine-*}) and then the duotone support's {@code core-block-supports-duotone}, which
 * {@code wp_footer} enqueues; the duotone rules are never stored in {@code core-block-supports}, as the content is
 * rendered after the step that stores them. The end of the body has what {@code wp_footer} echoes, by priority: the
 * items rendering added (the footer markup and the bare support style tags, in the order they were added) of
 * priorities below 10, the duotone SVG filters (hooked at priority 10 when WordPress loads, so before any item added
 * at that priority while rendering), then the added items of priority 10 and above. A block theme renders everything
 * before the head: the duotone rules join the {@code block-supports} store first, and the head has the style queue
 * and every bare support style tag; the end of the body has the footer markup around the SVG filters in the same
 * priority order. The page asks once it has rendered all its content: the answer is computed once per request (so the
 * duotone output is taken once, after every post) and both methods give their part of it. Outside a request and
 * outside {@code ScopeAccess.run} nothing was collected and both are empty.
 */
@ApplicationScoped
public class CollectedRenderedAssets implements RenderedAssets {

    /** The {@code wp_footer} priority of the duotone support's output. */
    static final int DUOTONE_FOOTER_PRIORITY = 10;

    /** The inline style every page's head starts with. */
    static final String AUTO_SIZES =
            StoredStyles.inlineStyleTag(AssetCollector.AUTO_SIZES_HANDLE, List.of(AssetCollector.AUTO_SIZES_CSS));

    private static final Set<String> PRINTED_FIRST = Set.of(AssetCollector.AUTO_SIZES_HANDLE);

    private final GlobalSettings settings;
    private final ThemeSupports theme;

    @Inject
    public CollectedRenderedAssets(GlobalSettings settings, ThemeSupports theme) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.theme = Objects.requireNonNull(theme, "theme");
    }

    /** The head and footer markup of one request. */
    record Printed(String head, String footer) {}

    @Override
    public String lateHeadMarkup() {
        return printed().head();
    }

    @Override
    public String footerMarkup() {
        return printed().footer();
    }

    private Printed printed() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        if (scope == null) {
            return new Printed("", "");
        }
        return scope.slot(Printed.class, () -> print(scope, settings.themeHasThemeJson(), theme.blockTheme()));
    }

    /** The markup of {@code scope}'s collected assets for a page of a theme with or without a theme.json. */
    static Printed print(RequestRenderScope scope, boolean themeHasThemeJson, boolean blockTheme) {
        CollectedAssets assets = scope.assets();
        DuotoneState duotone = DuotoneState.of(scope);
        boolean debug = scope.scriptDebug();
        // the duotone output goes through a collector of its own, so its handle prints after the stored styles
        CollectedAssets late = new CollectedAssets(new StyleStores(), debug);
        if (blockTheme) {
            duotone.storeBlockRules(scope.styleStores());
            duotone.footerAssets(late, themeHasThemeJson, debug);
            String head = AUTO_SIZES
                    + assets.printStoredStyles(PRINTED_FIRST)
                    + late.printStoredStyles()
                    + assets.printSupportStyles();
            return new Printed(head, footer(assets.footerItems(false), String.join("", late.footerMarkup())));
        }
        duotone.footerAssets(late, themeHasThemeJson, debug);
        String head = AUTO_SIZES + assets.printStoredStyles(PRINTED_FIRST) + late.printStoredStyles();
        String footer = footer(assets.footerItems(true), String.join("", late.footerMarkup()));
        return new Printed(head, footer);
    }

    /**
     * The end of the body: the items rendering added, by priority and in the order they were added within one, with
     * the duotone SVG filters {@code duotone} before the first item of priority 10 or above.
     */
    static String footer(List<AssetCollector.Timed> added, String duotone) {
        List<AssetCollector.Timed> ordered = new ArrayList<>(added);
        // a stable sort: the items of one priority keep the order they were added in
        ordered.sort(Comparator.comparingInt(AssetCollector.Timed::priority));
        StringBuilder out = new StringBuilder();
        boolean printed = false;
        for (AssetCollector.Timed item : ordered) {
            if (!printed && item.priority() >= DUOTONE_FOOTER_PRIORITY) {
                out.append(duotone);
                printed = true;
            }
            out.append(item.html());
        }
        if (!printed) {
            out.append(duotone);
        }
        return out.toString();
    }
}
