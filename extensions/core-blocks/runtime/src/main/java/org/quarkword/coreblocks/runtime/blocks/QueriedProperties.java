package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.RoleDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.Membership;
import org.quarkword.security.Memberships;
import org.quarkword.security.SiteRoles;
import org.quarkword.security.UserMeta;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * PHP's {@code ! empty( get_queried_object()->$name )}, which a navigation link reads to decide whether it is the
 * current item: whether the queried object has a property of that name (case-sensitive) whose value is not empty as
 * PHP reads it.
 *
 * <ul>
 *   <li>A post ({@code WP_Post}): {@code ID}, {@code post_date}, {@code post_date_gmt}, {@code post_modified},
 *       {@code post_modified_gmt}, {@code post_status}, {@code post_type}, {@code guid} and {@code filter} always;
 *       {@code post_author}, {@code post_parent} and {@code ancestors} when the post has one; {@code menu_order} when
 *       it is not 0; {@code post_title}, {@code post_content}, {@code post_excerpt}, {@code post_name},
 *       {@code post_password}, {@code comment_status} and {@code ping_status} when the text is not empty
 *       ({@code "0"} is); {@code post_mime_type} for an attachment; {@code comment_count}, {@code to_ping},
 *       {@code pinged} and {@code post_content_filtered} never; {@code page_template} when the
 *       {@code _wp_page_template} meta is not empty ({@code default} included); {@code post_category} and
 *       {@code tags_input} when the post's type has the taxonomy and the post has terms in it. Any other name is a meta
 *       key: its first value, when the post has the key.
 *   <li>A term ({@code WP_Term}): {@code term_id}, {@code term_taxonomy_id}, {@code taxonomy} and {@code filter}
 *       always; {@code name}, {@code slug} and {@code description} when not empty; {@code parent} and {@code count}
 *       when not 0; {@code term_group} never (QuarkWord stores no term groups, which WordPress leaves at 0). Nothing
 *       else: a term's meta is not read.
 *   <li>A user ({@code WP_User}): {@code ID}, {@code id}, {@code data}, {@code cap_key}, {@code user_login},
 *       {@code user_pass} and {@code user_registered} always; {@code display_name} and {@code user_nicename} when not
 *       empty; {@code user_email} when one is known; {@code roles} when the user has a role on the site, {@code caps},
 *       {@code allcaps} and the site's {@code wp_capabilities} (WordPress's per-site key) when the user has a role or a
 *       capability there, {@code user_level} and the site's {@code wp_user_level} when the highest {@code level_N} the
 *       user's roles and capabilities grant there is above 0; another site's {@code capabilities} and
 *       {@code user_level} keys never (no other site's membership is read while this site renders); {@code filter},
 *       {@code user_status}, {@code user_activation_key}, {@code user_firstname}, {@code user_lastname} and
 *       {@code user_url} never (QuarkWord stores no names or website); {@code description} and
 *       {@code user_description} when the biography is not empty; any other name is the user's meta of that key, and
 *       for the keys WordPress gives every user and QuarkWord does not store, WordPress's default ({@code nickname},
 *       {@code rich_editing} and the like are not empty; {@code first_name}, {@code locale} and {@code use_ssl} are).
 *   <li>A post type ({@code WP_Post_Type}) is never asked: its queried id is 0, which no link matches.
 * </ul>
 *
 * Public like the core renderers that inject it; it is not an API.
 */
@ApplicationScoped
public class QueriedProperties {

    /**
     * The meta keys WordPress gives every user with a value that is not empty ({@code nickname} defaults to the login,
     * the editor and toolbar preferences to {@code "true"}, {@code comment_shortcuts} to {@code "false"},
     * {@code admin_color} to {@code fresh}); QuarkWord does not store them, so they read as WordPress's defaults.
     */
    private static final Set<String> DEFAULT_USER_META = Set.of(
            "nickname",
            "rich_editing",
            "syntax_highlighting",
            "comment_shortcuts",
            "admin_color",
            "show_admin_bar_front");

