package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocksrender.runtime.supports.Supports;
import org.quarkword.core.OptionChanged;
import org.quarkword.core.OptionStore;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.runtime.OptionWrites;

/**
 * WordPress's {@code wp_update_https_migration_required}: when a site's existing {@code home} option changes to the
 * {@code https://} form of its old value (trailing slashes and backslashes aside), {@code https_migration_required}
 * is set, which opens the insecure-URL replacement of {@link InsecureHomeUrl}; any other change of {@code home}
 * deletes it. A site whose {@code fresh_site} option is truthy gets {@code false} instead (written only over an
 * existing value); QuarkWord keeps no {@code fresh_site}, so a site's move to HTTPS always sets the flag. Adding or
 * deleting {@code home} changes nothing. The write joins the transaction that changed {@code home}.
 */
@ApplicationScoped
public class HttpsMigration {

    private final OptionStore options;
    private final OptionWrites writes;

    @Inject
    public HttpsMigration(OptionStore options, OptionWrites writes) {
        this.options = Objects.requireNonNull(options, "options");
        this.writes = Objects.requireNonNull(writes, "writes");
    }

    void onOptionChanged(@Observes OptionChanged event) {
        if (!event.name().equals("home")) {
            return;
        }
        JsonNode before = event.before();
        JsonNode after = event.after();
        if (!before.isTextual() || !after.isTextual()) {
            return;
        }
        SiteId site = event.site();
        if (!required(before.textValue(), after.textValue())) {
            writes.delete(site, InsecureHomeUrl.MIGRATION_REQUIRED);
            return;
        }
        boolean fresh = options.find(site, "fresh_site").map(Supports::truthy).orElse(false);
        if (!fresh) {
            writes.set(site, InsecureHomeUrl.MIGRATION_REQUIRED, BooleanNode.TRUE, null);
        } else if (options.find(site, InsecureHomeUrl.MIGRATION_REQUIRED).isPresent()) {
            writes.set(site, InsecureHomeUrl.MIGRATION_REQUIRED, BooleanNode.FALSE, null);
        }
    }

    /**
     * Whether the move from {@code oldHome} to {@code newHome} is a move to HTTPS: with every trailing {@code /} and
     * {@code \} removed from both, the new value with each {@code https://} written {@code http://} (case-sensitive)
     * equals the old one.
     */
    static boolean required(String oldHome, String newHome) {
        return untrailed(newHome).replace("https://", "http://").equals(untrailed(oldHome));
    }

    private static String untrailed(String url) {
        int end = url.length();
        while (end > 0 && (url.charAt(end - 1) == '/' || url.charAt(end - 1) == '\\')) {
            end--;
        }
        return url.substring(0, end);
    }
}
