package org.quarkword.front.runtime;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.front.FrontUrls;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.LinkBuilder.DateParts;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.Taxonomies;

/**
 * The posts module's links when the front module is present: the permalink structure's links in place of the plain
 * default. A term that no longer exists and an author without profile get the links WordPress gives them (the plain
 * term form, an empty author segment). The terms and profiles the links read are kept for the request ({@link
 * DefaultPermalinks}), and a list primes them at once.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FrontLinkBuilder implements LinkBuilder {

    @Inject
    FrontUrls urls;

    @Inject
    DefaultPermalinks permalinks;

    @Inject
    Taxonomies taxonomies;

    @Inject
    SiteContext site;

    @Inject
    QuarkWordClock clock;

    @Override
    public String home() {
        return urls.home();
    }

    @Override
    public String siteUrl() {
        return urls.siteUrl();
    }

    @Override
    public String admin(String path) {
        return urls.admin(path);
    }

    @Override
    public String rest(String route) {
        return urls.rest(route);
    }

    @Override
    public String post(PostSnapshot post) {
        return permalinks.post(post);
    }

    @Override
    public String postPage(PostSnapshot post, int page) {
        return permalinks.postPage(post, page);
    }

    @Override
    public String postSample(PostSnapshot post) {
        return permalinks.postSample(post);
    }

    @Override
    public String term(String taxonomy, TermId term, String slug) {
        if (taxonomies.registered(taxonomy)) {
            Optional<String> link = permalinks.foundTerm(taxonomy, term).map(found -> permalinks.term(taxonomy, found));
            if (link.isPresent()) {
                return link.get();
            }
        }
        return permalinks.plainTerm(taxonomy, term.value(), slug);
    }

    @Override
    public String author(UserId author) {
        return permalinks.author(
                author.value(),
                permalinks.profile(author).map(profile -> profile.nicename()).orElse(""));
    }

    @Override
    public void primePosts(Collection<PostSnapshot> posts) {
        permalinks.primePosts(posts);
    }

    @Override
    public void primeTerms(String taxonomy, Collection<TermId> terms) {
        if (taxonomies.registered(taxonomy)) {
            permalinks.primeTerms(taxonomy, terms);
        }
    }

    @Override
    public void primeAuthors(Collection<UserId> authors) {
        permalinks.primeAuthors(authors);
    }

    @Override
    public Optional<String> postTypeArchive(String type) {
        return permalinks.postTypeArchive(type);
    }

    @Override
    public String postFormat(String format) {
        return permalinks.postFormat(format);
    }

    @Override
    public String date(int year, OptionalInt month, OptionalInt day) {
        DateParts parts = DateParts.filled(year, month, day, LocalDate.ofInstant(clock.now(), site.zone()));
        if (parts.month().isEmpty()) {
            return permalinks.year(parts.year());
        }
        return parts.day().isEmpty()
                ? permalinks.month(parts.year(), parts.month().getAsInt())
                : permalinks.day(
                        parts.year(), parts.month().getAsInt(), parts.day().getAsInt());
    }

    @Override
    public String search(String query) {
        return permalinks.search(query);
    }
}
