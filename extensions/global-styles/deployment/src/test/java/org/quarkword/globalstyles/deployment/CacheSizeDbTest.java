package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.lib.wpthemejson.UserContent;

/**
 * The cache is bounded by what its entries hold: sites without styles of their own share their theme's resolution and
 * weigh little more than their post, while a site with styles of its own weighs its merged document, so the cache keeps
 * many of the first and few of the second within its byte bound.
 */
class CacheSizeDbTest {

    /** The byte bound of this application: a few merged documents of the test theme. */
    static final long MAX_BYTES = 1024 * 1024;

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(CacheSizeDbTest.class)
            .overrideConfigKey("quarkword.global-styles.cache.max-bytes", "1M");

    static final String A = "qwgs-db-a";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private SiteId seededSite() {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", UserContent.SEEDED_CONTENT);
        return site;
    }

    private SiteId siteWithStyles(int i) {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(
                dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-" + i, "#141414"));
        return site;
    }

    @Test
    void sitesWithoutStylesOfTheirOwnShareTheirThemesResolution() throws Exception {
        SiteId withoutPost = TestData.site(dataSource, A);
        SiteId seeded = seededSite();
        SiteId withStyles = siteWithStyles(0);

        ResolvedStyles first = Styles.current(withoutPost);
        ResolvedStyles second = Styles.current(seeded);
        ResolvedStyles third = Styles.current(withStyles);
        assertThat(second.merged()).isSameAs(first.merged());
        assertThat(third.merged()).isNotSameAs(first.merged());
        // each keeps its own post
        assertThat(first.userPostId()).isEmpty();
        assertThat(second.userPostId()).isPresent();
        assertThat(third.userPostId()).isPresent().isNotEqualTo(second.userPostId());
        // and the answers are the site's own resolution's (printed: a shared document may hold a number as another
        // Java type)
        assertThat(second.merged().rawData().toString())
                .isEqualTo(Styles.fresh(seeded, true).merged().rawData().toString());
        assertThat(third.merged().rawData().toString())
                .isEqualTo(Styles.fresh(withStyles, true).merged().rawData().toString());
        assertThat(third.settings().at("/color/palette/custom/0/slug").asText()).isEqualTo("qwdb-0");
    }

    @Test
    void frontStylesCountTowardTheEntrysWeight() throws Exception {
        GlobalStylesResolver resolver = bean(GlobalStylesResolver.class);
        SiteId site = siteWithStyles(1000);
        ResolvedStyles styles = Styles.current(site);
        long held = resolver.cachedWeight(site);
        assertThat(held).isGreaterThan(0);

        FrontStyles front = styles.front("http://a.example");
        long text = front.allItems().stream().mapToLong(String::length).sum();
        long one = resolver.cachedWeight(site) - held;
        // the items at two bytes a character, with the block names and notices besides
        assertThat(one)
                .isBetween(
                        GlobalStylesResolver.FRONT_HEAP_BYTES_PER_CHARACTER * text,
                        GlobalStylesResolver.FRONT_HEAP_BYTES_PER_CHARACTER
                                * (text + 200L * front.allItems().size()));
        assertThat(styles.front("http://a.example")).isSameAs(front);
        assertThat(resolver.cachedWeight(site)).isEqualTo(held + one);
        for (String address : List.of("http://b.example", "http://c.example", "http://d.example", "http://e.example")) {
            styles.front(address);
        }
        // four addresses at most are kept
        assertThat(resolver.cachedWeight(site)).isEqualTo(held + 4 * one);
        // the styles a change drops take their front styles with them
        resolver.drop(site);
        assertThat(resolver.cachedWeight(site)).isZero();
        assertThat(Styles.current(site).front("http://a.example")).isNotSameAs(front);
    }

    @Test
    void theCacheHoldsAtMostItsBytes() throws Exception {
        GlobalStylesResolver resolver = bean(GlobalStylesResolver.class);
        SiteId sample = siteWithStyles(-1);
        long weight = GlobalStylesResolver.HEAP_BYTES_PER_CHARACTER
                * (Styles.current(sample).merged().rawData().toString().length()
                        + Styles.palette("qwdb--1", "#141414").length());
        assertThat(weight).isGreaterThan(MAX_BYTES / 20).isLessThan(MAX_BYTES / 2);

        // sites with styles of their own: only as many as their merged documents fit
        int count = (int) (MAX_BYTES / weight) + 3;
        List<SiteId> withStyles = new ArrayList<>(List.of(sample));
        for (int i = 0; i < count; i++) {
            SiteId site = siteWithStyles(i);
            withStyles.add(site);
            assertThat(Styles.settings(site).at("/color/palette/custom/0/slug").asText())
                    .isEqualTo("qwdb-" + i);
            assertThat(resolver.cachedWeight()).isLessThanOrEqualTo(MAX_BYTES);
        }
        assertThat(withStyles.stream().filter(resolver::cached).count()).isLessThanOrEqualTo(MAX_BYTES / weight);

        // sites without styles of their own: many times as many stay
        withStyles.forEach(resolver::drop);
        List<SiteId> seeded = new ArrayList<>();
        for (int i = 0; i < 4 * count; i++) {
            SiteId site = seededSite();
            seeded.add(site);
            Styles.settings(site);
        }
        assertThat(resolver.cachedWeight()).isLessThanOrEqualTo(MAX_BYTES);
        assertThat(seeded).allMatch(resolver::cached);
    }
}
