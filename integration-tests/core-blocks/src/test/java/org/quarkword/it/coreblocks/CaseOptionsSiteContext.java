package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.runtime.OptionNames;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.core.runtime.SiteZones;

/**
 * The test-only option-read layer of the render parity comparison: while a render case runs, the option values it
 * names are read in place of the stored ones, as WordPress's {@code pre_option_<name>} filters give them on the other
 * side. Only reads change; nothing is written. Between cases every read goes to the site's stored options.
 */
@Decorator
@Priority(10)
public abstract class CaseOptionsSiteContext implements SiteContext {

    @Inject
    @Delegate
    @Any
    SiteContext delegate;

    @Inject
    RenderCaseState state;

    @Override
    public SiteOptions options() {
        SiteOptions stored = delegate.options();
        Map<String, JsonNode> overrides =
                state.active().map(RenderCaseState.Active::options).orElse(Map.of());
        return overrides.isEmpty() ? stored : new Overridden(stored, overrides);
    }

    @Override
    public ZoneId zone() {
        Map<String, JsonNode> overrides =
                state.active().map(RenderCaseState.Active::options).orElse(Map.of());
        if (!overrides.containsKey("timezone_string") && !overrides.containsKey("gmt_offset")) {
            return delegate.zone();
        }
        SiteOptions options = options();
        return SiteZones.zoneOf(options.string("timezone_string", ""), options.string("gmt_offset", ""));
    }

    /** The stored options with some read as the case gives them. */
    record Overridden(SiteOptions stored, Map<String, JsonNode> overrides) implements SiteOptions {

        @Override
        public Optional<JsonNode> get(String name) {
            JsonNode value = overrides.get(OptionNames.normalize(name));
            return value != null ? Optional.of(value.deepCopy()) : stored.get(name);
        }

        @Override
        public String string(String name, String fallback) {
            JsonNode value = overrides.get(OptionNames.normalize(name));
            if (value == null) {
                return stored.string(name, fallback);
            }
            return value.isTextual() || value.isNumber() || value.isBoolean() ? PhpValues.toPhpString(value) : fallback;
        }

        @Override
        public long number(String name, long fallback) {
            JsonNode value = overrides.get(OptionNames.normalize(name));
            if (value == null) {
                return stored.number(name, fallback);
            }
            if (value.isIntegralNumber() && value.canConvertToLong()) {
                return value.longValue();
            }
            if (value.isTextual()) {
                try {
                    return Long.parseLong(value.textValue());
                } catch (NumberFormatException notAnInteger) {
                    return fallback;
                }
            }
            return fallback;
        }

        @Override
        public boolean flag(String name, boolean fallback) {
            JsonNode value = overrides.get(OptionNames.normalize(name));
            if (value == null) {
                return stored.flag(name, fallback);
            }
            if (value.isBoolean()) {
                return value.booleanValue();
            }
            if (value.isNumber()) {
                return value.doubleValue() != 0.0;
            }
            if (value.isTextual()) {
                return !(value.textValue().isEmpty() || value.textValue().equals("0"));
            }
            return value.isContainerNode() && value.size() > 0;
        }
    }
}
