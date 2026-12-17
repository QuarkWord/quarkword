package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * {@code core/social-link}, alone and inside {@code core/social-links}, with the markup WordPress 7.1.3 writes for the
 * same attributes and context (its php runs, {@link SocialLinkExpected}): the service's class, icon and name (the share
 * icon and name for a service the table does not know), the label, the address with {@code https://} put in front, an
 * e-mail address as an encoded {@code mailto:} link, the {@code rel} and new tab, and the icon colours from the context.
 *
 * <p>WordPress writes each character of an e-mail address either as it is or as a decimal character reference, at
 * random, and the {@code @} always as a reference. The e-mail cases compare the markup with every reference decoded,
 * and check the encoding's shape on its own.
 */
class SocialLinkTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(SocialLinkTest.class, CoreRenders.class, SocialLinkExpected.class);

    @Inject
    BlockRendering rendering;

    @Inject
    SocialServices services;

    @Test
    void rendersAsWordPress() {
        // inside social-links: the context's new tab puts rel and target before href, its visible labels drop the
        // screen-reader class, its icon colour gives the class and the inline colour; a link without a url renders
        // nothing; an unknown service holding a quote keeps it, escaped, in the class and gets the share icon
        Rendered links = render(SocialLinkExpected.T_LINKS_IN);
        assertThat(links.html()).isEqualTo(expected(SocialLinkExpected.T_LINKS_HTML));
        assertThat(links.styles()).containsExactly("wp-block-social-link", "wp-block-social-links");
        // the service's name, or the share icon's for a service the table does not know (exact keys only); the label
        // trimmed with PHP's trim, the name when that leaves it empty or "0", HTML-escaped
        assertThat(render(SocialLinkExpected.T_NAMES_IN).html()).isEqualTo(expected(SocialLinkExpected.T_NAMES_HTML));
        // https:// in front of an address without a scheme as parse_url reads it, unless it starts with // or #;
        // nothing for an empty or "0" url; the address through esc_url (bad protocols emptied)
        assertThat(render(SocialLinkExpected.T_URLS_IN).html()).isEqualTo(expected(SocialLinkExpected.T_URLS_HTML));
        assertThat(render(SocialLinkExpected.T_SCHEMES_IN).html())
                .isEqualTo(expected(SocialLinkExpected.T_SCHEMES_HTML));
        // rel: with a new tab the trimmed "rel noopener nofollow" and target="_blank"; without, a rel that is not
        // empty, trimmed ("0" kept); the case's e-mail link compared decoded
        assertThat(SocialLinkExpected.decoded(
                        render(SocialLinkExpected.T_REL_IN).html()))
                .isEqualTo(SocialLinkExpected.decoded(expected(SocialLinkExpected.T_REL_HTML)));
        assertThat(render(SocialLinkExpected.T_REL2_IN).html()).isEqualTo(expected(SocialLinkExpected.T_REL2_HTML));
        // the context's colours as given, empty names and values included; labels and new tab as PHP reads the flags
        assertThat(render(SocialLinkExpected.T_CTX_IN).html()).isEqualTo(expected(SocialLinkExpected.T_CTX_HTML));
        assertThat(render(SocialLinkExpected.T_COLOURS2_IN).html())
                .isEqualTo(expected(SocialLinkExpected.T_COLOURS2_HTML));
        // the anchor and the custom class from the block supports
        assertThat(render(SocialLinkExpected.T_SUPPORTS_IN).html())
                .isEqualTo(expected(SocialLinkExpected.T_SUPPORTS_HTML));
    }

    /**
     * {@code block_core_social_link_get_services} has no hook point here, so only WordPress's own services
     * table applies: a known service gets its icon and name, another the share icon, as WordPress writes them without
     * a filter (php).
     */
    @Test
    void onlyTheBlocksOwnServicesApply() {
        String markup = "<!-- wp:social-links --><ul class=\"wp-block-social-links\"><!-- wp:social-link"
                + " {\"url\":\"https://example.com/x\",\"service\":\"x\"} /--><!-- wp:social-link"
                + " {\"url\":\"https://example.com/n\",\"service\":\"not-a-service\"} /--></ul><!-- /wp:social-links -->";
        assertThat(render(markup).html())
                .isEqualTo(
                        expected(
                                "<ul class=\"wp-block-social-links is-layout-flex wp-block-social-links-is-layout-flex\">"
                                        + "<li class=\"wp-social-link wp-social-link-x wp-block-social-link\"><a"
                                        + " href=\"https://example.com/x\" class=\"wp-block-social-link-anchor\">{icon:x}<span"
                                        + " class=\"wp-block-social-link-label screen-reader-text\">X</span></a></li><li"
                                        + " class=\"wp-social-link wp-social-link-not-a-service wp-block-social-link\"><a"
                                        + " href=\"https://example.com/n\" class=\"wp-block-social-link-anchor\">{icon:share}<span"
                                        + " class=\"wp-block-social-link-label screen-reader-text\">Share Icon</span></a></li></ul>"));
    }

    @Test
    void emailEncoded() {
        // an address is_email accepts becomes a mailto: link of its characters, each as it is or as a reference; the
        // markup equals WordPress's once decoded, and the @ is never written as it is (a url saved as a mailto: link is
        // written as saved). A local part ending in one line feed counts, as in WordPress. esc_url drops a line feed,
        // {, }, ` or ^ written as it is and keeps one written as a reference, at random in both, so those characters
        // are left out of the comparison
        for (String[] c : List.of(
                new String[] {SocialLinkExpected.T_MAIL_IN, expected(SocialLinkExpected.T_MAIL_HTML)},
                new String[] {SocialLinkExpected.T_EMAILS_IN, expected(SocialLinkExpected.T_EMAILS_HTML)},
                new String[] {SocialLinkExpected.T_LF_IN, expected(SocialLinkExpected.T_LF_HTML)},
                new String[] {SocialLinkExpected.T_DROPPED_IN, expected(SocialLinkExpected.T_DROPPED_HTML)})) {
            String html = render(c[0]).html();
            assertThat(withoutDropped(SocialLinkExpected.decoded(html)))
                    .isEqualTo(withoutDropped(SocialLinkExpected.decoded(c[1])));
            if (!c[0].equals(SocialLinkExpected.T_EMAILS_IN)) {
                assertEncodedShape(html);
            }
        }
        // two renders of one address in one request, and in later requests, differ only in their encoding
        Set<String> hrefs = new HashSet<>();
        for (int request = 0; request < 5; request++) {
            String html = render(SocialLinkExpected.T_TWO_IN).html();
            assertThat(SocialLinkExpected.decoded(html))
                    .isEqualTo(SocialLinkExpected.decoded(expected(SocialLinkExpected.T_TWO_HTML)));
            assertEncodedShape(html);
            hrefs.addAll(mailtoHrefs(html));
        }
        assertThat(hrefs).hasSizeGreaterThan(1);
    }

    @Test
    void droppedCharactersKeptOrDroppedAtRandom() {
        // over 60 renders each, a {, }, ` or ^ of the address is sometimes kept (written as a reference) and sometimes
        // dropped by esc_url (written as it is), as in WordPress
        for (String address : List.of("a{b@c.co", "a}b@c.co", "a`b@c.co", "a^b@c.co")) {
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < 60; i++) {
                seen.add(decodedHref(
                        render("<!-- wp:social-link {\"url\":\"" + address + "\",\"service\":\"mail\"} /-->")
                                .html()));
            }
            assertThat(seen).containsExactlyInAnyOrder("mailto:" + address, "mailto:ab@c.co");
        }
    }

    @Test
    void mailtoLinkGetsTheSchemeCheck() {
        // WordPress checks the mailto: link for a scheme too: with one to five digits and a / at the start of the
        // address written as they are, parse_url reads "mailto" as a host and a port, and https:// goes in front
        String markup = SocialLinkExpected.T_SLASH_HTTPS_IN;
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            seen.add(SocialLinkExpected.decoded(render(markup).html()));
        }
        assertThat(seen)
                .containsExactlyInAnyOrder(
                        expected(SocialLinkExpected.T_SLASH_HTTPS_HTML),
                        expected(SocialLinkExpected.T_SLASH_MAILTO_HTML));
        // the decoded links WordPress writes for other addresses over 399 renders each: five digits still form a
        // port, six do not, and neither does a digit before # or ?
        Map<String, Set<String>> shapes = Map.of(
                "0/a@b.co", Set.of("https://mailto:0/a@b.co", "mailto:0/a@b.co"),
                "12345/a@b.co", Set.of("https://mailto:12345/a@b.co", "mailto:12345/a@b.co"),
                "123456/a@b.co", Set.of("mailto:123456/a@b.co"),
                "1#a@b.co", Set.of("mailto:1#a@b.co"),
                "1?a@b.co", Set.of("mailto:1?a@b.co"));
        shapes.forEach((address, allowed) -> {
            Set<String> hrefs = new HashSet<>();
            for (int i = 0; i < 60; i++) {
                hrefs.add(decodedHref(
                        render("<!-- wp:social-link {\"url\":\"" + address + "\",\"service\":\"mail\"} /-->")
                                .html()));
            }
            assertThat(allowed).containsAll(hrefs);
            if (allowed.size() == 1 || address.startsWith("0/")) {
                assertThat(hrefs).isEqualTo(allowed);
            }
        });
    }

    // ---- helpers

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, java.util.Optional.empty());
    }

    /** WordPress's markup for {@code html}, its icon markers filled from the services table. */
    private String expected(String html) {
        return SocialLinkExpected.icons(html, services);
    }

    /** {@code text} without line feeds and the characters esc_url drops ({, }, ` and ^). */
    private static String withoutDropped(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ("\n{}`^".indexOf(c) < 0) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The first {@code href} of {@code html}, decoded. */
    private static String decodedHref(String html) {
        String decoded = SocialLinkExpected.decoded(html);
        int start = decoded.indexOf("href=\"") + "href=\"".length();
        return decoded.substring(start, decoded.indexOf('"', start));
    }

    /** The {@code href} values of the mailto links in {@code html}, as written. */
    private static List<String> mailtoHrefs(String html) {
        List<String> out = new ArrayList<>();
        int at = 0;
        while ((at = html.indexOf("href=\"mailto:", at)) >= 0) {
            int start = at + "href=\"".length();
            int end = html.indexOf('"', start);
            out.add(html.substring(start, end));
            at = end;
        }
        return out;
    }

    /**
     * Each mailto link's address is made of plain characters and three-digit decimal references; the @ is always a
     * reference, and no quote, apostrophe or angle bracket is written as it is.
     */
    private static void assertEncodedShape(String html) {
        List<String> hrefs = mailtoHrefs(html);
        assertThat(hrefs).isNotEmpty();
        for (String href : hrefs) {
            String address = href.substring("mailto:".length());
            assertThat(address).doesNotContain("@", "'", "<", ">");
            assertThat(address).contains("&#064;");
            int i = 0;
            while (i < address.length()) {
                if (address.charAt(i) == '&') {
                    assertThat(address.substring(i)).matches("(?s)&#[0-9]{3};.*");
                    i += 6;
                } else {
                    i++;
                }
            }
        }
    }
}
