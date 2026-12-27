package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.lib.wpthemejson.PhpArrays;

/**
 * WordPress's fluid typography on the request's settings snapshot: the theme.json {@code settings.typography.fluid}
 * and {@code settings.layout.wideSize} of the active theme, with a caller's settings merged over them at the top
 * level. The computation is the theme.json library's
 * ({@link org.quarkword.lib.wpthemejson.FluidTypography}); this bean hands it the request's settings and logs the
 * notices WordPress raises at debug level.
 */
@ApplicationScoped
@DefaultBean
public class DefaultFluidTypography implements FluidTypography {

    private static final Logger LOG = Logger.getLogger(DefaultFluidTypography.class);

    private final GlobalSettings settings;

    @Inject
    public DefaultFluidTypography(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public Optional<String> fontSizeValue(JsonNode preset, JsonNode settingsOverride) {
        Objects.requireNonNull(preset, "preset");
        // a preset without a size, with an empty size or with fluid sizing turned off is answered without the
        // settings, so these cases answer outside a render scope too
        JsonNode site = readsSettings(preset)
                ? SettingsSnapshot.of(ScopeAccess.current(), settings).settings()
                : null;
        org.quarkword.lib.wpthemejson.FluidTypography.Result result =
                org.quarkword.lib.wpthemejson.FluidTypography.fontSizeValue(preset, override(settingsOverride), site);
        if (!result.warnings().isEmpty() && LOG.isDebugEnabled()) {
            JsonNode slug = preset.path("slug");
            for (String warning : result.warnings()) {
                LOG.debugf(
                        "wp_get_typography_font_size_value (preset %s): %s",
                        slug.isTextual() ? slug.textValue() : slug.toString(), warning);
            }
        }
        return result.value();
    }

    @Override
    public Optional<ValueAndUnit> valueAndUnit(JsonNode raw, String coerceTo, double rootSize, List<String> units) {
        return org.quarkword.lib.wpthemejson.FluidTypography.valueAndUnit(raw, coerceTo, rootSize, units)
                .map(v -> new ValueAndUnit(v.value(), v.unit()));
    }

    @Override
    public Optional<String> computedFluidValue(FluidArgs args) {
        Objects.requireNonNull(args, "args");
        return org.quarkword.lib.wpthemejson.FluidTypography.computedFluidValue(
                new org.quarkword.lib.wpthemejson.FluidTypography.FluidArgs(
                        args.minViewport(),
                        args.maxViewport(),
                        args.minFontSize(),
                        args.maxFontSize(),
                        args.scaleFactor()));
    }

    /**
     * Whether WordPress reads the settings for {@code preset}: not for a preset without a {@code size} (or with a
     * {@code null} one), with a size PHP's {@code empty()} holds true for, or with {@code fluid} set to {@code false};
     * those return before the settings are read.
     */
    private static boolean readsSettings(JsonNode preset) {
        JsonNode size = preset.path("size");
        JsonNode fluid = preset.path("fluid");
        return PhpArrays.isSet(size) && !PhpArrays.isEmpty(size) && !(fluid.isBoolean() && !fluid.booleanValue());
    }

    /**
     * The override as the library reads it: an object or a boolean (the deprecated form); a JSON null, a missing
     * node, text, a number or a list is no override (the argument is typed, so a text is not read as a query string
     * as PHP's {@code wp_parse_args} reads it).
     */
    private static JsonNode override(JsonNode settingsOverride) {
        if (settingsOverride == null || !(settingsOverride.isObject() || settingsOverride.isBoolean())) {
            return null;
        }
        return settingsOverride;
    }
}
