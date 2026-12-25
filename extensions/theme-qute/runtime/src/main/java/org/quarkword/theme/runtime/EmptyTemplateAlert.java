package org.quarkword.theme.runtime;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Viewer;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.theme.BlockTemplate;

/**
 * WordPress's empty-template alert: the box a logged-in viewer sees in place of an empty block template. It holds the
 * template's title as {@code esc_html} escapes it, WordPress's two sentences and an "Edit template" button whose
 * address is {@code get_edit_post_link} as WordPress computes it there, escaped as {@code esc_url} escapes it:
 *
 * <ul>
 *   <li>for a database template, its Site Editor address
 *       {@code wp-admin/site-editor.php?p=/wp_template/{id}&canvas=edit} (the template's id {@code urlencode}d), when
 *       the viewer may edit the template's post;
 *   <li>for a theme's template file, which has no post, the edit screen of the page's global post
 *       ({@code wp-admin/post.php?post={id}&action=edit}), when there is one and the viewer may edit it;
 *   <li>otherwise an empty address.
 * </ul>
 *
 * The Site Editor and the edit screen are not part of QuarkWord: the address is WordPress's, for parity.
 */
@ApplicationScoped
public class EmptyTemplateAlert {

    /** The style handle WordPress queues with the alert. */
    public static final String STYLE = "wp-empty-template-alert";

    private static final Kses KSES = Kses.wordPress();

    @Inject
    FrontUrls urls;

    @Inject
    PostPermissions permissions;

    /**
     * The alert for {@code template}, shown to {@code viewer} on a page whose global post is {@code globalPost}.
     */
    public String markup(BlockTemplate template, Optional<PostSnapshot> globalPost, Viewer viewer) {
        String title = template.title() == null ? "" : template.title();
        return "<div id=\"wp-empty-template-alert\">\n\t\t\t<h2>" + Kses.escAttr(title) + "</h2>\n\t\t\t<p>This page is"
                + " blank because the template is empty. You can reset or customize it in the Site Editor.</p>\n\t\t\t"
                + "<a href=\"" + KSES.escUrl(editLink(template, globalPost, viewer)) + "\" class=\"wp-element-button\">"
                + "\n\t\t\t\tEdit template\n\t\t\t</a>\n\t\t</div>";
    }

    /** {@code get_edit_post_link} for the template's post, else the global post; {@code ""} when there is none. */
    private String editLink(BlockTemplate template, Optional<PostSnapshot> globalPost, Viewer viewer) {
        SecurityIdentity identity = viewer.identity();
        if (template.wpId().isPresent()) {
            PostId row = template.wpId().get();
            if (!permissions.can(identity, "edit_post", row)) {
                return "";
            }
            String id = template.id() == null ? "" : template.id();
            return urls.admin(
                    "site-editor.php?p=/wp_template/" + PhpUrls.urlencode(PhpUrls.bytes(id)) + "&canvas=edit");
        }
        if (globalPost.isEmpty()
                || !permissions.can(identity, "edit_post", globalPost.get().id())) {
            return "";
        }
        return urls.admin("post.php?post=" + globalPost.get().id().value() + "&action=edit");
    }
}
