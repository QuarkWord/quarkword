package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeRegistry;

/**
 * The block styles of the current site, WordPress's {@code WP_Block_Styles_Registry}: the styles the block types
 * declare in their {@code block.json}, then the {@code blockStyles} of the active theme's {@code quarkword-theme.json}
 * and of its parent's, as WordPress runs a child theme's {@code functions.php} before its parent's. A style a later
 * declaration registers again for the same block replaces the earlier one in its place, as WordPress's registry
 * replaces it.
 *
 * <p>Each answer reads the current site's active theme ({@link ThemeRegistry#active()}); what is kept is the installed
 * themes' immutable declarations, never anything per site. Outside a site the default theme answers.
 */
@ApplicationScoped
public class ThemeBlockStyles implements RegisteredBlockStyles {

    private final ThemeRegistry themes;
    private final BlockTypeRegistry types;

    @Inject
    public ThemeBlockStyles(ThemeRegistry themes, BlockTypeRegistry types) {
        this.themes = Objects.requireNonNull(themes, "themes");
        this.types = Objects.requireNonNull(types, "types");
    }

    @Override
    public boolean has(String blockName, String styleName) {
        if (blockName == null || styleName == null) {
            return false;
        }
        return typeDeclares(blockName, styleName) || declared(blockName).containsKey(styleName);
    }

    /** Whether the registered block type's own {@code styles} list has an entry named {@code styleName}. */
    private boolean typeDeclares(String blockName, String styleName) {
        Optional<BlockType> type = types.find(blockName);
        if (type.isEmpty()) {
            return false;
        }
        for (JsonNode style : type.get().styles()) {
            JsonNode name = style.path("name");
            if (name.isTextual() && styleName.equals(name.textValue())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<String> inlineStyles(String blockName) {
        if (blockName == null) {
            return List.of();
        }
        List<String> css = new ArrayList<>();
        for (Optional<String> inline : declared(blockName).values()) {
            inline.ifPresent(css::add);
        }
        return List.copyOf(css);
    }

    /** The styles the active theme and its parent declare for {@code blockName}, by name in registration order. */
    private Map<String, Optional<String>> declared(String blockName) {
        Map<String, Optional<String>> styles = new LinkedHashMap<>();
        for (InstalledTheme theme : themes.active().chain()) {
            for (ThemeDeclaration.BlockStyle style : theme.declaration().blockStyles()) {
                if (style.block().equals(blockName)) {
                    styles.put(style.name(), style.inlineStyle());
                }
            }
        }
        return styles;
    }
}
