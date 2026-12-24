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
import org.quarkword.blocks.runtime.Registries;

/**
 * The registered block pattern categories: those every {@link BlockPatternCategoryProvider} bean registered at
 * start-up (the core categories first, then the application's), then those of the current site's
 * {@link SitePatternSource}s (the active theme's), asked on every call, the sources by their order. A category
 * registered again under the same name replaces the earlier one where it stood, as WordPress's category registry does.
 * Nothing of a site is kept.
 */
@Startup
@ApplicationScoped
public class BlockPatternCategoryRegistry {

    @Inject
    @Any
    Instance<BlockPatternCategoryProvider> providers;

    @Inject
    @Any
    Instance<SitePatternSource> siteSources;

    private Map<String, BlockPatternCategory> provided;

    private List<SitePatternSource> sources;

    BlockPatternCategoryRegistry() {}

    /** A registry over these providers' categories (in registration order) and these site sources (in order). */
    BlockPatternCategoryRegistry(List<BlockPatternCategory> provided, List<SitePatternSource> sources) {
        this.provided = Registries.replacingInPlace(provided, BlockPatternCategory::name);
        this.sources = Registries.ordered(sources, SitePatternSource::order);
    }

    @PostConstruct
    void register() {
        provided = Registries.replacingInPlace(
                Registries.read(
                        providers, BlockPatternCategoryProvider::order, BlockPatternCategoryProvider::categories),
                BlockPatternCategory::name);
        sources = Registries.beans(siteSources, SitePatternSource::order);
    }

    /** Every registered category of the current site, in registration order. */
    public List<BlockPatternCategory> all() {
        Map<String, BlockPatternCategory> merged = new LinkedHashMap<>(provided);
        for (SitePatternSource source : sources) {
            for (BlockPatternCategory category : source.categories()) {
                merged.put(category.name(), category);
            }
        }
        return List.copyOf(merged.values());
    }
}
