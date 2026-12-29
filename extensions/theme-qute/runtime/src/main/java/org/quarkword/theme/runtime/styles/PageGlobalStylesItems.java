package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.globalstyles.PageGlobalStyles;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.theme.PageContext;

/**
 * The inline items of the {@code global-styles} handle a page prints, from the current site's global styles
 * ({@link PageGlobalStyles}): an empty list registers no handle, as WordPress registers none when its stylesheet is
 * empty; and the font faces' element ({@link #fontFaces}). When they cannot be written the page prints none: the
 * first failure of each site address and exception class is logged as a warning (at most {@value Failures#LIMIT} of
 * them while the application runs), later ones at debug level.
 */
@ApplicationScoped
public class PageGlobalStylesItems {

    private static final Logger LOG = Logger.getLogger(PageGlobalStylesItems.class);

    private static final String STYLE_OPEN = "<style";

    private static final String STYLE_CLOSE = "</style>";

    @Inject
    PageGlobalStyles pageGlobalStyles;

    private final Failures failures = new Failures();

    /**
     * The items on a block theme's page whose head prints after blocks rendered (its canvas, or a Qute template's page
     * whose shell rendered blocks above its head), whose style queue at {@code wp_enqueue_scripts} is {@code queue} and
     * whose rendering so far used {@code scope}: the stylesheet item, the block items of the non-core blocks and of the
     * core blocks whose style is queued, then, when there are items, the custom properties of the duotone presets the
     * blocks used ({@code WP_Duotone::output_global_styles}) as one more item, stored as {@code wp_add_inline_style}
     * stores it. Empty when the site's global styles cannot be written.
     */
    public List<String> canvas(PageContext page, List<String> queue, RenderScope scope) {
        List<String> items = items(page, queue);
        if (items.isEmpty()) {
            return List.of();
        }
        String duotone = inlineItem(DuotoneState.of(scope).presetsCss());
        if (duotone.isEmpty() || duotone.equals("0")) {
            return items;
        }
        List<String> all = new ArrayList<>(items.size() + 1);
        all.addAll(items);
        all.add(duotone);
        return List.copyOf(all);
    }

    /**
     * The items on a classic theme's page, written as WordPress writes them when the footer starts, for the handles
     * {@code queued} by then (the head's and the body's): the stylesheet item and the block items of the non-core
     * blocks and of the core blocks whose style is queued; no custom properties of the duotone presets (a classic theme
     * prints them in {@code core-block-supports-duotone}). Empty when the site's global styles cannot be written.
     */
    public List<String> classic(PageContext page, List<String> queued) {
        return items(page, queued);
    }

    /**
     * The font faces' element on any page ({@code wp-fonts-local}, {@code wp_print_font_faces()} at {@code wp_head}
     * 50), as the current site's front styles hold it for the page's address: WordPress strips tags from the faces
     * before printing them, so no theme or user value can end the element. {@code ""} when no face prints, and when the
     * site's global styles cannot be written.
     */
    public String fontFaces(PageContext page) {
        try {
            return pageGlobalStyles.front(page.siteUrl()).fontFaces();
        } catch (RuntimeException e) {
            failed(page, e);
            return "";
        }
    }

    /** The items for the style queue {@code queue}; empty when the site's global styles cannot be written. */
    private List<String> items(PageContext page, List<String> queue) {
        try {
            Set<String> queued = new HashSet<>(queue);
            return pageGlobalStyles.front(page.siteUrl()).items(queued::contains);
        } catch (RuntimeException e) {
            failed(page, e);
            return List.of();
        }
    }

    /** A page is served without global styles rather than failing; the first failure of its kind is a warning. */
    private void failed(PageContext page, RuntimeException e) {
        if (failures.first(page.siteUrl(), e.getClass().getName())) {
            LOG.warnf(e, "The global styles of the pages of %s could not be written; pages print none", page.siteUrl());
        } else {
            LOG.debugf(e, "The global styles of the pages of %s could not be written", page.siteUrl());
        }
    }

    /**
     * The failures already logged as warnings: each site address and exception class once, at most {@link #LIMIT} of
     * them, so global styles failing on every request log one warning and varying failures cannot fill the memory.
     */
    static final class Failures {

        /** The most distinct failures logged as warnings while the application runs. */
        static final int LIMIT = 1_000;

        private record Entry(String siteUrl, String exception) {}

        private final Set<Entry> logged = ConcurrentHashMap.newKeySet();

        /** Whether this failure is to be logged as a warning: the first time it comes, within the limit. */
        boolean first(String siteUrl, String exception) {
            if (logged.size() >= LIMIT) {
                return false;
            }
            return logged.add(new Entry(siteUrl, exception));
        }
    }

    /**
     * An inline item as {@code wp_add_inline_style} stores it: a text holding {@code </style>} (ASCII letters in any
     * case) loses the text from its first {@code <style} through that tag's {@code >} and its last {@code </style>},
     * keeping what lies between them (only when that {@code >} comes before the last {@code </style>}), and is trimmed
     * as PHP trims; any other text is kept as it is.
     */
    static String inlineItem(String css) {
        int last = lastIndexOfAscii(css, STYLE_CLOSE);
        if (last < 0) {
            return css;
        }
        String out = css;
        int open = indexOfAscii(css, STYLE_OPEN);
        if (open >= 0) {
            int close = css.indexOf('>', open + STYLE_OPEN.length());
            if (close >= 0 && last > close) {
                out = css.substring(0, open)
                        + css.substring(close + 1, last)
                        + css.substring(last + STYLE_CLOSE.length());
            }
        }
        return Formatting.phpTrim(out);
    }

    private static int indexOfAscii(String text, String lower) {
        for (int i = 0; i + lower.length() <= text.length(); i++) {
            if (matchesAscii(text, i, lower)) {
                return i;
            }
        }
        return -1;
    }

    private static int lastIndexOfAscii(String text, String lower) {
        for (int i = text.length() - lower.length(); i >= 0; i--) {
            if (matchesAscii(text, i, lower)) {
                return i;
            }
        }
        return -1;
    }

    /** Whether {@code text} holds {@code lower} at {@code at}, ASCII letters compared without their case. */
    private static boolean matchesAscii(String text, int at, String lower) {
        for (int k = 0; k < lower.length(); k++) {
            char c = text.charAt(at + k);
            if ((c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c) != lower.charAt(k)) {
                return false;
            }
        }
        return true;
    }
}
