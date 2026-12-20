package org.quarkword.restwp.runtime;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** REST API settings read when the application starts. */
@ConfigMapping(prefix = "quarkword.rest-wp-v2")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface RestWpConfig {

    /** The base path of the REST API under each site's path, as WordPress's {@code rest_get_url_prefix} is. */
    @WithDefault("/wp-json")
    String path();

    /** Cross-origin requests. */
    Cors cors();

    /** What the editor route tells the block editor about the editing session. */
    Editor editor();

    /**
     * How long an upload from a URL ({@code POST /wp/v2/media} with {@code url}) may take to fetch the file, redirects
     * and body included; WordPress allows 300 seconds. The outbound module's idle timeout still bounds the wait
     * between two reads.
     */
    @WithDefault("300s")
    Duration mediaUrlTimeout();

    /** Which other origins may call the REST API from a browser. */
    interface Cors {

        /**
         * The origins answered with {@code Access-Control-Allow-Origin}; none by default, so no response carries that
         * header.
         */
        Optional<List<String>> origins();
    }

    /** The editing session's settings, served with the block editor's settings object. */
    interface Editor {

        /** Seconds between the editor's autosaves to the server (WordPress's {@code AUTOSAVE_INTERVAL}). */
        @WithDefault("60")
        int autosaveInterval();

        /** Seconds between the editor's autosaves to the browser's storage. */
        @WithDefault("15")
        int localAutosaveInterval();

        /**
         * The admin shell's URL, where WordPress's {@code wp-admin/} is: the editor's dashboard link and the base of
         * the link to a newer autosave's revision screen. When unset, the site's home followed by the admin path, as
         * WordPress's {@code admin_url('/')}: {@code quarkword.admin.path} (the admin module's setting, read when a
         * module declares it) without its leading slash, else {@code wp-admin/}. A value without a trailing slash gets
         * one.
         */
        Optional<String> dashboardUrl();
    }
}
