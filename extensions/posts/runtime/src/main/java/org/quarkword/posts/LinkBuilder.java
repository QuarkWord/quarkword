package org.quarkword.posts;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;

/**
 * Front-end links of the current site, as WordPress's link template builds them. The posts module's default bean
 * writes plain links ({@code home/?p=7}) from the site's {@code home} and {@code siteurl} options; the front module
 * replaces it with one that follows the site's permalink structure. Every link is absolute and none ends with a
 * trailing slash unless the structure asks for one.
 */
public interface LinkBuilder {

    /** The home URL without trailing slash ({@code home_url()}). */
    String home();

    /** The application root without trailing slash ({@code site_url()}). */
    String siteUrl();

    /** {@code admin_url(path)}: the admin root followed by {@code path} without its leading slashes. */
    String admin(String path);

    /** The REST URL of {@code route} ({@code rest_url(route)}); an empty route or {@code /} is the index. */
    String rest(String route);

    /**
     * The permalink of {@code post} ({@code get_permalink}, {@code get_page_link}, {@code get_attachment_link} or
     * {@code get_post_permalink} by its type), plain when the post's status asks for a plain link.
     */
    String post(PostSnapshot post);

    /**
     * The link to content page {@code page} of {@code post}, as WordPress's page links write it without preview
     * arguments: the permalink for page 1 (or below); otherwise {@code add_query_arg("page", page)} on the permalink
     * when the permalink structure is empty or the post is a draft or pending; {@code
     * trailingslashit(permalink)} followed by the pagination base, {@code /} and the page, with the structure's
     * trailing-slash rule, for the static front page; else {@code trailingslashit(permalink)} followed by the page,
     * with that rule.
     */
    String postPage(PostSnapshot post, int page);

    /**
     * The sample permalink of {@code post} (the {@code leavename} form): {@code %postname%} or {@code %pagename%}
     * stays literal in a pretty link, for the editor's permalink template.
     */
    String postSample(PostSnapshot post);

    /** The link of the term {@code term} with {@code slug} in {@code taxonomy} ({@code get_term_link}). */
    String term(String taxonomy, TermId term, String slug);

    /** The archive of {@code author}'s posts ({@code get_author_posts_url}). */
    String author(UserId author);

    /**
     * Reads at once what the links of {@code posts} read of each (under a pretty structure, a post's categories or its
     * author), as WordPress's caches hold them for a list; the links then read nothing more of them. Optional: a link
     * builder that reads nothing per link does nothing.
     */
    default void primePosts(Collection<PostSnapshot> posts) {}

    /**
     * Reads at once the terms {@code terms} of {@code taxonomy} whose links a list writes ({@link #term}), as
     * WordPress's term cache holds them; their links then read nothing more. Optional, as {@link #primePosts}.
     */
    default void primeTerms(String taxonomy, Collection<TermId> terms) {}

    /**
     * Reads at once the users {@code authors} whose archive links a list writes ({@link #author}); their links then
     * read nothing more. Optional, as {@link #primePosts}.
     */
    default void primeAuthors(Collection<UserId> authors) {}

    /** The archive of post type {@code type} ({@code get_post_type_archive_link}); empty when it has none. */
    Optional<String> postTypeArchive(String type);

    /** The archive of post format {@code format} ({@code get_post_format_link}): {@code aside}, {@code gallery}… */
    String postFormat(String format);

    /**
     * The year, month or day archive ({@code get_year_link}, {@code get_month_link}, {@code get_day_link}): the year
     * written as given (never padded: {@code ?m=25}, {@code /999/}), the month and day with two digits at least. A
     * part of 0 is today's, in the site's time, as WordPress fills an empty one ({@link DateParts#filled}).
     */
    String date(int year, OptionalInt month, OptionalInt day);

    /** The parts of a date archive link. */
    record DateParts(int year, OptionalInt month, OptionalInt day) {

        public DateParts {
            Objects.requireNonNull(month, "month");
            Objects.requireNonNull(day, "day");
        }

        /**
         * The parts WordPress's {@code get_year_link}, {@code get_month_link} and {@code get_day_link} write: a year,
         * month or day of 0 is {@code today}'s ({@code current_time}); any other value, negative ones included, as
         * given.
         */
        public static DateParts filled(int year, OptionalInt month, OptionalInt day, LocalDate today) {
            Objects.requireNonNull(today, "today");
            return new DateParts(
                    year == 0 ? today.getYear() : year,
                    month.isPresent() && month.getAsInt() == 0 ? OptionalInt.of(today.getMonthValue()) : month,
                    day.isPresent() && day.getAsInt() == 0 ? OptionalInt.of(today.getDayOfMonth()) : day);
        }
    }

    /** The search page for {@code query} ({@code get_search_link}). */
    String search(String query);
}
