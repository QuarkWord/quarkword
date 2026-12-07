package org.quarkword.importwxr;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.quarkus.runtime.configuration.MemorySize;
import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/** Import settings, read when the application starts. */
@ConfigMapping(prefix = "quarkword.import")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface ImportConfig {

    /**
     * The largest export accepted, uploaded or read from a server path; unset, any size. An upload is also limited by
     * {@code quarkus.http.limits.max-body-size}: a larger export goes through a server path.
     */
    Optional<MemorySize> maxSize();

    /** How many entries a batch handles; each batch is one transaction followed by a checkpoint. */
    @WithDefault("50")
    int batchSize();

    /**
     * Where exports wait while their job runs, relative to the working directory unless absolute. A job resumed after
     * a restart reads its file from here, so set a durable path that survives a restart and that every node running
     * jobs shares.
     */
    @WithDefault("quarkword-import-spool")
    String spoolDirectory();

    /** The directories server paths may name, symbolic links resolved; none listed, server paths are refused. */
    Optional<List<String>> allowedDirectories();

    /** The longest single value (a post's content, a meta value) read from an export, in characters. */
    @WithDefault("33554432")
    int maxValueChars();

    /** How many problems a job keeps; further ones are counted in one final marker. */
    @WithDefault("1000")
    int maxProblems();

    /** How old a running job's heartbeat must be before another worker takes the job over. */
    @WithDefault("5m")
    Duration resumeAfter();

    /** How often an idle worker looks for jobs. */
    @WithDefault("2s")
    Duration pollInterval();

    /**
     * How many authors of an export users are looked up and created for, in file order; the content of any further
     * author goes to the default author.
     */
    @WithDefault("1000")
    int maxAuthors();

    /**
     * How many terms one item may name; further ones are left out and reported. An item's terms are looked up, created
     * and set inside its batch's transaction, and the time that takes grows faster than their number.
     */
    @WithDefault("500")
    int maxItemTerms();

    /**
     * How many authors and term definitions (categories, tags and other terms) an export may list. The first pass
     * keeps them all in memory, so a file that lists more is refused before anything is written.
     */
    @WithDefault("100000")
    int maxDefinitions();

    /** The users CSV that brings password hashes. */
    UsersCsv usersCsv();

    /** Attachment downloads. */
    Fetch fetch();

    interface UsersCsv {

        /** The largest users CSV read; a larger one brings no password. */
        @WithDefault("10M")
        MemorySize maxSize();

        /** The most rows read from a users CSV, its header included; a longer one brings no password. */
        @WithDefault("100000")
        int maxRows();
    }

    interface Fetch {

        /** How long one download may take. */
        @WithDefault("30s")
        Duration timeout();

        /** The largest file downloaded; unset, the media module's upload limit. */
        Optional<MemorySize> maxSize();

        /** How many downloads run at once. */
        @WithDefault("4")
        int parallelism();

        /**
         * Hosts downloads may reach although they resolve to a private or loopback address, as {@code host} or
         * {@code host:port}.
         */
        Optional<List<String>> allowedHosts();

        /**
         * After how many downloads in a row that could not connect to a host, or got no answer from it in time, no
         * further download from that host is tried in the same run of a job; 0 tries every one.
         */
        @WithDefault("5")
        int hostFailureLimit();
    }
}
