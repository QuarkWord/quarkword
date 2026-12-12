package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleResult;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;

/**
 * {@code core/avatar}, as WordPress's render callback writes it: {@code <div wrapper>image</div>}, the image through
 * {@link AvatarMarkup}, inside a link to the user's posts when {@code isLink} is truthy.
 *
 * <ul>
 *   <li>A {@code commentId} in the block context writes nothing: no comment exists to show the avatar of.
 *   <li>The user: the {@code userId} attribute when it is set; else, when the block context sets {@code postId}, the
 *       author of the post it names, read as the viewer may read it; else the main query's {@code author} variable.
 *       A {@code userId} PHP reads as empty ({@code 0}, {@code "0"}), a context post the viewer may not read or
 *       without an author, and an empty variable write nothing. An id that names no user shows the site's default
 *       image. A {@code userId} or {@code author} variable that is not an integer above 0 or a text of ASCII digits
 *       counts as absent.
 *   <li>The image's size is PHP's {@code (int)} of {@code size}, its alternative text {@code <display name> Avatar}
 *       (the stored display name, as it is), its class {@code wp-block-avatar__image} followed by the border classes,
 *       and its extra attribute {@code  style="..."} with the border declarations. The border is the block's
 *       {@code style.border}, with its colour replaced by the {@code borderColor} preset when that attribute is set,
 *       through the style engine.
 *   <li>The link: {@code <a href="U" target="T" L class="wp-block-avatar__link">}, {@code U} the escaped address of
 *       the user's posts and {@code T} the attribute-escaped {@code linkTarget}. {@code L} is
 *       {@code aria-label="(<display name> author archive, opens in a new tab)"} for the target {@code _blank}
 *       exactly, else nothing, which leaves two spaces before {@code class}.
 *   <li>When the site does not show avatars the image is empty: the wrapper (and a link) hold nothing.
 * </ul>
 */
@ApplicationScoped
public class AvatarRenderer implements BlockRenderer {

    static final String NAME = "core/avatar";

    private static final String PRESET = "var:preset|color|";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final AvatarMarkup markup;
    private final UserProfiles profiles;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public AvatarRenderer(
            BlockRenders renders, BlockWrapper wrapper, AvatarMarkup markup, UserProfiles profiles, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.markup = Objects.requireNonNull(markup, "markup");
        this.profiles = Objects.requireNonNull(profiles, "profiles");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode comment = context.blockContext().get("commentId");
        if (comment != null && !comment.isNull()) {
            return "";
        }
        OptionalLong id = userId(context, renders.scope());
        if (id.isEmpty()) {
            return "";
        }
        UserId user = UserId.of(id.getAsLong());
        // as its loop primed it, else read
        Optional<UserProfile> profile =
                LoopCaches.of(renders.scope()).author(user).orElseGet(() -> profiles.find(user));
        String name = profile.map(UserProfile::displayName).orElse("");

        ObjectNode attributes = context.attributes();
        StyleResult border = StyleEngine.getStyles(borderStyles(attributes));
        String imgClass = "wp-block-avatar__image" + (border.classnames().isEmpty() ? "" : " " + border.classnames());
        String extra = border.css().isEmpty() ? "" : " style=\"" + Kses.escAttr(border.css()) + "\"";
        String image = markup.image(
                        profile, PhpValues.toLong(attributes.get("size")), name + " Avatar", imgClass, extra)
                .orElse("");

        if (PhpValues.truthy(attributes.get("isLink"))) {
            String target = PhpValues.phpString(attributes.get("linkTarget"));
            String label = target.equals("_blank")
                    ? "aria-label=\"" + Kses.escAttr("(" + name + " author archive, opens in a new tab)") + "\""
                    : "";
            image = "<a href=\"" + kses.escUrl(links.author(user)) + "\" target=\"" + Kses.escAttr(target) + "\" "
                    + label + " class=\"wp-block-avatar__link\">" + image + "</a>";
        }
        return "<div " + wrapper.attributes() + ">" + image + "</div>";
    }

    /** The id of the user whose avatar the block shows; empty when it shows none. */
    private static OptionalLong userId(BlockRenderContext context, RenderScope scope) {
        JsonNode given = context.attributes().get("userId");
        if (given != null && (given.isNumber() || given.isTextual())) {
            if (!PhpValues.truthy(given)) {
                return OptionalLong.empty();
            }
            long id = PhpValues.positiveId(given);
            if (id > 0) {
                return OptionalLong.of(id);
            }
        }
        if (PostReads.hasContextPostId(context)) {
            return PostReads.contextPost(context, scope)
                    .flatMap(PostSnapshot::author)
                    .map(author -> OptionalLong.of(author.value()))
                    .orElse(OptionalLong.empty());
        }
        long id = PhpValues.positiveId(TextNode.valueOf(
                scope.mainQuery().flatMap(query -> query.queryVar("author")).orElse("")));
        return id > 0 ? OptionalLong.of(id) : OptionalLong.empty();
    }

    /**
     * The style object of the image's border (WordPress rebuilds the post featured image's border the same way),
     * rebuilt from {@code style.border} (when it is an object) in WordPress's order: {@code radius}, {@code style},
     * {@code width}, then {@code color} (the {@code borderColor} preset when that attribute is set as text, else the
     * saved colour), then each of {@code top}, {@code right}, {@code bottom} and {@code left} that is an object, as a
     * new object of its {@code color}, {@code style} and {@code width} only, in that order. The style engine writes a
     * side's declarations in this order.
     */
    static ObjectNode borderStyles(ObjectNode attributes) {
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        ObjectNode style = nodes.objectNode();
        JsonNode saved = attributes.get("style");
        JsonNode border = saved != null && saved.isObject() ? saved.get("border") : null;
        if (border != null && !border.isObject()) {
            border = null;
        }
        ObjectNode rebuilt = nodes.objectNode();
        for (String key : List.of("radius", "style", "width")) {
            copy(border, key, rebuilt);
        }
        JsonNode preset = attributes.get("borderColor");
        if (preset != null && preset.isTextual()) {
            rebuilt.put("color", PRESET + preset.textValue());
        } else {
            copy(border, "color", rebuilt);
        }
        for (String side : List.of("top", "right", "bottom", "left")) {
            JsonNode value = border == null ? null : border.get(side);
            if (value != null && value.isObject()) {
                ObjectNode sideStyles = nodes.objectNode();
                for (String key : List.of("color", "style", "width")) {
                    copy(value, key, sideStyles);
                }
                rebuilt.set(side, sideStyles);
            }
        }
        if (!rebuilt.isEmpty()) {
            style.set("border", rebuilt);
        }
        return style;
    }

    /** Copies {@code from.key} to {@code to} when it is set (present and not null, PHP's {@code isset}). */
    private static void copy(JsonNode from, String key, ObjectNode to) {
        JsonNode value = from == null ? null : from.get(key);
        if (value != null && !value.isNull()) {
            to.set(key, value);
        }
    }
}
