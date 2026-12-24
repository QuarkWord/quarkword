package org.quarkword.theme.runtime.qute;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.quarkword.theme.qute.ThemeQuteApi;

/**
 * The Qute API's roots for one page, as a theme file of one kind sees them: a document shell, a template or a
 * pattern may print only the roots {@link ThemeQuteApi} gives its kind; any other name fails the render. Each root's
 * value is computed the first time a file of the page prints it and kept for that page only, so a value printed twice
 * is computed once ({@code body} renders the page's template once, however often the shell prints it). The views of
 * one page ({@link #as}) share their values. Never kept beyond the page; not for use by more than one thread.
 */
public final class QutePage {

    /** The kinds of theme file and the roots each may print. */
    public enum Kind {
        /** The document shell, {@code qute/document.html}. */
        SHELL(ThemeQuteApi.SHELL_ROOTS),
        /** A template of the page. */
        TEMPLATE(ThemeQuteApi.TEMPLATE_ROOTS),
        /** A pattern written in Qute. */
        PATTERN(ThemeQuteApi.PATTERN_ROOTS);

        private final Set<String> roots;

        Kind(Set<String> roots) {
            this.roots = roots;
        }

        /** The roots this kind of file may print. */
        public Set<String> roots() {
            return roots;
        }
    }

    /** The roots' values of one page, shared by its views. */
    private static final class Values {
        private final Map<String, Supplier<?>> suppliers;
        private final Map<String, Object> computed = new HashMap<>();

        Values(Map<String, Supplier<?>> suppliers) {
            this.suppliers = suppliers;
        }
    }

    private final Kind kind;
    private final Values values;

    private QutePage(Kind kind, Values values) {
        this.kind = kind;
        this.values = values;
    }

    /** A page builder: the roots' values, each given as a supplier called at most once. */
    public static Builder builder() {
        return new Builder();
    }

    /** The kind of file this view serves. */
    public Kind kind() {
        return kind;
    }

    /** This page as a file of {@code other} kind sees it: the same values, that kind's roots. */
    public QutePage as(Kind other) {
        return other == kind ? this : new QutePage(Objects.requireNonNull(other, "kind"), values);
    }

    /** Whether a file of this view's kind may print {@code name} and the page has a value for it. */
    public boolean has(String name) {
        return name != null && kind.roots().contains(name) && values.suppliers.containsKey(name);
    }

    /** The value of the root {@code name}, computed the first time it is asked for; empty when it is not reachable. */
    public Optional<Object> root(String name) {
        if (!has(name)) {
            return Optional.empty();
        }
        Object value = values.computed.get(name);
        if (value == null && !values.computed.containsKey(name)) {
            value = values.suppliers.get(name).get();
            values.computed.put(name, value);
        }
        return Optional.ofNullable(value);
    }

    /** Whether the root {@code name} has been computed for the page. */
    public boolean computed(String name) {
        return values.computed.containsKey(name);
    }

    /** Nothing a theme can read: the page is printed through its roots only. */
    @Override
    public String toString() {
        return "";
    }

    /** Collects the roots of a page. */
    public static final class Builder {
        private final Map<String, Supplier<?>> suppliers = new LinkedHashMap<>();

        private Builder() {}

        /** The root {@code name}, whose value {@code value} computes when the page first prints it. */
        public Builder root(String name, Supplier<?> value) {
            suppliers.put(Objects.requireNonNull(name, "name"), Objects.requireNonNull(value, "value"));
            return this;
        }

        /** The page, as a file of {@code kind} sees it. */
        public QutePage build(Kind kind) {
            return new QutePage(Objects.requireNonNull(kind, "kind"), new Values(new LinkedHashMap<>(suppliers)));
        }
    }
}
