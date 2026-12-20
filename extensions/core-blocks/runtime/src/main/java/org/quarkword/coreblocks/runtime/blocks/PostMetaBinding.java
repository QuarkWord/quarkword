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
 *   <li>WordPress finds the key's registration in the type's keys followed by every type's, merged as PHP's
 *       {@code array_merge} merges them: keys that are PHP integers ({@code "1"}, {@code "-2"}; not {@code "01"}) are
 *       numbered 0, 1, … in that order, so an integer key finds the registration of whichever integer key took its
 *       number. That registration must be shown in REST too, so a registered integer key whose number holds no such
 *       registration gives no value, as in WordPress. Where it finds one, WordPress prints an integer key that is not
 *       registered or not shown in REST; such a key gives no value here (core-blocks D87).
 *   <li>The value is the key's first stored value, raw (escaping is the replacement's), as PHP's string of a scalar
 *       ({@code true} is {@code 1}, {@code false} is {@code ""}); a stored list or map is a value WordPress cannot
 *       write, so the saved value stays. With nothing stored, the key's registered default for the post's type, else
 *       {@code ""}.
 *   <li>An id that names no post, once the global post passed the checks, reads as a missing post: the default of
 *       the key registered for every type, else {@code ""}; an id that is no number, or whose PHP {@code (int)} is 0
 *       ({@code "0.5"}), gives {@code false} instead, as WordPress's {@code get_post_meta} does. A negative id reads
 *       the post with the positive id when the viewer may read it, and a missing post otherwise (core-blocks D85).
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
        JsonNode id = BindingPosts.id(call, SOURCE);
        BindingPosts.Resolved post = BindingPosts.resolveForMeta(id, renders.scope(), chains, lookups, permissions);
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
        if (registered.isEmpty()
                || registered.get().isProtected()
                || !shownInWordPressLookup(call.block().context().get("postType"), name.get())) {
            return BindingValue.NONE;
        }
        if (post instanceof BindingPosts.Readable readable) {
            return stored(readable.post(), name.get());
        }
        if (!SavedPosts.isNumeric(id) || PhpValues.toLong(id) == 0) {
            // get_post_meta answers false for an id that is no number or whose absint is 0, before any default
            return BindingValue.bool(false);
        }
        // a missing post has no values and no type: only the default of a key registered for every type applies
        return defaultValue(meta.keys("").stream()
                .filter(definition -> definition.subtype().isEmpty())
                .filter(definition -> definition.key().equals(name.get()))
                .findFirst());
    }

    /**
     * Whether WordPress's lookup of {@code key} finds a registration shown in REST: the keys registered for the
     * context's {@code postType} (those of every type again when it is missing, null or {@code ""}, none when it is not
     * a text), then those of every type, merged as {@code array_merge} merges PHP arrays (an integer key takes the next
     * number, a text key its own name), and indexed with {@code key} as a PHP array key.
     */
    private boolean shownInWordPressLookup(JsonNode postType, String key) {
        List<MetaKeyDefinition> every = meta.keys("").stream()
                .filter(definition -> definition.subtype().isEmpty())
                .toList();
        List<MetaKeyDefinition> own;
        if (postType == null
                || postType.isNull()
                || (postType.isTextual() && postType.textValue().isEmpty())) {
            own = every;
        } else if (postType.isTextual()) {
            String type = postType.textValue();
            own = meta.keys(type).stream()
                    .filter(definition -> definition.subtype().equals(type))
                    .toList();
        } else {
            own = List.of();
        }
        Long index = PhpValues.integerKey(key);
        long next = 0;
        MetaKeyDefinition found = null;
        for (List<MetaKeyDefinition> part : List.of(own, every)) {
            for (MetaKeyDefinition definition : part) {
                if (PhpValues.integerKey(definition.key()) != null) {
                    if (index != null && index == next) {
                        found = definition;
                    }
                    next++;
                } else if (index == null && definition.key().equals(key)) {
                    found = definition;
                }
            }
        }
        return found != null && found.showInRest();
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
