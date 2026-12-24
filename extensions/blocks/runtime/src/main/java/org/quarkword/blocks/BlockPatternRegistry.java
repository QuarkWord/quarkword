package org.quarkword.blocks;

import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.runtime.Registries;

/**
 * The registered block patterns: those of the current site's {@link SitePatternSource}s, asked on every call, merged
 * with those every {@link BlockPatternProvider} bean registered at start-up, as WordPress's registry holds them once
 * its {@code init} has run:
 *
 * <ol>
 *   <li>the site sources' patterns, the sources by their order (core patterns, then the active theme's), a name
 *       already registered by an earlier source skipped, as WordPress skips a theme pattern whose name is taken;
 *   <li>then the providers' patterns, a name already there replaced where it stood and a new name added at the end,
 *       as {@code register_block_pattern} does when a plugin registers on {@code init}. Among the providers, a pattern
 *       registered again under the same name replaces the earlier one where it stood.
 * </ol>
 *
 * Nothing of a site is kept: each call merges what the sources answer for the caller's site.
 */
@Startup
@ApplicationScoped
public class BlockPatternRegistry {

    @Inject
    @Any
    Instance<BlockPatternProvider> providers;

    @Inject
    @Any
    Instance<SitePatternSource> siteSources;

    private Map<String, BlockPattern> provided;

    private List<SitePatternSource> sources;

    BlockPatternRegistry() {}

    /** A registry over these providers' patterns (in registration order) and these site sources (in order). */
    BlockPatternRegistry(List<BlockPattern> provided, List<SitePatternSource> sources) {
        this.provided = Registries.replacingInPlace(provided, BlockPattern::name);
        this.sources = Registries.ordered(sources, SitePatternSource::order);
    }

    @PostConstruct
    void register() {
        provided = Registries.replacingInPlace(
                Registries.read(providers, BlockPatternProvider::order, BlockPatternProvider::patterns),
                BlockPattern::name);
        sources = Registries.beans(siteSources, SitePatternSource::order);
    }

    /** Every registered pattern of the current site, in registration order. */
    public List<BlockPattern> all() {
        Map<String, BlockPattern> merged = new LinkedHashMap<>();
        for (SitePatternSource source : sources) {
            for (BlockPattern pattern : source.patterns()) {
                merged.putIfAbsent(pattern.name(), pattern);
            }
        }
        merged.putAll(provided);
        return List.copyOf(merged.values());
    }

    /**
     * The pattern of the current site registered under exactly this name: a provider's, else the first source's that
     * finds it ({@link SitePatternSource#find}), so a lookup costs what the sources' own lookups cost.
     */
    public Optional<BlockPattern> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        BlockPattern registered = provided.get(name);
        if (registered != null) {
            return Optional.of(registered);
        }
        for (SitePatternSource source : sources) {
            Optional<BlockPattern> found = source.find(name);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }
}
