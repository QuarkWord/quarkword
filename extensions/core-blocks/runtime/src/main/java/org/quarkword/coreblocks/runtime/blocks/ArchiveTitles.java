package org.quarkword.coreblocks.runtime.blocks;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.UserId;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * WordPress's {@code get_the_archive_title()} for the request's main query: a prefix and the title, written
 * {@code <prefix> <span><title></span>}, or the bare title when the prefix is empty or not wanted.
 *
 * <p>The first of these that the main query is decides both:
 *
 * <ul>
 *   <li>a category or a tag: {@code Category:} or {@code Tag:}, and the queried term's name texturized, then with its
 *       tags stripped (PHP's {@code strip_tags}, which keeps the text inside them); a name that is then {@code ""} or
 *       {@code "0"} leaves the title empty;
 *   <li>an author: {@code Author:} and the display name, as stored, of WordPress's current author: the author of the
 *       post the post data last set up (a loop item's, which stays after the loop, a reset's, a numbers block's),
 *       else the queried user ({@code ""} without one);
 *   <li>a year, a month or a day: {@code Year:}, {@code Month:} or {@code Day:}, and the global post's local date as
 *       {@code Y}, {@code F Y} or {@code F j, Y} ({@code ""} without a global post);
 *   <li>a post format: no prefix, and the format's plural title ({@code Asides}, {@code Galleries}, …);
 *   <li>a post type archive: {@code Archives:} and the type's {@code name} label, as registered;
 *   <li>another taxonomy: the taxonomy's {@code singular_name} label and a colon, and the term's name as stored
 *       ({@code ""} for a name of {@code "0"});
 *   <li>anything else (an hour, a week without a year): no prefix and {@code Archives}.
 * </ul>
 *
 * Every read goes through the viewer: a term or user the read refuses gives an empty title.
 */
final class ArchiveTitles {

    /** The titles of the post format archives, by the format's term slug. */
    private static final Map<String, String> FORMATS = Map.of(
            "post-format-aside", "Asides",
            "post-format-gallery", "Galleries",
            "post-format-image", "Images",
            "post-format-video", "Videos",
            "post-format-quote", "Quotes",
            "post-format-link", "Links",
            "post-format-status", "Statuses",
            "post-format-audio", "Audio",
            "post-format-chat", "Chats");

    private ArchiveTitles() {}

    /**
     * What the titles read: terms, taxonomies, users, post types, the site's zone for dates, and the chains that filter
     * a term's name.
     */
    record Reads(
            Terms terms,
            Taxonomies taxonomies,
            UserProfiles users,
            PostTypes types,
            SiteZone zone,
            RenderChains chains) {}

    /**
     * {@code get_the_archive_title()} with its prefix when {@code prefix} is set, else the bare title;
     * {@code ""} when there is no main query.
     */
    static String title(RenderScope scope, boolean prefix, Reads reads) {
        Optional<MainQuery> main = scope.mainQuery();
        if (main.isEmpty()) {
            return "";
        }
        MainQuery query = main.get();
        String[] parts = parts(scope, query, reads);
        String label = prefix ? parts[0] : "";
        return label.isEmpty() ? parts[1] : label + " <span>" + parts[1] + "</span>";
    }

    /** The prefix and the title. */
    private static String[] parts(RenderScope scope, MainQuery query, Reads reads) {
        if (query.is("is_category")) {
            return new String[] {"Category:", filteredName(term(query, reads), "category", reads)};
        }
        if (query.is("is_tag")) {
            return new String[] {"Tag:", filteredName(term(query, reads), "post_tag", reads)};
        }
        if (query.is("is_author")) {
            return new String[] {"Author:", author(scope, query, reads)};
        }
        if (query.is("is_year")) {
            return new String[] {"Year:", date(scope, "Y", reads)};
        }
        if (query.is("is_month")) {
            return new String[] {"Month:", date(scope, "F Y", reads)};
        }
        if (query.is("is_day")) {
            return new String[] {"Day:", date(scope, "F j, Y", reads)};
        }
        Optional<Queried> queried = query.queried();
        if (query.is("is_tax")
                && queried.orElse(null) instanceof Queried.Term term
                && term.taxonomy().equals("post_format")) {
            String format = term(query, reads).map(TermSnapshot::slug).orElse("");
            return new String[] {"", FORMATS.getOrDefault(format, "Archives")};
        }
        if (query.is("is_post_type_archive")) {
            String type = queried.orElse(null) instanceof Queried.PostType postType
                    ? postType.postType()
                    : query.queryVar("post_type").orElse("");
            String name = reads.types()
                    .find(type)
                    .map(definition -> definition.labels().getOrDefault("name", ""))
                    .orElse("");
            return new String[] {"Archives:", name};
        }
        if (query.is("is_tax") && queried.orElse(null) instanceof Queried.Term term) {
            String singular = reads.taxonomies()
                    .find(term.taxonomy())
                    .map(TaxonomyDefinition::labels)
                    .map(labels -> labels.getOrDefault("singular_name", ""))
                    .orElse("");
            return new String[] {singular + ":", termTitle(term(query, reads).map(TermSnapshot::name))};
        }
        return new String[] {"", "Archives"};
    }

    /** The queried term, as the viewer may read it. */
    private static Optional<TermSnapshot> term(MainQuery query, Reads reads) {
        if (!(query.queried().orElse(null) instanceof Queried.Term term)) {
            return Optional.empty();
        }
        try {
            return reads.terms().find(term.term(), term.taxonomy());
        } catch (UnauthorizedException | ForbiddenException | TermException refused) {
            return Optional.empty();
        }
    }

    /** A category's or tag's name through the single term title filters: texturized, then its tags stripped. */
    private static String filteredName(Optional<TermSnapshot> term, String taxonomy, Reads reads) {
        return termTitle(term.map(found -> reads.chains().termTitle(found.name(), taxonomy)));
    }

    /** {@code single_term_title}: the filtered name, or {@code ""} when it is empty as PHP reads it ({@code "0"}). */
    private static String termTitle(Optional<String> name) {
        return name.filter(text -> !text.isEmpty() && !text.equals("0")).orElse("");
    }

    /**
     * The display name of WordPress's current author ({@code $authordata}): the author of the post the post data last
     * set up ({@link RenderScope#postDataPost()}: a loop item's, a reset's or a numbers block's), else, before any, the
     * user the main query queries.
     */
    private static String author(RenderScope scope, MainQuery query, Reads reads) {
        Optional<UserId> user;
        if (scope.postDataPost().isPresent()) {
            user = scope.post(scope.postDataPost().get().id()).flatMap(PostSnapshot::author);
        } else {
            user = query.queried().orElse(null) instanceof Queried.Author author
                    ? Optional.of(author.user())
                    : Optional.empty();
        }
        return user.flatMap(id -> LoopCaches.of(scope)
                        .author(id)
                        .orElseGet(() -> reads.users().find(id)))
                .map(UserProfile::displayName)
                .orElse("");
    }

    /** {@code get_the_date(format)} of the global post: its local date in the site's zone; {@code ""} without one. */
    private static String date(RenderScope scope, String format, Reads reads) {
        return PostReads.globalPost(scope)
                .flatMap(post -> WpDates.mysql2date(
                        format,
                        PostDataBinding.mysqlDate(post.localDate(reads.zone().zone())),
                        true,
                        reads.zone(),
                        DateLocale.enUs()))
                .orElse("");
    }
}
