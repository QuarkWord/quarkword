package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The render case the next front-end request renders: its markup, its mode and the option values it reads instead of
 * the stored ones. The test sets it before it sends the case's request and clears it after the answer; the request's
 * renderer ({@link ParityFrontRenderer}) and the option reads ({@link CaseOptionsSiteContext}) read it.
 */
@ApplicationScoped
public class RenderCaseState {

    /** One case: the markup rendered after the main query ran, {@code do_blocks} or {@code the_content}. */
    public record Active(String markup, String mode, Map<String, JsonNode> options) {

        public Active {
            options = Map.copyOf(options);
        }
    }

    private final AtomicReference<Optional<Active>> active = new AtomicReference<>(Optional.empty());

    /** The case being rendered; empty between cases. */
    public Optional<Active> active() {
        return active.get();
    }

    public void begin(Active value) {
        active.set(Optional.of(value));
    }

    public void end() {
        active.set(Optional.empty());
    }
}
