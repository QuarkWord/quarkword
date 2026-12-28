package org.quarkword.theme.deployment;

/**
 * The head lines the page tests expect, each as WordPress printed it for the test themes and the fixture with every
 * stylesheet linked; {@code h} is the test site's address.
 */
final class HeadLines {

    private HeadLines() {}

    static final String CHARSET = "<meta charset=\"UTF-8\">\n";

    static final String CANVAS_START = "\t<meta charset=\"UTF-8\" />\n"
            + "\t<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\" />\n"
            + "<meta name='robots' content='max-image-preview:large' />\n";

    static final String TITLE = "<title>First post &#8211; Test</title>\n";
    static final String ROBOTS = "<meta name='robots' content='max-image-preview:large' />\n";

    static final String AUTO = "<style id=\"wp-img-auto-sizes-contain-inline-css\">\n"
            + "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}\n"
            + "/*# sourceURL=wp-img-auto-sizes-contain-inline-css */\n"
            + "</style>\n";

    static final String EXTRA = "<style id=\"wp-block-library-inline-css-extra\">\n.extra-lib{color:red}\n"
            + "/*# sourceURL=wp-block-library-inline-css */\n</style>\n";

    static final String GROUP_SUPPORTS = "<style id=\"core-block-supports-inline-css\">\n"
            + ".wp-container-core-group-is-layout-c1359bfd > :where(:not(.alignleft):not(.alignright)"
            + ":not(.alignfull)){max-width:500px;margin-left:auto !important;margin-right:auto !important;}"
            + ".wp-container-core-group-is-layout-c1359bfd > .alignwide{max-width:500px;}"
            + ".wp-container-core-group-is-layout-c1359bfd .alignfull{max-width:none;}\n"
            + "/*# sourceURL=core-block-supports-inline-css */\n"
            + "</style>\n";

    static String block(String h, String name) {
        return "<link rel='stylesheet' id='wp-block-" + name + "-css' href='" + h + "/wp-includes/blocks/" + name
                + "/style.min.css?ver=7.1.3' media='all' />\n";
    }

    static String library(String h) {
        return "<link rel='stylesheet' id='wp-block-library-css' href='" + h
                + "/wp-includes/css/dist/block-library/common.min.css?ver=7.1.3' media='all' />\n";
    }

    static String classicThemeStyles(String h) {
        return "<link rel='stylesheet' id='classic-theme-styles-css' href='" + h
                + "/wp-includes/css/classic-themes.min.css?ver=7.1.3' media='all' />\n";
    }

    static String theme(String h) {
        return "<link rel='stylesheet' id='qwshellq-style-css' href='" + h
                + "/wp-content/themes/qwshellq/style.css?ver=1.0' media='all' />\n";
    }

    static String box(String h) {
        return "<link rel='stylesheet' id='qw-box-style-css' href='" + h + "/wp-content/qw-box.css?ver=3' media='all'"
                + " />\n<style id=\"qw-box-style-inline-css\">\n.qw-box{color:blue}\n"
                + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n";
    }

    static String late(String h) {
        return "<link rel='stylesheet' id='qw-late-css' href='" + h + "/wp-content/qw-late.css?ver=4' media='all' />\n"
                + "<style id=\"qw-late-inline-css\">\n.qw-late{color:green}\n"
                + "/*# sourceURL=qw-late-inline-css */\n</style>\n";
    }

    /** The single post's link run at priority 10. */
    static String singleLinks(PageSites.Site site) {
        String h = site.home;
        long id = site.first.value();
        return "<link rel=\"https://api.w.org/\" href=\"" + h + "/wp-json/\" /><link rel=\"alternate\" title=\"JSON\""
                + " type=\"application/json\" href=\"" + h + "/wp-json/wp/v2/posts/" + id + "\" />"
                + "<link rel=\"canonical\" href=\"" + h + "/2026/01/05/first-post/\" />\n"
                + "<link rel='shortlink' href='" + h + "/?p=" + id + "' />\n";
    }

    /** The fixture's single post: the late core block styles after the library, the support styles at the end. */
    static String singleHead(PageSites.Site site) {
        String h = site.home;
        return TITLE + ROBOTS + AUTO + library(h) + "\n" + block(h, "heading") + block(h, "image")
                + block(h, "paragraph") + block(h, "group") + "\n" + classicThemeStyles(h) + "\n"
                + GlobalStylesDigests.CLASSIC + "\n" + theme(h)
                + singleLinks(site) + GROUP_SUPPORTS + "\n";
    }

    static String skipLink(String h) {
        return "<link rel='stylesheet' id='wp-block-template-skip-link-css' href='" + h
                + "/wp-includes/css/wp-block-template-skip-link.min.css?ver=7.1.3' media='all' />\n";
    }

    static String canvasTheme(String h) {
        return "<link rel='stylesheet' id='qwcanvas-style-css' href='" + h
                + "/wp-content/themes/qwcanvas/style.css?ver=1.0' media='all' />\n"
                + "<link rel='stylesheet' id='qwcanvas-urls-css' href='" + h
                + "/wp-content/themes/qwcanvas/css/urls.css?ver=1.0' media='all' />\n";
    }

    static String themeStyle(String h, String name) {
        return "<link rel='stylesheet' id='wp-block-" + name + "-theme-css' href='" + h + "/wp-includes/blocks/" + name
                + "/theme.min.css?ver=7.1.3' media='all' />\n";
    }
}
