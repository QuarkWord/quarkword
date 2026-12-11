package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/post-author}, as WordPress's render callback writes it, for the author {@link PostAuthors} gives (with
 * the post type check): {@code <div wrapper>[avatar]<div class="wp-block-post-author__content">[byline]<p
 * class="wp-block-post-author__name">name</p>[bio]</div></div>}.
 *
 * <ul>
 *   <li>The avatar: with a truthy {@code showAvatar}, {@code <div class="wp-block-post-author__avatar">image</div>},
 *       the image WordPress's {@code get_avatar} writes for the author at PHP's {@code (int)} of {@code avatarSize},
 *       with an empty alternative text, or nothing when {@code avatarSize} is empty as PHP reads it or the site does
 *       not show avatars. The image is made, and counts among the request's content media, whenever
 *       {@code avatarSize} is not empty, even when {@code showAvatar} is off.
 *   <li>The byline: {@code <p class="wp-block-post-author__byline">} with the {@code byline} attribute through
 *       {@code wp_kses_post}, when it is not empty as PHP reads it.
 *   <li>The name: the stored display name, as it is, inside {@code <a href="U" target="T">} when both {@code isLink}
 *       and {@code linkTarget} are truthy, {@code U} the escaped address of the author's posts and {@code T} the
 *       attribute-escaped target.
 *   <li>The biography: with a truthy {@code showBio}, {@code <p class="wp-block-post-author__bio">} with the stored
 *       biography as it is (empty when the author has none).
 *   <li>The wrapper's extra classes: {@code items-justified-<itemsJustification>} and
 *       {@code has-text-align-<textAlign>} when those are set, then {@code has-link-color} when
 *       {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class PostAuthorRenderer implements BlockRenderer {

    static final String NAME = "core/post-author";

    private final BlockWrapper wrapper;
    private final PostAuthors authors;
    private final AvatarMarkup avatars;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostAuthorRenderer(BlockWrapper wrapper, PostAuthors authors, AvatarMarkup avatars, LinkBuilder links) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.authors = Objects.requireNonNull(authors, "authors");
        this.avatars = Objects.requireNonNull(avatars, "avatars");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        Optional<PostAuthors.Author> found = authors.author(context, true);
        if (found.isEmpty()) {
            return "";
        }
        PostAuthors.Author author = found.get();
        ObjectNode attributes = context.attributes();

        JsonNode size = attributes.get("avatarSize");
        String image = PhpValues.truthy(size)
                ? avatars.image(author.profile(), PhpValues.toLong(size), "", "", "")
                        .orElse("")
                : "";

        StringBuilder classes = new StringBuilder();
        JsonNode justification = attributes.get("itemsJustification");
        if (isSet(justification)) {
            classes.append("items-justified-").append(PhpValues.phpString(justification));
        }
        JsonNode textAlign = attributes.get("textAlign");
        if (isSet(textAlign)) {
            separate(classes).append("has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            separate(classes).append("has-link-color");
        }

        StringBuilder html = new StringBuilder("<div ")
                .append(wrapper.attributes(Map.of("class", classes.toString())))
                .append('>');
        if (PhpValues.truthy(attributes.get("showAvatar"))) {
            html.append("<div class=\"wp-block-post-author__avatar\">")
                    .append(image)
                    .append("</div>");
        }
        html.append("<div class=\"wp-block-post-author__content\">");
        JsonNode byline = attributes.get("byline");
        if (PhpValues.truthy(byline)) {
            html.append("<p class=\"wp-block-post-author__byline\">")
                    .append(kses.post(PhpValues.phpString(byline)))
                    .append("</p>");
        }
        String name = author.displayName();
        JsonNode target = attributes.get("linkTarget");
        if (PhpValues.truthy(attributes.get("isLink")) && PhpValues.truthy(target)) {
            name = "<a href=\"" + kses.escUrl(links.author(author.id())) + "\" target=\""
                    + Kses.escAttr(PhpValues.phpString(target)) + "\">" + name + "</a>";
        }
        html.append("<p class=\"wp-block-post-author__name\">").append(name).append("</p>");
        if (PhpValues.truthy(attributes.get("showBio"))) {
            html.append("<p class=\"wp-block-post-author__bio\">")
                    .append(author.biography())
                    .append("</p>");
        }
        return html.append("</div></div>").toString();
    }

    private static StringBuilder separate(StringBuilder classes) {
        return classes.isEmpty() ? classes : classes.append(' ');
    }

    /** PHP's {@code isset}: present and not null. */
    static boolean isSet(JsonNode value) {
        return value != null && !value.isNull();
    }
}
