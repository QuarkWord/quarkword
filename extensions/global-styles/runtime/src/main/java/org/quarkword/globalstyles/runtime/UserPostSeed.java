package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.panache.common.Sort;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.interceptor.Interceptor;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.core.OptionChanged;
import org.quarkword.core.SiteCreated;
import org.quarkword.core.SiteDirectory;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.SiteRepository;
import org.quarkword.security.SystemIdentity;

/**
 * Seeds the user global styles post of every site's active theme, for every theme: at start-up for every existing site
 * (after the theme options are seeded), when a site is created (its active theme, whether or not a theme module
 * writes its {@code stylesheet} option), and whenever a site's {@code stylesheet} option changes to an installed
 * theme. The two later paths run once the change is committed, on a thread of their own; when both fire for one new
 * site, the seeding under the site's post lock leaves one post. Each seeding runs as the system in a site scope of its
 * own; one that fails is logged with the site and the stylesheet and never thrown.
 */
@ApplicationScoped
public class UserPostSeed {

    private static final Logger LOG = Logger.getLogger(UserPostSeed.class);

    static final String STYLESHEET = "stylesheet";

    @Inject
    ThemeSourceFiles sources;

    @Inject
    UserStylesPosts posts;

    @Inject
    SiteScope scope;

    @Inject
    SystemIdentity system;

    @Inject
    SiteDirectory directory;

    @Inject
    SiteRepository sites;

    /** At start-up, after the theme options are seeded: every existing site's active theme. */
    void started(@Observes @Priority(Interceptor.Priority.LIBRARY_AFTER + 1) StartupEvent start) {
        seedEverySite();
    }

    /**
     * A site's {@code stylesheet} option changed: once the change is committed, the new theme's post, when the value
     * names an installed theme. The seeding runs on a thread of its own, so it never joins the context of the code
     * that made the change (an HTTP request, a signed-in user, a site scope it holds open).
     */
    void stylesheetChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OptionChanged event) {
        if (!event.name().equals(STYLESHEET)) {
            return;
        }
        JsonNode value = event.after();
        if (!value.isTextual()) {
            return;
        }
        SiteId site = event.site();
        String stylesheet = value.textValue();
        Detached.start(
                "quarkword-global-styles-seed",
                () -> seedInstalled(site, stylesheet),
                () -> "the user global styles post of " + stylesheet + " on site " + site.value() + " was not seeded");
    }

    /**
     * A site was created: once its creation (with its default options, and the theme options a theme module writes in
     * the same transaction) is committed, the post of its active theme. It runs after the commit rather than inside the
     * creating transaction, as {@link #stylesheetChanged} does, so the seeding reads the site's committed options under
     * a site scope and the system identity of its own, never the creator's context, and a failure can never undo the
     * site's creation.
     */
    void siteCreated(@Observes(during = TransactionPhase.AFTER_SUCCESS) SiteCreated event) {
        SiteId site = event.site();
        Detached.start(
                "quarkword-global-styles-seed",
                () -> seedActive(site),
                () -> "the user global styles post of the new site " + site.value() + " was not seeded");
    }

    /**
     * Every existing site's active theme, each site in a transaction of its own, one after the other. Run from code
     * not bound to a site (start-up).
     */
    public void seedEverySite() {
        List<SiteId> all = QuarkusTransaction.requiringNew()
                .call(() -> sites.findAll(Sort.by("id")).list().stream()
                        .map(site -> SiteId.of(site.id))
                        .toList());
        seedSites(all);
    }

    /**
     * The active theme's post of each of {@code all}, in order; a site deleted meanwhile is skipped. Run from code not
     * bound to a site.
     */
    public void seedSites(List<SiteId> all) {
        Objects.requireNonNull(all, "all");
        for (SiteId site : all) {
            seedActive(site);
        }
    }

    /** The post of the site's active theme; a site that no longer exists is skipped. */
    private void seedActive(SiteId site) {
        String[] active = {"(unknown)"};
        try {
            scope.run(
                    site,
                    () -> system.run(() -> {
                        if (directory.find(site).isEmpty()) {
                            LOG.debugf("site %d is gone: no user global styles post seeded", site.value());
                            return;
                        }
                        String stylesheet = sources.activeStylesheet();
                        active[0] = stylesheet;
                        posts.seed(stylesheet, compatibleWith(stylesheet));
                    }));
        } catch (RuntimeException e) {
            LOG.warnf(e, "the user global styles post of %s on site %d was not seeded", active[0], site.value());
        }
    }

    /**
     * Seeds the post of {@code stylesheet} on {@code site} when it names an installed theme, as the system in a site
     * scope of its own. Run from code not bound to the site; a failure is logged and never thrown.
     */
    public void seedInstalled(SiteId site, String stylesheet) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(stylesheet, "stylesheet");
        try {
            scope.run(
                    site,
                    () -> system.run(() -> {
                        Map<String, Optional<String>> installed = sources.installed();
                        if (installed.containsKey(stylesheet)
                                && directory.find(site).isPresent()) {
                            posts.seed(stylesheet, installed.get(stylesheet));
                        }
                    }));
        } catch (RuntimeException e) {
            LOG.warnf(e, "the user global styles post of %s on site %d was not seeded", stylesheet, site.value());
        }
    }

    private Optional<String> compatibleWith(String stylesheet) {
        return sources.installed().getOrDefault(stylesheet, Optional.empty());
    }
}
