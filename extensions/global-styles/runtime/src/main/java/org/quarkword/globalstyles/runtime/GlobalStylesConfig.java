package org.quarkword.globalstyles.runtime;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.quarkus.runtime.configuration.MemorySize;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.util.OptionalInt;
import java.util.OptionalLong;

/** Global styles settings, read when the application starts. */
@ConfigMapping(prefix = "quarkword.global-styles")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface GlobalStylesConfig {

    /** How the user global styles post is read. */
    UserData userData();

    /** The in-memory cache of resolved styles. */
    Cache cache();

    /** How the user global styles post is read. */
    interface UserData {

        /**
         * Whether the user origin is guarded when it is read: a whole preset item or a style value holding
         * {@code ;}, <code>{</code>, <code>}</code> or {@code </}, a {@code css} value holding {@code </}, a font
         * family's name or a font face's {@code src} holding {@code '}, {@code )}, {@code "} or a backslash, and a
         * font family text or any other face descriptor with an unclosed quote or a backslash are dropped (quoted
         * names such as {@code "Qw Sans", serif} and settings such as {@code "liga" 1} are kept). Theme files are
         * never guarded.
         */
        @WithDefault("true")
        boolean guard();

        /**
         * The most steps a spacing scale may generate, in any origin (theme files and core too): a scale past it is
         * read as absent, with a warning, and the rest of the document is kept. 0 turns the cap off; without a value,
         * the theme.json library's default (2,000,000).
         */
        OptionalLong maxSpacingScaleSteps();

        /**
         * The most items a preset list of the user post may hold: a post past it is read as no user data, with one
         * log line. 0 turns the cap off; without a value, the theme.json library's default (1,000).
         */
        OptionalInt maxPresetsPerList();

        /**
         * The deepest nesting the user post may hold: a post past it is read as no user data, with one log line. 0
         * turns the cap off; without a value, the theme.json library's default (64).
         */
        OptionalInt maxDepth();
    }

    /** The in-memory cache of resolved styles. */
    interface Cache {

        /** How many sites' resolved styles stay in memory. */
        @WithDefault("1000")
        int maxSites();

        /**
         * How much heap the resolved styles in memory may keep together, estimated per entry from the characters it
         * holds (its user post content and, unless the entry shares its theme's resolution, as a site without styles
         * of its own does, its merged document's JSON text) at about 14 bytes per character, as measured. Each entry
         * counts at least this bound divided by {@link #maxSites()}, rounded up, so the number of entries stays within
         * {@link #maxSites()} too. 0 keeps nothing.
         */
        @WithDefault("64M")
        MemorySize maxBytes();
    }
}
