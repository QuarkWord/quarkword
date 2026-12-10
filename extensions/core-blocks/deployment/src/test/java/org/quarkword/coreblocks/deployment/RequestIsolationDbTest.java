package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.SiteScope;
import org.quarkword.security.SystemIdentity;

/**
 * Two visitors on two sites at the same moment, each page with two galleries of lightbox images, an accordion of two
 * items and two tabs blocks: every per-request counter, guard and store is the request's own. The two requests render
 * block by block in step (each waits for the other between blocks), so each runs while the other is half done.
 *
 * <p>WordPress draws the gallery, accordion-item and tabs ids from one counter per request, so the page's ids run 1 to
 * 6 in render order (php: {@code wp-block-gallery-1}, {@code wp-block-gallery-2}, {@code accordion-item-3},
 * {@code accordion-item-4}, {@code tabs_5}, {@code tabs_6}), prints the lightbox overlay once in the footer and keeps
 * in the {@code core/image} and {@code core/tabs} states the page's own images and tabs.
 */
class RequestIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            RequestIsolationDbTest.class,
            CoreRenders.class,
            GalleryTest.class,
            LightboxTest.class,
            ImageTest.class,
            AccordionTest.class,
            TabsTest.class,
            Bounded.class,
            Jdbc.class,
            HostileAttributesTest.class,
            ButtonTest.class,
            IconTest.class);

    /** How long a request waits for the other at a step before the test fails. */
    private static final long STEP_SECONDS = 60;

    @Inject
    BlockRendering rendering;

    @Inject
    Media media;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope sites;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** One site's page: its two attachments and the labels of its two tabs blocks. */
    record Page(SiteId site, MediaSnapshot first, MediaSnapshot second, List<String> tabs, List<String> moreTabs) {

        String markup() {
            String images = GalleryTest.image(first.post().id().value(), LightboxTest.ON)
                    + GalleryTest.image(second.post().id().value(), LightboxTest.ON);
            return GalleryTest.gallery("{\"linkTo\":\"none\"}", images)
                    + GalleryTest.gallery("{\"linkTo\":\"none\"}", images)
                    + AccordionTest.accordion(
                            "",
                            AccordionTest.item("Q1", "<p>A1</p>", "", false)
                                    + AccordionTest.item("Q2", "<p>A2</p>", "", false))
                    + TabsTest.tabs("", tabs)
                    + TabsTest.tabs("", moreTabs)
                    + STRAY_PANELS;
        }
    }

    /** Two tab panels outside any tabs block: they count on the request's counter for no tabs id, from 0. */
    static final String STRAY_PANELS = ("<!-- wp:tab-panel --><section class=\"wp-block-tab-panel\">stray</section>"
                    + "<!-- /wp:tab-panel -->")
            .repeat(2);

    @Test
    void twoRequestsOnTwoSitesShareNoIdsStateOrOverlay() throws Exception {
        Page a = page("a", List.of("A one", "A two"), List.of("A three"));
        Page b = page("b", List.of("B one", "B two", "B three"), List.of("B four", "B five"));

        CyclicBarrier step = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        Rendered first;
        Rendered second;
        try {
            Future<Rendered> fa = workers.submit(() -> {
                start.await();
                return renderInStep(a, step);
            });
            Future<Rendered> fb = workers.submit(() -> {
                start.await();
                return renderInStep(b, step);
            });
            start.countDown();
            first = fa.get(5, TimeUnit.MINUTES);
            second = fb.get(5, TimeUnit.MINUTES);
        } finally {
            workers.shutdownNow();
        }

        assertOwnPage(a, b, first);
        assertOwnPage(b, a, second);
        // the two requests leave each step at the same moment, yet neither takes a uniqid value of the other
        assertThat(uniqids(first)).doesNotContainAnyElementsOf(uniqids(second));
        // the same page shape gives the same id sequence on both
        assertThat(ids(first.html())).isEqualTo(ids(second.html()));
    }

    /** {@code page} rendered in a request of its site, waiting for the other request after each top-level block. */
    private Rendered renderInStep(Page page, CyclicBarrier step) throws Exception {
        List<Block> blocks = WpBlocks.parse(page.markup());
        return sites.call(
                page.site(),
                () -> ScopeAccess.run(() -> {
                    RenderScope scope = ScopeAccess.current();
                    StringBuilder html = new StringBuilder();
                    for (Block block : blocks) {
                        html.append(rendering.render(block, OptionalLong.empty()));
                        await(step);
                    }
                    return new Rendered(
                            html.toString(),
                            List.copyOf(scope.assets().styles()),
                            List.copyOf(scope.assets().scriptModules()),
                            new LinkedHashMap<>(scope.interactivity().allState()),
                            new LinkedHashMap<>(scope.interactivity().allConfig()),
                            StyleEngine.stylesheetFromContext(
                                    scope.styleStores(), "block-supports", StylesheetOptions.defaults()),
                            List.copyOf(scope.assets().footerMarkup()));
                }));
    }

    private static void await(CyclicBarrier step) {
        try {
            step.await(STEP_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("the other request did not reach the step", e);
        }
    }

    /** The uniqid values of a render's lightbox state: its images' keys and their galleries' ids. */
    private static Set<String> uniqids(Rendered rendered) {
        Set<String> uniqids = new HashSet<>();
        rendered.interactivityState()
                .get("core/image")
                .get("metadata")
                .properties()
                .forEach(entry -> {
                    uniqids.add(entry.getKey());
                    uniqids.add(entry.getValue().get("galleryId").asText());
                });
        return uniqids;
    }

    private static void assertOwnPage(Page own, Page other, Rendered rendered) {
        String html = rendered.html();
        // one id sequence from 1, in render order
        assertThat(ids(html))
                .containsExactly(
                        "wp-block-gallery-1",
                        "wp-block-gallery-2",
                        "accordion-item-3",
                        "accordion-item-4",
                        "tabs_5",
                        "tabs_6");

        // the lightbox: its own images only, each under an id of its own, and the overlay once
        ObjectNode metadata =
                (ObjectNode) rendered.interactivityState().get("core/image").get("metadata");
        assertThat(metadata.size()).isEqualTo(4);
        metadata.properties()
                .forEach(entry -> assertThat(entry.getValue().get("uploadedSrc").asText())
                        .isIn(own.first().url(), own.second().url()));
        // four image ids and two gallery ids, all different
        assertThat(uniqids(rendered)).hasSize(6);
        assertThat(rendered.footer()).hasSize(1);
        assertThat(rendered.footer().get(0)).contains("wp-lightbox-overlay");

        // the tabs: its own blocks only
        assertThat(rendered.interactivityState().get("core/tabs"))
                .isEqualTo(TabsTest.object(
                        "{\"tabs_5\":" + generated("tabs_5", own.tabs().size()) + ",\"tabs_6\":"
                                + generated("tabs_6", own.moreTabs().size()) + "}"));
        for (String label : own.tabs()) {
            assertThat(html).contains(">" + label + "</button>");
        }
        // each tabs block's panels count from 0 on the request's own counters, and so do the stray panels
        for (int i = 0; i < own.tabs().size(); i++) {
            assertThat(html).contains(" id=\"tabs_5-tab-" + i + "\"");
        }
        assertThat(html).doesNotContain("tabs_5-tab-" + own.tabs().size() + "\"");
        for (int i = 0; i < own.moreTabs().size(); i++) {
            assertThat(html).contains(" id=\"tabs_6-tab-" + i + "\"");
        }
        assertThat(html).doesNotContain("tabs_6-tab-" + own.moreTabs().size() + "\"");
        assertThat(html).contains(" id=\"tab-0\"").contains(" id=\"tab-1\"").doesNotContain("\"tab-2\"");
        assertThat(rendered.interactivityState().get("core/accordion")).isEqualTo(TabsTest.object("{\"isOpen\":{}}"));

        // nothing of the other page
        String everything = html + rendered.interactivityState() + rendered.footer() + rendered.supportCss();
        assertThat(everything)
                .doesNotContain(other.first().url())
                .doesNotContain(other.second().url())
                .doesNotContain(other.tabs().get(0));
    }

    private static String generated(String tabsId, int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add("\"" + tabsId + "-tab-" + i + "\"");
        }
        return "[" + String.join(",", ids) + "]";
    }

    /** The gallery classes, the accordion items' ids and the tabs ids of {@code html}, in order of appearance. */
    private static List<String> ids(String html) {
        List<String> found = new ArrayList<>();
        for (String prefix : List.of("wp-block-gallery-", "id=\"accordion-item-", "&quot;tabsId&quot;:&quot;tabs_")) {
            int at = 0;
            while ((at = html.indexOf(prefix, at)) >= 0) {
                int end = at + prefix.length();
                while (end < html.length() && Character.isDigit(html.charAt(end))) {
                    end++;
                }
                String number = html.substring(at + prefix.length(), end);
                if (!number.isEmpty()) {
                    String name = prefix.startsWith("wp-block-gallery-")
                            ? "wp-block-gallery-"
                            : prefix.startsWith("id=") ? "accordion-item-" : "tabs_";
                    found.add(at + ":" + name + number);
                }
                at = end;
            }
        }
        found.sort((x, y) -> Integer.compare(
                Integer.parseInt(x.substring(0, x.indexOf(':'))), Integer.parseInt(y.substring(0, y.indexOf(':')))));
        List<String> out = new ArrayList<>();
        for (String entry : found) {
            String id = entry.substring(entry.indexOf(':') + 1);
            if (!out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /** A new site of the network with two images of its own. */
    private Page page(String name, List<String> tabs, List<String> moreTabs) throws Exception {
        String domain = "isolation-" + name + "-" + UUID.randomUUID() + ".test";
        assertThat(Jdbc.update(dataSource, "insert into qw_site (domain, path, name) values (?, '/', ?)", domain, name))
                .isEqualTo(1);
        SiteId site =
                SiteId.of(Long.parseLong(Jdbc.firstRow(dataSource, "select id from qw_site where domain = ?", domain)
                        .get(0)));
        return new Page(site, jpeg(site, name + "-1.jpg"), jpeg(site, name + "-2.jpg"), tabs, moreTabs);
    }

    private MediaSnapshot jpeg(SiteId site, String name) throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "isolation", ".jpg");
        try {
            ImageIO.write(new BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB), "jpg", file.toFile());
            return sites.call(
                    site,
                    () -> system.call(() -> media.store(Upload.builder(name, file)
                            .declaredType("image/jpeg")
                            .build())));
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
