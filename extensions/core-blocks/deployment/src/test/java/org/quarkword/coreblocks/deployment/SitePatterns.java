package org.quarkword.coreblocks.deployment;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternProvider;

/**
 * The patterns the structure block tests register, as their php runs registered them with
 * {@code register_block_pattern}: the render comparison's three fixture patterns ({@code qw-test/greeting},
 * {@code qw-test/ring-a} and {@code qw-test/ring-b}) and the hand tests' own. {@code qw-test/to-block} names the
 * synced pattern of id {@link #TO_BLOCK_REF}, which a test creates with that id.
 */
@ApplicationScoped
public class SitePatterns implements BlockPatternProvider {

    /** The id of the synced pattern {@code qw-test/to-block} holds. */
    public static final long TO_BLOCK_REF = 990001;

    static String paragraph(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    @Override
    public List<BlockPattern> patterns() {
        return List.of(
                pattern("qw-test/greeting", "<!-- wp:paragraph -->\n<p>\"Hi\" -- :)</p>\n<!-- /wp:paragraph -->"),
                pattern(
                        "qw-test/ring-a",
                        "<!-- wp:paragraph -->\n<p>a</p>\n<!-- /wp:paragraph -->\n\n"
                                + "<!-- wp:pattern {\"slug\":\"qw-test/ring-b\"} /-->"),
                pattern(
                        "qw-test/ring-b",
                        "<!-- wp:paragraph -->\n<p>b</p>\n<!-- /wp:paragraph -->\n\n"
                                + "<!-- wp:pattern {\"slug\":\"qw-test/ring-a\"} /-->"),
                pattern("qw-test/nest", paragraph("outer") + "<!-- wp:pattern {\"slug\":\"qw-test/greeting\"} /-->"),
                pattern("qw-test/self", paragraph("self") + "<!-- wp:pattern {\"slug\":\"qw-test/self\"} /-->"),
                pattern("qw-test/to-block", paragraph("x") + "<!-- wp:block {\"ref\":" + TO_BLOCK_REF + "} /-->"),
                pattern("qw-test/tagline", "<!-- wp:site-tagline /-->"),
                pattern("qw-test/video-line", "https://example.com/u.mp4\n" + paragraph("after")),
                pattern("qw-test/embed", "[embed]https://example.com/e.mp4[/embed]"),
                pattern("qw-test/para", paragraph("https://example.com/p.mp4")),
                pattern("qw-test/classic", "Classic \"text\"\n\n[embed]https://x.test/v[/embed]\n\nhttps://x.test/w"),
                pattern(
                        "qw-test/sep",
                        "<!-- wp:separator --><hr class=\"wp-block-separator has-alpha-channel-opacity\"/>"
                                + "<!-- /wp:separator -->"));
    }

    private static BlockPattern pattern(String name, String content) {
        return BlockPattern.builder(name, name, content).build();
    }
}
