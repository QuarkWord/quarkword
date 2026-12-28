package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;
import org.quarkword.core.SiteContext;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.lib.wpthemejson.VariationInstanceCss;

/**
 * The block style variation instance stylesheets of the global styles module, in place of the blocks-render default
 * that writes none: WordPress's {@code wp_render_block_style_variation_support_styles} stylesheet, written by the
 * theme.json library ({@link VariationInstanceCss}) from the current site's resolved styles, read on every call: their
 * environment (the block types, the registered block styles and the caps) and their merged settings, which fluid font
 * sizes read. Nothing is kept per site.
 *
 * <p>The notices of writing an instance's stylesheet are logged at debug level. A stylesheet holding {@code </style>}
 * (which WordPress reports as style tags passed to {@code wp_add_inline_style()}, adding the text all the same) is
 * logged at WARN once per version of the site's styles, block type and variation, within the budget the notices of
 * front styles share. When the stylesheet cannot be written the instance gets none ({@code ""}: the block keeps its
 * instance number but gets no instance class): the first failure of each site (its id and its {@code siteurl}
 * option, read without a database lookup of the site) and exception class is logged as a warning (at most
 * {@value Failures#LIMIT} of them while the application runs), later ones at debug level.
 */
@ApplicationScoped
public class ThemeJsonVariationCss implements BlockStyleVariationCss {

    private static final Logger LOG = Logger.getLogger(ThemeJsonVariationCss.class);

    private static final String STYLE_CLOSE = "</style>";

    /** The notice of a stylesheet holding a closing style tag. */
    static final String STYLE_CLOSE_NOTICE = "the stylesheet holds a closing style tag, which WordPress reports as"
            + " style tags passed to wp_add_inline_style() and adds all the same";

    /** Told of the notices of writing one instance's stylesheet. */
    @FunctionalInterface
    interface Notices {

        /** {@code notices} were raised writing an instance of {@code variation} of {@code blockName}. */
        void raised(ResolvedStyles styles, String blockName, String variation, List<String> notices);
    }

    private final GlobalStyles globalStyles;
    private final Notices notices;
    private final Supplier<String> siteAddress;
    private final Failures failures = new Failures();

    @Inject
    public ThemeJsonVariationCss(GlobalStyles globalStyles, GlobalStylesResolver resolver, SiteContext site) {
        this(globalStyles, resolver::variationNotices, () -> address(site));
    }

    /** A bean reading {@code globalStyles}, telling {@code notices} of each instance's notices. */
    ThemeJsonVariationCss(GlobalStyles globalStyles, Notices notices, Supplier<String> siteAddress) {
        this.globalStyles = Objects.requireNonNull(globalStyles, "globalStyles");
        this.notices = Objects.requireNonNull(notices, "notices");
        this.siteAddress = Objects.requireNonNull(siteAddress, "siteAddress");
    }

    @Override
    public String css(
            String blockName,
            String instance,
            JsonNode variation,
            JsonNode elements,
            JsonNode blocks,
            JsonNode viewport) {
        try {
            ResolvedStyles current = globalStyles.current();
            VariationInstanceCss.Result result = VariationInstanceCss.css(
                    current.environment(),
                    blockName,
                    instance,
                    variation,
                    elements,
                    blocks,
                    viewport,
                    current.settings());
            for (String warning : result.warnings()) {
                LOG.debugf(
                        "The stylesheet of the block style variation instance %s of %s: %s",
                        instance, blockName, warning);
            }
            if (containsStyleClose(result.css())) {
                notices.raised(current, blockName, variationName(instance), List.of(STYLE_CLOSE_NOTICE));
            }
            return result.css();
        } catch (RuntimeException e) {
            // the page is served without this instance's stylesheet rather than failing
            String address;
            try {
                address = siteAddress.get();
            } catch (RuntimeException unreadable) {
                address = "";
            }
            if (failures.first(address, e.getClass().getName())) {
                LOG.warnf(
                        e,
                        "The stylesheet of a block style variation instance of %s on the site %s could not be written;"
                                + " the block gets no instance class",
                        blockName,
                        address);
            } else {
                LOG.debugf(
                        e,
                        "The stylesheet of a block style variation instance of %s on the site %s could not be written",
                        blockName,
                        address);
            }
            return "";
        }
    }

    /** The variation's name: the instance name without its {@code --<n>} suffix. */
    static String variationName(String instance) {
        int at = instance.lastIndexOf("--");
        return at < 0 ? instance : instance.substring(0, at);
    }

    /** Whether {@code css} holds {@code </style>}, ASCII letters compared without their case. */
    static boolean containsStyleClose(String css) {
        for (int i = 0; i + STYLE_CLOSE.length() <= css.length(); i++) {
            boolean match = true;
            for (int k = 0; k < STYLE_CLOSE.length() && match; k++) {
                char c = css.charAt(i + k);
                match = (c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c) == STYLE_CLOSE.charAt(k);
            }
            if (match) {
                return true;
            }
        }
        return false;
    }

    /**
     * The current site as a failure key: its id and its {@code siteurl} option (the request's option cache, no lookup
     * of the site itself); {@code ""} outside a site or when either cannot be read.
     */
    static String address(SiteContext site) {
        try {
            if (!site.isResolved()) {
                return "";
            }
            return site.siteId().value() + " " + site.options().string("siteurl", "");
        } catch (RuntimeException e) {
            return "";
        }
    }

    /**
     * The failures already logged as warnings: each site address and exception class once, at most {@link #LIMIT} of
     * them, so a stylesheet failing on every instance logs one warning and varying failures cannot fill the memory.
     */
    static final class Failures {

        /** The most distinct failures logged as warnings while the application runs. */
        static final int LIMIT = 1_000;

        private record Entry(String siteAddress, String exception) {}

        private final Set<Entry> logged = ConcurrentHashMap.newKeySet();

        /** Whether this failure is to be logged as a warning: the first time it comes, within the limit. */
        boolean first(String siteAddress, String exception) {
            if (logged.size() >= LIMIT) {
                return false;
            }
            return logged.add(new Entry(siteAddress, exception));
        }
    }
}
