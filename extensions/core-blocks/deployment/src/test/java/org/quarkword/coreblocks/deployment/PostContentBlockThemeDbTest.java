package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-content} of a password-protected post under a block theme, on both databases: the block theme's
 * password form, whose button is a button block, goes through {@code wpautop} with the rest of the content, so it
 * starts with WordPress's stray {@code </p>}; the button block's stylesheet is queued.
 */
class PostContentBlockThemeDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    PostContentBlockThemeDbTest.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.blocks-render.theme.block-theme", "true");

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void blockThemePasswordForm() throws Exception {
        PostSnapshot locked = fixtures.create(
                PostFixtures.post("Locked", "<!-- wp:paragraph -->\n<p>Hidden words here.</p>\n<!-- /wp:paragraph -->")
                        .password("secret"));
        long id = locked.id().value();
        CoreRenders.Rendered rendered = CoreRenders.inRequest(scope -> {
            queries.set(TestMainQueries.singular(locked));
            String login = queries.loginUrl();
            String permalink = links.post(locked);
            String html = scope.withPost(Optional.of(locked.renderPost()), () -> {
                StringBuilder out = new StringBuilder();
                for (Block block : WpBlocks.parse("<!-- wp:post-content /-->")) {
                    out.append(rendering.render(block, OptionalLong.of(id)));
                }
                return out.toString();
            });
            return login + "\u0000" + permalink + "\u0000" + html;
        });
        String[] parts = rendered.html().split("\u0000", -1);
        assertThat(parts[2])
                .isEqualTo(
                        "<div class=\"entry-content wp-block-post-content is-layout-flow wp-block-post-content-is-layout-flow\"><form action=\""
                                + parts[0]
                                + "?action=postpass\" class=\"post-password-form\" method=\"post\"><input type=\"hidden\""
                                + " name=\"redirect_to\" value=\"" + parts[1] + "\" /></p>\n<p>This content is"
                                + " password-protected. To view it, please enter the password below.</p>\n<p><label"
                                + " for=\"pwbox-" + id + "\">Password: <input name=\"post_password\" id=\"pwbox-" + id
                                + "\" type=\"password\" spellcheck=\"false\" required size=\"20\" /></label> <span"
                                + " class=\"wp-block-button\"><input type=\"submit\" name=\"Submit\""
                                + " class=\"wp-block-button__link wp-element-button\" value=\"Enter\" /></span></p>\n</form>\n"
                                + "</div>");
        assertThat(rendered.styles()).contains("wp-block-button");
    }
}
