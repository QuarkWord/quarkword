package org.quarkword.front.runtime;

import jakarta.enterprise.context.RequestScoped;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.front.FrontRequest;

/**
 * The front-end page the current request is rendering, as the page resource left it before calling the renderer: the
 * request as it arrived, its resolution, and what the password form's invalid notice reads (the raw referrer and
 * whether the post-password cookie came). Empty outside a front-end page (a REST request, a job). It names no type of
 * an optional module, so the page resource fills it whatever the application holds.
 */
@RequestScoped
public class CurrentPage {

    /** A rendered page's facts. */
    public record Page(
            FrontRoute.Entry entry, FrontRequest request, Optional<String> rawReferer, boolean passCookieSent) {

        public Page {
            Objects.requireNonNull(entry, "entry");
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(rawReferer, "rawReferer");
        }
    }

    private Optional<Page> page = Optional.empty();

    /** The page being rendered; empty outside a front-end page. */
    public Optional<Page> page() {
        return page;
    }

    /** Notes the page about to be rendered. */
    void set(Page value) {
        page = Optional.of(Objects.requireNonNull(value, "value"));
    }
}
