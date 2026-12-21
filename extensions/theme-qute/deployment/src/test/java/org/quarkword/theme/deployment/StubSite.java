package org.quarkword.theme.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteFeatures;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.SiteNotResolvedException;
import org.quarkword.core.SiteOptions;

/**
 * A site context for tests without the application: the current site and its options are fields a test sets. Without
 * a site, every read of the site or its options throws, as the request's context does.
 */
class StubSite implements SiteContext, SiteOptions {

    private SiteId site;
    private final Map<Long, Map<String, JsonNode>> options = new HashMap<>();
    private int reads;

    /** No current site. */
    static StubSite none() {
        return new StubSite();
    }

    /** Makes {@code id} the current site; 0 for none. */
    StubSite on(long id) {
        site = id == 0 ? null : SiteId.of(id);
        return this;
    }

    /** Sets an option of the current site; a null value removes it. */
    StubSite option(String name, JsonNode value) {
        Map<String, JsonNode> own = options.computeIfAbsent(site.value(), key -> new HashMap<>());
        if (value == null) {
            own.remove(name);
        } else {
            own.put(name, value);
        }
        return this;
    }

    /** How many option reads were made. */
    int reads() {
        return reads;
    }

    @Override
    public boolean isResolved() {
        return site != null;
    }

    @Override
    public SiteId siteId() {
        if (site == null) {
            throw new SiteNotResolvedException("no site");
        }
        return site;
    }

    @Override
    public SiteInfo site() {
        throw new UnsupportedOperationException();
    }

    @Override
    public SiteFeatures features() {
        throw new UnsupportedOperationException();
    }

    @Override
    public SiteOptions options() {
        siteId();
        return this;
    }

    @Override
    public ZoneId zone() {
        return ZoneId.of("UTC");
    }

    @Override
    public Optional<URI> redirect() {
        return Optional.empty();
    }

    @Override
    public Optional<JsonNode> get(String name) {
        reads++;
        JsonNode value = options.getOrDefault(siteId().value(), Map.of()).get(name);
        return value == null ? Optional.empty() : Optional.of(value.deepCopy());
    }

    @Override
    public String string(String name, String fallback) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long number(String name, long fallback) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean flag(String name, boolean fallback) {
        throw new UnsupportedOperationException();
    }
}
