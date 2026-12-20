package org.quarkword.coreblocks.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * Test scaffolding, not part of any API: one front-end request of the block bindings tests, and what they share with
 * the php runs that pinned their values: the meta keys those runs register ({@link MetaKeys}) and a context filter
 * that sets a block's {@code postId} or {@code postType} from attributes of its own ({@link PidFilter}), as their
 * {@code render_block_context} filter does.
 */
@ApplicationScoped
public class BindingRequests {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Inject
    Pipeline pipeline;

    /**
     * {@code markup} rendered with {@code do_blocks} in one request of the main site: as {@code viewer} (a visitor when
     * empty), on {@code global}'s own page (the main query's post and the global post; no main query when empty), with
     * the post-password cookie of the post {@code given} (0 for none).
     */
    public String render(String markup, Optional<PostSnapshot> global, Optional<UserId> viewer, long given) {
        return CoreRenders.inRequest(scope -> {
                    viewer.ifPresent(user -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(user)));
                    global.ifPresent(post -> Arc.container()
                            .instance(TestMainQueries.class)
                            .get()
                            .set(TestMainQueries.singular(post)));
                    return pipeline.doBlocks(
                            markup, context(PostFixtures.MAIN, global.map(PostSnapshot::renderPost), given));
                })
                .html();
    }

    /** {@link #render} for a visitor without a password. */
    public String render(String markup, Optional<PostSnapshot> global) {
        return render(markup, global, Optional.empty(), 0);
    }

    /** A front-end render's context: {@code site}, its global post, and the post whose password was given. */
    static RenderContext context(SiteId site, Optional<RenderPost> post, long given) {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return site;
            }

            @Override
            public Optional<RenderPost> post() {
                return post;
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return id.value() == given;
            }
        };
    }

    /** The identity a logged-in user's request has. */
    static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    /** A paragraph whose content is bound to {@code binding} (JSON), with {@code more} attributes (JSON, or ""). */
    static String paragraph(String binding, String more, String saved) {
        return "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":" + binding + "}}" + more + "} --><p>"
                + saved + "</p><!-- /wp:paragraph -->";
    }

    /** {@link #paragraph(String, String, String)} without more attributes. */
    static String paragraph(String binding, String saved) {
        return paragraph(binding, "", saved);
    }

    /** A {@code core/post-meta} binding to {@code key} (JSON). */
    static String meta(String key) {
        return "{\"source\":\"core/post-meta\",\"args\":{\"key\":" + key + "}}";
    }

    /** A {@code core/post-meta} binding to the text {@code key}. */
    static String metaKey(String key) {
        return meta(TextNode.valueOf(key).toString());
    }

    /** A {@code core/term-data} binding to the field {@code field}. */
    static String termData(String field) {
        return "{\"source\":\"core/term-data\",\"args\":{\"field\":\"" + field + "\"}}";
    }

    /** A {@code core/post-data} binding to the field {@code field}. */
    static String postData(String field) {
        return "{\"source\":\"core/post-data\",\"args\":{\"field\":\"" + field + "\"}}";
    }

    /** The stored value of the meta key {@code pub} in the php runs: markup with a script. */
    static final String PUB = "Pub <b>bold</b><script>alert(1)</script>";

    /** {@link #PUB} as the replacement writes it. */
    static final String PUB_OUT = "Pub <b>bold</b>alert(1)";

    /** The posts' date in the php runs: 2024-05-06 07:08:09 on the site's zone, UTC. */
    static final Instant DATE = Instant.parse("2024-05-06T07:08:09Z");

    /** {@link #DATE} in PHP's {@code c} form. */
    static final String ISO = "2024-05-06T07:08:09+00:00";

    /** A custom navigation link with {@code id} (none when empty) and the metadata {@code bound}. */
    static String navigationLink(String label, String id, String url, String bound) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\"," + (id.isEmpty() ? "" : "\"id\":" + id + ",")
                + "\"url\":\"" + url + "\",\"kind\":\"custom\"," + bound + "} --><!-- /wp:navigation-link -->";
    }

    /** A navigation link item as WordPress writes it. */
    static String item(String href, String label) {
        return "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"" + href + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></a></li>";
    }

    /** The paragraphs of {@code html}, in order. */
    static List<String> paragraphs(String html) {
        List<String> found = new ArrayList<>();
        String open = "<p class=\"wp-block-paragraph\">";
        int at = html.indexOf(open);
        while (at >= 0) {
            int end = html.indexOf("</p>", at);
            found.add(html.substring(at, end + 4));
            at = html.indexOf(open, end);
        }
        return found;
    }

    /** {@code <p class="wp-block-paragraph">text</p>}. */
    static String p(String text) {
        return "<p class=\"wp-block-paragraph\">" + text + "</p>";
    }

    /**
     * The meta keys of the php runs: {@code pub}, {@code hidden} (not in REST), {@code _prot} (protected),
     * {@code url}, {@code multi} (not single), {@code dflt} (default {@code Def}), {@code intdflt} (an integer, default
     * 7), {@code multidflt} (not single, default {@code MD}), {@code arr} (an array), {@code " _x"} (not protected: a
     * space is printable) and {@code "\\t_y"} (protected behind a tab) for posts; {@code pageonly} for pages; {@code every} and {@code evdflt} (default {@code EvDef})
     * for every type. All but {@code hidden} are shown in REST.
     */
    @ApplicationScoped
    public static class MetaKeys implements MetaKeyProvider {
        @Override
        public List<MetaKeyDefinition> metaKeys(PostTypes types) {
            return List.of(
                    key("pub", "post").build(),
                    MetaKeyDefinition.builder("hidden")
                            .subtype("post")
                            .type("string")
                            .single()
                            .build(),
                    key("_prot", "post").build(),
                    key("url", "post").build(),
                    MetaKeyDefinition.builder("multi")
                            .subtype("post")
                            .type("string")
                            .showInRest()
                            .build(),
                    key("dflt", "post").defaultValue(TextNode.valueOf("Def")).build(),
                    MetaKeyDefinition.builder("intdflt")
                            .subtype("post")
                            .type("integer")
                            .single()
                            .showInRest()
                            .defaultValue(JSON.numberNode(7))
                            .build(),
                    MetaKeyDefinition.builder("multidflt")
                            .subtype("post")
                            .type("string")
                            .showInRest()
                            .defaultValue(TextNode.valueOf("MD"))
                            .build(),
                    MetaKeyDefinition.builder("arr")
                            .subtype("post")
                            .type("array")
                            .single()
                            .showInRest()
                            .schema(JSON.objectNode()
                                    .set("items", JSON.objectNode().put("type", "string")))
                            .build(),
                    key(" _x", "post").build(),
                    key("\u0009_y", "post").build(),
                    key("pageonly", "page").build(),
                    key("every", "").build(),
                    key("evdflt", "").defaultValue(TextNode.valueOf("EvDef")).build());
        }

        private static MetaKeyDefinition.Builder key(String key, String subtype) {
            return MetaKeyDefinition.builder(key)
                    .subtype(subtype)
                    .type("string")
                    .single()
                    .showInRest();
        }
    }

    /**
     * The php runs' {@code render_block_context} filters: a block with the attribute {@code qwPid} gets it as its
     * context's {@code postId}, one with {@code qwType} gets it as its {@code postType} (null removes the key), and one
     * with {@code qwTid} or {@code qwTax} gets it as its {@code termId} or {@code taxonomy}.
     */
    @ApplicationScoped
    public static class PidFilter implements BlockContextFilter {
        @Override
        public ObjectNode filter(ObjectNode context, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            JsonNode id = parsed.attribute("qwPid");
            if (id != null) {
                context.set("postId", id.deepCopy());
            }
            JsonNode term = parsed.attribute("qwTid");
            if (term != null) {
                context.set("termId", term.deepCopy());
            }
            JsonNode taxonomy = parsed.attribute("qwTax");
            if (taxonomy != null) {
                context.set("taxonomy", taxonomy.deepCopy());
            }
            if (parsed.attributes().has("qwType")) {
                JsonNode type = parsed.attribute("qwType");
                if (type == null || type.isNull()) {
                    context.remove("postType");
                } else {
                    context.set("postType", type.deepCopy());
                }
            }
            return context;
        }
    }
}
