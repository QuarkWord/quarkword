package org.quarkword.theme.runtime;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.panache.common.Sort;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;
import java.util.List;
import org.quarkword.core.SiteCreated;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.persistence.runtime.SiteRepository;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeRegistry;

/**
 * Gives every site the options that name its active theme, as WordPress's installer does when it switches to the
 * default theme: a site without a {@code stylesheet} option gets {@code stylesheet} and {@code template} set to the
 * default theme and its template (autoloaded). A site that has a {@code stylesheet} option keeps it. A new site gets
 * them inside the transaction that creates it; at start-up, every existing site (archived and deleted ones included)
 * gets them, each in a transaction of its own. Nothing else is written: no {@code current_theme} and no theme mods.
 */
@ApplicationScoped
public class ThemeOptionsSeed {

    static final String STYLESHEET = "stylesheet";
    static final String TEMPLATE = "template";

    @Inject
    ThemeRegistry registry;

    @Inject
    OptionWrites options;

    @Inject
    SiteRepository sites;

    @Inject
    SiteScope scope;

    /** A new site's options, inside its creation transaction (bound to the network). */
    void siteCreated(@Observes @Priority(Interceptor.Priority.LIBRARY_BEFORE) SiteCreated event) {
        seed(event.site());
    }

    /** At start-up, every existing site's options. */
    void started(@Observes @Priority(Interceptor.Priority.LIBRARY_AFTER) StartupEvent start) {
        seedEverySite();
    }

    /**
     * Every existing site without a {@code stylesheet} option gets the default theme, each in a transaction of its own.
     */
    public void seedEverySite() {
        List<SiteId> all = QuarkusTransaction.requiringNew()
                .call(() -> sites.findAll(Sort.by("id")).list().stream()
                        .map(site -> SiteId.of(site.id))
                        .toList());
        for (SiteId site : all) {
            scope.run(site, () -> seed(site));
        }
    }

    /**
     * Sets the site's {@code stylesheet} and {@code template} options to the default theme when it has no
     * {@code stylesheet} option ({@code add_option}, which changes nothing when the option exists); returns whether
     * it did. The caller is bound to the site or to the network.
     */
    public boolean seed(SiteId site) {
        InstalledTheme theme = registry.defaultTheme();
        if (!options.add(site, STYLESHEET, TextNode.valueOf(theme.stylesheet()), true)) {
            return false;
        }
        options.add(site, TEMPLATE, TextNode.valueOf(theme.template()), true);
        return true;
    }
}
