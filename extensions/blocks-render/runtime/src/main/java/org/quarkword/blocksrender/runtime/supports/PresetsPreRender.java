package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code _wp_add_block_level_preset_styles}: before a block renders, a block whose type supports
 * {@code __experimentalSettings} and whose {@code settings} attribute is not PHP-empty adds the stylesheet of its own
 * presets ({@link PresetStylesheet}) as a bare {@code <style>} tag ({@code AssetCollector.addSupportStyle} at priority
 * 10, printed in the head of a block theme and the footer of a classic one). The scope is the presets class of the
 * block as it is before the data filters run ({@link ParsedBlocks#presetsClass}); the class the presets class filter
 * adds hashes the block after them, so the two differ when a data filter changed the block, as in WordPress. The
 * answer of the beans before this one is passed on unchanged: this bean never renders the block itself.
 */
@ApplicationScoped
@Priority(SupportOrder.PRE_PRESETS)
public class PresetsPreRender implements BlockPreRender {

    static final List<String> FEATURE = List.of("__experimentalSettings");

    private final Function<String, Optional<BlockType>> types;
    private final PresetStylesheet stylesheet;
    private final TypeSupports supports = new TypeSupports();

    @Inject
    public PresetsPreRender(BlockTypeRegistry registry, FluidTypography fluid) {
        this(registry::find, fluid);
    }

    /** A bean over {@code types}, the registered type of a block name, with {@code fluid} for the font sizes. */
    public PresetsPreRender(Function<String, Optional<BlockType>> types, FluidTypography fluid) {
        this.types = Objects.requireNonNull(types, "types");
        this.stylesheet = new PresetStylesheet(fluid, this.types);
    }

    @Override
    public Optional<String> preRender(
            Optional<String> previous, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
        if (parsed.name() == null) {
            return previous;
        }
        JsonNode settings = parsed.attribute("settings");
        if (Supports.phpEmpty(settings)) {
            return previous;
        }
        Optional<JsonNode> typeSupports = supports.of(types.apply(parsed.name()));
        if (typeSupports.isEmpty() || !Supports.hasSupport(typeSupports.get(), FEATURE, false)) {
            return previous;
        }
        String presetsClass = ParsedBlocks.presetsClass(parsed);
        // the class filter hashes the block again; when no data filter replaced it, the hash is the same
        scope.slot(Hashed.class, Hashed::new).put(parsed, presetsClass);
        String css = stylesheet.css("." + presetsClass, settings);
        if (!css.isEmpty()) {
            scope.assets().addSupportStyle(css, 10);
        }
        return previous;
    }

    /**
     * The presets class of {@code parsed} as the class filter needs it: the one this bean computed for the same block
     * object of the scope (taken out, so it is used once), else a new hash.
     */
    static String presetsClass(RenderScope scope, Block parsed) {
        String known = scope.slot(Hashed.class, Hashed::new).remove(parsed);
        return known != null ? known : ParsedBlocks.presetsClass(parsed);
    }

    /**
     * The presets classes this bean computed in a scope, by block identity, until the class filter takes them. An entry
     * the class filter never takes (a block whose content ends empty, or that visibility hid) stays until the request's
     * scope ends: the slot is request-scoped and bounded by the request's block count.
     */
    static final class Hashed extends IdentityHashMap<Block, String> {
        private static final long serialVersionUID = 1L;
    }
}
