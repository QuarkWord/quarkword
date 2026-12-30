package org.quarkword.blocks;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * A block pattern: a name, a title and block markup, and the optional properties WordPress's pattern registry knows.
 * An absent optional is a property the pattern does not set. The list properties keep the keys of WordPress's PHP
 * arrays ({@link HeaderList}). The markup is given as text, or as a supplier asked each time the markup is read (as
 * WordPress produces a theme pattern's markup when its content is read).
 */
public final class BlockPattern {

    private final String name;
    private final String title;
    private final Supplier<String> content;
    private final Optional<String> description;
    private final Optional<Long> viewportWidth;
    private final Optional<Boolean> inserter;
    private final Optional<HeaderList> categories;
    private final Optional<HeaderList> keywords;
    private final Optional<HeaderList> blockTypes;
    private final Optional<HeaderList> postTypes;
    private final Optional<HeaderList> templateTypes;
    private final Optional<String> source;

    private BlockPattern(Builder builder) {
        this.name = builder.name;
        this.title = builder.title;
        this.content = builder.content;
        this.description = builder.description;
        this.viewportWidth = builder.viewportWidth;
        this.inserter = builder.inserter;
        this.categories = builder.categories;
        this.keywords = builder.keywords;
        this.blockTypes = builder.blockTypes;
        this.postTypes = builder.postTypes;
        this.templateTypes = builder.templateTypes;
        this.source = builder.source;
    }

    /** A pattern named {@code name} (as {@code <namespace>/<name>} by convention), with its title and markup. */
    public static Builder builder(String name, String title, String content) {
        Objects.requireNonNull(content, "content");
        return new Builder(name, title, () -> content);
    }

    /**
     * A pattern named {@code name} with its title, whose markup {@code content} gives each time it is read; a null
     * answer reads as no markup.
     */
    public static Builder builder(String name, String title, Supplier<String> content) {
        return new Builder(name, title, content);
    }

    public String name() {
        return name;
    }

    public String title() {
        return title;
    }

    /** The pattern's block markup as registered, or as its supplier gives it now. */
    public String content() {
        String text = content.get();
        return text == null ? "" : text;
    }

    public Optional<String> description() {
        return description;
    }

    /** The width of the inserter's preview: any number PHP's integers hold. */
    public Optional<Long> viewportWidth() {
        return viewportWidth;
    }

    public Optional<Boolean> inserter() {
        return inserter;
    }

    public Optional<HeaderList> categories() {
        return categories;
    }

    public Optional<HeaderList> keywords() {
        return keywords;
    }

    public Optional<HeaderList> blockTypes() {
        return blockTypes;
    }

    public Optional<HeaderList> postTypes() {
        return postTypes;
    }

    public Optional<HeaderList> templateTypes() {
        return templateTypes;
    }

    public Optional<String> source() {
        return source;
    }

    @Override
    public String toString() {
        return "BlockPattern[" + name + "]";
    }

    /** Builds a {@link BlockPattern}. */
    public static final class Builder {

        private final String name;
        private final String title;
        private final Supplier<String> content;
        private Optional<String> description = Optional.empty();
        private Optional<Long> viewportWidth = Optional.empty();
        private Optional<Boolean> inserter = Optional.empty();
        private Optional<HeaderList> categories = Optional.empty();
        private Optional<HeaderList> keywords = Optional.empty();
        private Optional<HeaderList> blockTypes = Optional.empty();
        private Optional<HeaderList> postTypes = Optional.empty();
        private Optional<HeaderList> templateTypes = Optional.empty();
        private Optional<String> source = Optional.empty();

        private Builder(String name, String title, Supplier<String> content) {
            this.name = Objects.requireNonNull(name, "name");
            this.title = Objects.requireNonNull(title, "title");
            this.content = Objects.requireNonNull(content, "content");
        }

        public Builder description(String description) {
            this.description = Optional.of(description);
            return this;
        }

        public Builder viewportWidth(long viewportWidth) {
            this.viewportWidth = Optional.of(viewportWidth);
            return this;
        }

        public Builder inserter(boolean inserter) {
            this.inserter = Optional.of(inserter);
            return this;
        }

        /** The values keyed 0 to n-1. */
        public Builder categories(List<String> categories) {
            return categories(HeaderList.of(categories));
        }

        /** The values with their PHP keys, as a pattern file's header gives them. */
        public Builder categories(HeaderList categories) {
            this.categories = Optional.of(Objects.requireNonNull(categories, "categories"));
            return this;
        }

        /** The values keyed 0 to n-1. */
        public Builder keywords(List<String> keywords) {
            return keywords(HeaderList.of(keywords));
        }

        /** The values with their PHP keys, as a pattern file's header gives them. */
        public Builder keywords(HeaderList keywords) {
            this.keywords = Optional.of(Objects.requireNonNull(keywords, "keywords"));
            return this;
        }

        /** The values keyed 0 to n-1. */
        public Builder blockTypes(List<String> blockTypes) {
            return blockTypes(HeaderList.of(blockTypes));
        }

        /** The values with their PHP keys, as a pattern file's header gives them. */
        public Builder blockTypes(HeaderList blockTypes) {
            this.blockTypes = Optional.of(Objects.requireNonNull(blockTypes, "blockTypes"));
            return this;
        }

        /** The values keyed 0 to n-1. */
        public Builder postTypes(List<String> postTypes) {
            return postTypes(HeaderList.of(postTypes));
        }

        /** The values with their PHP keys, as a pattern file's header gives them. */
        public Builder postTypes(HeaderList postTypes) {
            this.postTypes = Optional.of(Objects.requireNonNull(postTypes, "postTypes"));
            return this;
        }

        /** The values keyed 0 to n-1. */
        public Builder templateTypes(List<String> templateTypes) {
            return templateTypes(HeaderList.of(templateTypes));
        }

        /** The values with their PHP keys, as a pattern file's header gives them. */
        public Builder templateTypes(HeaderList templateTypes) {
            this.templateTypes = Optional.of(Objects.requireNonNull(templateTypes, "templateTypes"));
            return this;
        }

        public Builder source(String source) {
            this.source = Optional.of(source);
            return this;
        }

        public BlockPattern build() {
            return new BlockPattern(this);
        }
    }
}
