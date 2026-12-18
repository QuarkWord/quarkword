package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocksrender.BlockBindingSource;

/**
 * The registered block bindings sources by name, WordPress's {@code WP_Block_Bindings_Registry}: every
 * {@link BlockBindingSource} bean, checked when the application starts. Where WordPress's registry refuses a source
 * with a notice and keeps going, a source bean with a name that is not {@code namespace/name} in lower-case ASCII
 * letters, digits and hyphens, with a blank label or no context list, or with a name another bean has, stops the
 * start-up with a message naming the beans: it is a deployment error, never author content. Internal to the module.
 */
@Startup
@ApplicationScoped
public class BindingSources {

    private final Map<String, Registered> byName;

    @Inject
    BindingSources(@All List<InstanceHandle<BlockBindingSource>> sources) {
        List<Named> named = new ArrayList<>(sources.size());
        for (InstanceHandle<BlockBindingSource> handle : sources) {
            named.add(new Named(handle.get(), handle.getBean().getBeanClass().getName()));
        }
        this.byName = check(named);
    }

    private BindingSources(Map<String, Registered> byName) {
        this.byName = byName;
    }

    /** No source: every binding keeps its saved value. */
    static BindingSources none() {
        return new BindingSources(Map.of());
    }

    /**
     * {@code sources}, checked as at start-up, each named by its class.
     *
     * @throws IllegalStateException for a bad name or label, or a name given twice
     */
    static BindingSources of(List<? extends BlockBindingSource> sources) {
        List<Named> named = new ArrayList<>(sources.size());
        for (BlockBindingSource source : sources) {
            named.add(new Named(source, source.getClass().getName()));
        }
        return new BindingSources(check(named));
    }

    /**
     * A registered source with the context keys it gave at start-up, copied then: a source's {@code usesContext()} is
     * read once, so a later answer can neither change the keys nor fail a render.
     */
    record Registered(BlockBindingSource source, List<String> usesContext) {}

    /** The source registered under exactly {@code name}; names are case-sensitive. */
    Optional<Registered> find(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(byName.get(name));
    }

    /** Whether no source is registered. */
    boolean isEmpty() {
        return byName.isEmpty();
    }

    private record Named(BlockBindingSource source, String beanClass) {}

    private static Map<String, Registered> check(List<Named> sources) {
        Map<String, Registered> byName = new LinkedHashMap<>();
        Map<String, String> classes = new LinkedHashMap<>();
        for (Named named : sources) {
            BlockBindingSource source = named.source();
            String name = source.name();
            if (!validName(name)) {
                throw new IllegalStateException("QuarkWord: the block bindings source " + named.beanClass()
                        + " has the name " + quoted(name) + ": a source name is namespace/name in lower-case"
                        + " letters, digits and hyphens, such as my-plugin/my-source");
            }
            if (blank(source.label())) {
                throw new IllegalStateException(
                        "QuarkWord: the block bindings source " + named.beanClass() + " (" + name + ") has no label");
            }
            List<String> usesContext;
            try {
                usesContext = source.usesContext();
            } catch (Exception failed) {
                // a checked one too, from a source written without them
                throw new IllegalStateException(
                        "QuarkWord: the block bindings source " + named.beanClass() + " (" + name
                                + ") failed to give its list of context keys",
                        failed);
            }
            if (!keysList(usesContext)) {
                throw new IllegalStateException("QuarkWord: the block bindings source " + named.beanClass() + " ("
                        + name + ") has no list of context keys, or a null key in it");
            }
            String other = classes.putIfAbsent(name, named.beanClass());
            if (other != null) {
                throw new IllegalStateException("QuarkWord: the block bindings source name " + name
                        + " is given by more than one bean: " + other + " and " + named.beanClass());
            }
            byName.put(name, new Registered(source, List.copyOf(usesContext)));
        }
        return Map.copyOf(byName);
    }

    /** Whether {@code keys} is a list without a null key (an immutable list cannot be asked for null). */
    private static boolean keysList(List<String> keys) {
        if (keys == null) {
            return false;
        }
        for (String key : keys) {
            if (key == null) {
                return false;
            }
        }
        return true;
    }

    /** {@code [a-z0-9-]+/[a-z0-9-]+}, as WordPress's registry requires. */
    static boolean validName(String name) {
        if (name == null) {
            return false;
        }
        int slash = name.indexOf('/');
        if (slash <= 0 || slash == name.length() - 1) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (i == slash) {
                continue;
            }
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                return false;
            }
        }
        return true;
    }

    private static boolean blank(String text) {
        if (text == null) {
            return true;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r' && c != '\f' && c != 0x0B) {
                return false;
            }
        }
        return true;
    }

    private static String quoted(String name) {
        return name == null ? "null" : "\"" + name + "\"";
    }
}
