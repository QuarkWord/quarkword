package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.RegisteredMeta;

/**
 * WordPress's {@code core/post-meta} block bindings source: the stored value of one registered post meta key of the
 * post the block context's {@code postId} names.
 *
 * <ul>
 *   <li>The key is the argument {@code key}. A key that is empty as PHP reads it gives no value (the saved value
 *       stays), and so does a context without a {@code postId}, a post the viewer may not read and one whose password
 *       the request has not given ({@link BindingPosts}).
 *   <li>The key must be registered with {@code show_in_rest} for the context's {@code postType}, or for every type
 *       (only those without a {@code postType}), and must not be protected (as WordPress's
 *       {@code is_protected_meta} judges it, {@code MetaKeyDefinition.isProtected}). Any other key gives no value: a
 *       block never prints internal meta.
 *   <li>The value is the key's first stored value, raw (escaping is the replacement's), as PHP's string of a scalar
 *       ({@code true} is {@code 1}, {@code false} is {@code ""}); a stored list or map is a value WordPress cannot
 *       write, so the saved value stays. With nothing stored, the key's registered default for the post's type, else
 *       {@code ""}.
 *   <li>An id that names no post, once the global post passed the checks, reads as a missing post: the default of
 *       the key registered for every type, else {@code ""} (core-blocks D85 for a negative id).
 *   <li>A key given as a non-empty list or map, for a post that passed the checks, is a value WordPress cannot read
 *       (it fails the page): the saved value stays.
 * </ul>
 */
@ApplicationScoped
public class PostMetaBinding implements BlockBindingSource {

    /** The source's name in {@code metadata.bindings}. */
    static final String SOURCE = "core/post-meta";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final PostLookups lookups;
    private final PostPermissions permissions;
    private final RegisteredMeta meta;

    @Inject
    public PostMetaBinding(
            BlockRenders renders,
            RenderChains chains,
            PostLookups lookups,
            PostPermissions permissions,
            RegisteredMeta meta) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.lookups = Objects.requireNonNull(lookups, "lookups");
        this.permissions = Objects.requireNonNull(permissions, "permissions");
        this.meta = Objects.requireNonNull(meta, "meta");
    }

    @Override
    public String name() {
        return SOURCE;
    }

    @Override
    public String label() {
        return "Post Meta";
    }

    @Override
    public List<String> usesContext() {
        return List.of("postId", "postType");
    }

    @Override
    public BindingValue value(BindingCall call) {
        JsonNode key = call.args().get("key");
        if (!PhpValues.truthy(key)) {
            return BindingValue.NONE;
        }
        BindingPosts.Resolved post =
                BindingPosts.resolve(BindingPosts.id(call, SOURCE), renders.scope(), chains, lookups, permissions);
        if (!(post instanceof BindingPosts.Readable) && !(post instanceof BindingPosts.Missing)) {
            return BindingValue.NONE;
        }
        if (key.isContainerNode()) {
            return BindingValue.unusable(key.isArray() ? "a list as the meta key" : "a map as the meta key");
        }
        Optional<String> name = keyName(key);
        if (name.isEmpty()) {
            return BindingValue.NONE;
        }
        Optional<MetaKeyDefinition> registered = meta.restKeys(postType(call)).stream()
                .filter(definition -> definition.key().equals(name.get()))
                .findFirst();
        if (registered.isEmpty() || registered.get().isProtected()) {
            return BindingValue.NONE;
        }
        if (post instanceof BindingPosts.Readable readable) {
            return stored(readable.post(), name.get());
        }
        // a missing post has no values and no type: only the default of a key registered for every type applies
        return defaultValue(meta.keys("").stream()
                .filter(definition -> definition.subtype().isEmpty())
                .filter(definition -> definition.key().equals(name.get()))
                .findFirst());
    }

    /** The key's first stored value on {@code post}, else its default for the post's type. */
    private BindingValue stored(PostSnapshot post, String key) {
        List<JsonNode> values = post.meta(key);
        if (values.isEmpty()) {
            return defaultValue(meta.keys(post.type()).stream()
                    .filter(definition -> definition.key().equals(key))
                    .findFirst());
        }
        JsonNode first = values.get(0);
        if (first.isContainerNode()) {
            return BindingValue.of(first);
        }
        return BindingValue.text(post.metaText(key).orElse(""));
    }

    /** {@code get_metadata_default}: the registered default as it was declared, else {@code ""}. */
    private static BindingValue defaultValue(Optional<MetaKeyDefinition> registered) {
        JsonNode declared =
                registered.map(definition -> definition.schema().get("default")).orElse(null);
        if (declared == null || declared.isNull()) {
            return BindingValue.text("");
        }
        return BindingValue.of(declared);
    }

    /** The meta key a scalar names, as a PHP array key: a text as it is, an integer in decimal; else none. */
    private static Optional<String> keyName(JsonNode key) {
        if (key.isTextual()) {
            return Optional.of(key.textValue());
        }
        if (PhpValues.isInt(key)) {
            return Optional.of(Long.toString(key.longValue()));
        }
        return Optional.empty();
    }

    /** The context's {@code postType} as a registry subtype; {@code ""} (every type only) when it is not a text. */
    private static String postType(BindingCall call) {
        JsonNode type = call.block().context().get("postType");
        return type != null && type.isTextual() ? type.textValue() : "";
    }
}