    private final Terms terms;
    private final Taxonomies taxonomies;
    private final UserProfiles users;
    private final Memberships memberships;
    private final UserMeta userMeta;
    private final SiteContext site;
    private final SiteRoles siteRoles;

    @Inject
    public QueriedProperties(
            Terms terms,
            Taxonomies taxonomies,
            UserProfiles users,
            Memberships memberships,
            UserMeta userMeta,
            SiteContext site,
            SiteRoles siteRoles) {
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.users = Objects.requireNonNull(users, "users");
        this.memberships = Objects.requireNonNull(memberships, "memberships");
        this.userMeta = Objects.requireNonNull(userMeta, "userMeta");
        this.site = Objects.requireNonNull(site, "site");
        this.siteRoles = Objects.requireNonNull(siteRoles, "siteRoles");
    }

    /** Whether {@code queried} has the property {@code name} with a value PHP's {@code empty} reads as not empty. */
    public boolean nonEmpty(Queried queried, String name) {
        return switch (queried) {
            case Queried.Post post -> post(post.post(), name);
            case Queried.Term term ->
                terms.find(term.term(), term.taxonomy())
                        .map(found -> term(found, name))
                        .orElse(false);
            case Queried.Author author -> user(author, name);
            case Queried.PostType type -> false;
        };
    }

    private boolean post(PostSnapshot post, String name) {
        return switch (name) {
            case "ID", "post_date", "post_date_gmt", "post_modified", "post_modified_gmt", "filter" -> true;
            case "post_status" -> !phpEmpty(post.status());
            case "post_type" -> !phpEmpty(post.type());
            case "guid" -> !phpEmpty(post.guid());
            case "post_author" -> post.author().map(user -> user.value() > 0).orElse(false);
            case "post_parent", "ancestors" ->
                post.parent().map(parent -> parent.value() > 0).orElse(false);
            case "menu_order" -> post.menuOrder() != 0;
            case "post_title" -> !phpEmpty(post.title());
            case "post_content" -> !phpEmpty(post.content());
            case "post_excerpt" -> !phpEmpty(post.excerpt());
            case "post_name" -> !phpEmpty(post.slug());
            case "post_password" -> !phpEmpty(post.password());
            case "comment_status" -> !phpEmpty(post.commentStatus());
            case "ping_status" -> !phpEmpty(post.pingStatus());
            case "post_mime_type" -> post.type().equals("attachment");
            case "comment_count", "to_ping", "pinged", "post_content_filtered" -> false;
            case "page_template" -> {
                String template = firstText(post.meta("_wp_page_template"));
                yield !phpEmpty(template);
            }
            case "post_category" -> hasTerms(post, "category");
            case "tags_input" -> hasTerms(post, "post_tag");
            default -> {
                List<JsonNode> values = post.meta(name);
                yield !values.isEmpty() && PhpValues.truthy(values.get(0));
            }
        };
    }

    private boolean hasTerms(PostSnapshot post, String taxonomy) {
        boolean registered = taxonomies.forType(post.type()).stream()
                .map(TaxonomyDefinition::key)
                .anyMatch(taxonomy::equals);
        return registered && !terms.publicPostTerms(post.id(), taxonomy).isEmpty();
    }

    private static boolean term(TermSnapshot term, String name) {
        return switch (name) {
            case "term_id", "term_taxonomy_id", "taxonomy", "filter" -> true;
            case "name" -> !phpEmpty(term.name());
            case "slug" -> !phpEmpty(term.slug());
            case "description" -> !phpEmpty(term.description());
            case "parent" -> term.parent().map(parent -> parent.value() > 0).orElse(false);
            case "count" -> term.count() != 0;
            default -> false;
        };
    }

