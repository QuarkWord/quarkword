package org.quarkword.theme.runtime.head;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's custom logo styles ({@code _custom_logo_header_styles}) at priority 10, after the shortlink. When the
 * active theme's {@code custom-logo} support names {@code header-text} classes, the theme does not support
 * {@code custom-header} with {@code header-text}, and the {@code header_text} theme mod reads as false (it defaults to
 * true), a style element hides those classes, each through {@code sanitize_html_class}:
 *
 * <pre>
 * \t\t&lt;!-- Custom Logo: hide header text --&gt;
 * \t\t&lt;style id="custom-logo-css"&gt;
 * \t\t\t.site-title, .site-description {
 * \t\t\t\tposition: absolute;
 * \t\t\t\tclip-path: inset(50%);
 * \t\t\t}
 * \t\t&lt;/style&gt;
 * \t\t
 * </pre>
 *
 * (tabs written {@code \t}; the last line's two tabs open the next item's line). Block themes and Qute themes alike:
 * WordPress prints it for any theme with that support. Whether a logo is set does not matter.
 */
@ApplicationScoped
public class CustomLogoStyles implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(10, 60);

    @Inject
    ThemeMods mods;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        ThemeSupportSet supports = page.theme().active().supports();
        if (supports.has("custom-header", "header-text")) {
            return "";
        }
        JsonNode headerText = supports.get("custom-logo", "header-text").orElse(null);
        if (PhpValues.isEmpty(headerText)
                || !PhpValues.isEmpty(mods.get("header_text", BooleanNode.TRUE, page.siteUrl()))) {
            return "";
        }
        List<String> classes = new ArrayList<>();
        if (headerText.isArray() || headerText.isObject()) {
            headerText.forEach(value -> classes.add(Formatting.sanitizeHtmlClass(PhpValues.toPhpString(value))));
        } else {
            classes.add(Formatting.sanitizeHtmlClass(PhpValues.toPhpString(headerText)));
        }
        return "\t\t<!-- Custom Logo: hide header text -->\n"
                + "\t\t<style id=\"custom-logo-css\">\n"
                + "\t\t\t." + String.join(", .", classes) + " {\n"
                + "\t\t\t\tposition: absolute;\n"
                + "\t\t\t\tclip-path: inset(50%);\n"
                + "\t\t\t}\n"
                + "\t\t</style>\n"
                + "\t\t";
    }
}