    private boolean user(Queried.Author author, String name) {
        Optional<UserProfile> profile = users.find(author.user());
        if (profile.isEmpty()) {
            return false;
        }
        return switch (name) {
            case "ID", "id", "data", "cap_key", "user_login", "user_pass", "user_registered" -> true;
            case "display_name" -> !phpEmpty(profile.get().displayName());
            case "user_nicename" -> !phpEmpty(profile.get().nicename());
            case "user_email" ->
                profile.get().email().map(email -> !phpEmpty(email)).orElse(false);
            case "description", "user_description" ->
                profile.get().bio().map(bio -> !phpEmpty(bio)).orElse(false);
            case "roles" ->
                membership(author).map(member -> !member.roles().isEmpty()).orElse(false);
            case "caps", "allcaps" -> capabilities(author);
            case "user_level" -> level(author) > 0;
            case "filter", "user_status", "user_activation_key", "user_url", "user_firstname", "user_lastname" -> false;
            default -> prefixed(author, name);
        };
    }

    /**
     * A per-site key ({@code wp_capabilities}, {@code wp_2_user_level}): the current site's capabilities and user
     * level from its membership; another site's are not read (false); any other key is the user's meta.
     */
    private boolean prefixed(Queried.Author author, String name) {
        SiteId current = site.siteId();
        if (name.equals(userMeta.siteKey(current, "capabilities"))) {
            return capabilities(author);
        }
        if (name.equals(userMeta.siteKey(current, "user_level"))) {
            return level(author) > 0;
        }
        if (otherSiteKey(name)) {
            return false;
        }
        return userMeta(author, name);
    }

    /** Whether {@code name} is {@code wp_capabilities} or {@code wp_user_level} of a site, with or without its id. */
    private static boolean otherSiteKey(String name) {
        String rest;
        if (name.startsWith("wp_")) {
            rest = name.substring(3);
        } else {
            return false;
        }
        int digits = 0;
        while (digits < rest.length() && rest.charAt(digits) >= '0' && rest.charAt(digits) <= '9') {
            digits++;
        }
        if (digits > 0 && digits < rest.length() && rest.charAt(digits) == '_') {
            rest = rest.substring(digits + 1);
        }
        return rest.equals("capabilities") || rest.equals("user_level");
    }

    private Optional<Membership> membership(Queried.Author author) {
        return memberships.find(site.siteId(), author.user());
    }

    /** Whether the user's capabilities on the current site (roles or single capabilities) are not empty. */
    private boolean capabilities(Queried.Author author) {
        return membership(author)
                .map(member ->
                        !member.roles().isEmpty() || !member.capabilities().isEmpty())
                .orElse(false);
    }

    /**
     * WordPress's user level on the current site: the highest {@code level_N} the user's roles and own capabilities
     * grant, 0 without one.
     */
    private int level(Queried.Author author) {
        Optional<Membership> member = membership(author);
        if (member.isEmpty()) {
            return 0;
        }
        int level = 0;
        for (String role : member.get().roles()) {
            Optional<RoleDefinition> definition = siteRoles.role(site.siteId(), role);
            if (definition.isPresent()) {
                level = Math.max(level, highestLevel(definition.get().capabilities()));
            }
        }
        return Math.max(level, highestLevel(member.get().capabilities()));
    }

    private static int highestLevel(Map<String, Boolean> capabilities) {
        int level = 0;
        for (Map.Entry<String, Boolean> capability : capabilities.entrySet()) {
            String key = capability.getKey();
            if (Boolean.TRUE.equals(capability.getValue())
                    && key.startsWith("level_")
                    && key.length() > 6
                    && key.length() <= 8
                    && key.substring(6).chars().allMatch(c -> c >= '0' && c <= '9')) {
                level = Math.max(level, Integer.parseInt(key.substring(6)));
            }
        }
        return level;
    }

    /** The user's meta of key {@code name}; false for a key the user meta store refuses (blank, too long, reserved). */
    private boolean userMeta(Queried.Author author, String name) {
        Optional<JsonNode> value;
        try {
            value = userMeta.get(author.user(), name);
        } catch (IllegalArgumentException refused) {
            return false;
        }
        return value.map(PhpValues::truthy).orElseGet(() -> DEFAULT_USER_META.contains(name));
    }

    private static String firstText(List<JsonNode> values) {
        return values.isEmpty() ? "" : PhpValues.phpString(values.get(0));
    }

    /** PHP's {@code empty} of a text: {@code ""} and {@code "0"}. */
    private static boolean phpEmpty(String text) {
        return text.isEmpty() || text.equals("0");
    }
}
