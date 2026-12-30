package org.quarkword.posts.runtime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.core.PostTypeDefinition;

/**
 * WordPress's built-in post types that QuarkWord registers, with the arguments WordPress registers them with. None of
 * them has a query variable or rewrite rules of its own: posts, pages and attachments are addressed by the permalink
 * structure's own tags and query variables.
 */
public final class BuiltInPostTypes {

    private BuiltInPostTypes() {}

    public static List<PostTypeDefinition> all() {
        return List.of(
                post(),
                page(),
                attachment(),
                oembedCache(),
                block(),
                template(),
                templatePart(),
                globalStyles(),
                navigation());
    }

    private static PostTypeDefinition post() {
        return PostTypeDefinition.builder("post")
                .labels(ordered("name_admin_bar", "Post"))
                .publicly(true)
                .capabilityType("post")
                .mapMetaCap(true)
                .hierarchical(false)
                .supports(List.of(
                        "title",
                        "editor",
                        "author",
                        "thumbnail",
                        "excerpt",
                        "trackbacks",
                        "custom-fields",
                        "comments",
                        "revisions",
                        "post-formats"))
                .showInRest(true)
                .restBase("posts")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    private static PostTypeDefinition page() {
        return PostTypeDefinition.builder("page")
                .labels(ordered("name_admin_bar", "Page"))
                .publicly(true)
                .publiclyQueryable(false)
                .capabilityType("page")
                .mapMetaCap(true)
                .hierarchical(true)
                .supports(List.of(
                        "title",
                        "editor",
                        "author",
                        "thumbnail",
                        "page-attributes",
                        "custom-fields",
                        "comments",
                        "revisions"))
                .showInRest(true)
                .restBase("pages")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    private static PostTypeDefinition attachment() {
        return PostTypeDefinition.builder("attachment")
                .labels(ordered(
                        "name", "Media",
                        "name_admin_bar", "Media",
                        "add_new", "Add Media File",
                        "add_new_item", "Add Media File",
                        "edit_item", "Edit Media",
                        "view_item", "View Media File",
                        "attributes", "Attachment Attributes"))
                .publicly(true)
                .showUi(true)
                .capabilityType("post")
                .capabilities(ordered("create_posts", "upload_files"))
                .mapMetaCap(true)
                .hierarchical(false)
                .showInNavMenus(false)
                .supports(List.of("title", "author", "comments"))
                .showInRest(true)
                .restBase("media")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    private static PostTypeDefinition block() {
        return PostTypeDefinition.builder("wp_block")
                .labels(ordered(
                        "name", "Patterns",
                        "singular_name", "Pattern",
                        "add_new", "Add Pattern",
                        "add_new_item", "Add Pattern",
                        "new_item", "New Pattern",
                        "edit_item", "Edit Block Pattern",
                        "view_item", "View Pattern",
                        "view_items", "View Patterns",
                        "all_items", "All Patterns",
                        "search_items", "Search Patterns",
                        "not_found", "No patterns found.",
                        "not_found_in_trash", "No patterns found in Trash.",
                        "filter_items_list", "Filter patterns list",
                        "items_list_navigation", "Patterns list navigation",
                        "items_list", "Patterns list",
                        "item_published", "Pattern published.",
                        "item_published_privately", "Pattern published privately.",
                        "item_reverted_to_draft", "Pattern reverted to draft.",
                        "item_scheduled", "Pattern scheduled.",
                        "item_updated", "Pattern updated."))
                .publicly(false)
                .showUi(true)
                .showInMenu(false)
                .capabilityType("block")
                .capabilities(ordered(
                        "read", "edit_posts",
                        "create_posts", "publish_posts",
                        "edit_posts", "edit_posts",
                        "edit_published_posts", "edit_published_posts",
                        "delete_published_posts", "delete_published_posts",
                        "delete_posts", "delete_posts",
                        "edit_others_posts", "edit_others_posts",
                        "delete_others_posts", "delete_others_posts"))
                .mapMetaCap(true)
                .supports(List.of("title", "excerpt", "editor", "revisions", "custom-fields"))
                .showInRest(true)
                .restBase("blocks")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    /*
     * The four types below store what the site editor writes: templates, template parts, global styles and navigation
     * menus. All four are shown in REST, as in WordPress: /wp/v2/types lists them for every caller, between wp_block
     * and wp_navigation. Navigation menus are served by the posts routes; the routes of the other three belong to
     * their own controllers, which the posts routes leave them to.
     */

    private static PostTypeDefinition template() {
        return PostTypeDefinition.builder("wp_template")
                .labels(ordered(
                        "name", "Templates",
                        "singular_name", "Template",
                        "add_new", "Add Template",
                        "add_new_item", "Add Template",
                        "edit_item", "Edit Template",
                        "new_item", "New Template",
                        "view_item", "View Template",
                        "search_items", "Search Templates",
                        "not_found", "No templates found.",
                        "not_found_in_trash", "No templates found in Trash.",
                        "parent_item_colon", "Parent Template:",
                        "archives", "Template archives",
                        "insert_into_item", "Insert into template",
                        "uploaded_to_this_item", "Uploaded to this template",
                        "filter_items_list", "Filter templates list",
                        "items_list_navigation", "Templates list navigation",
                        "items_list", "Templates list",
                        "item_updated", "Template updated."))
                .description("Templates to include in your theme.")
                .publicly(false)
                .hierarchical(false)
                .showUi(false)
                .capabilityType("template")
                .capabilities(themeOptions(
                        "read",
                        "edit_posts",
                        "edit_others_posts",
                        "delete_posts",
                        "publish_posts",
                        "read_private_posts",
                        "delete_private_posts",
                        "delete_published_posts",
                        "delete_others_posts",
                        "edit_private_posts",
                        "edit_published_posts",
                        "create_posts"))
                .mapMetaCap(true)
                .supports(List.of("title", "slug", "excerpt", "editor", "revisions", "author"))
                .showInRest(true)
                .restBase("templates")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    private static PostTypeDefinition templatePart() {
        return PostTypeDefinition.builder("wp_template_part")
                .labels(ordered(
                        "name", "Template Parts",
                        "singular_name", "Template Part",
                        "add_new", "Add Template Part",
                        "add_new_item", "Add Template Part",
                        "edit_item", "Edit Template Part",
                        "new_item", "New Template Part",
                        "view_item", "View Template Part",
                        "search_items", "Search Template Parts",
                        "not_found", "No template parts found.",
                        "not_found_in_trash", "No template parts found in Trash.",
                        "parent_item_colon", "Parent Template Part:",
                        "archives", "Template part archives",
                        "insert_into_item", "Insert into template part",
                        "uploaded_to_this_item", "Uploaded to this template part",
                        "filter_items_list", "Filter template parts list",
                        "items_list_navigation", "Template parts list navigation",
                        "items_list", "Template parts list",
                        "item_updated", "Template part updated."))
                .description("Template parts to include in your templates.")
                .publicly(false)
                .hierarchical(false)
                .showUi(false)
                .capabilityType("post")
                .capabilities(themeOptions(
                        "read",
                        "edit_posts",
                        "edit_others_posts",
                        "delete_posts",
                        "publish_posts",
                        "read_private_posts",
                        "delete_private_posts",
                        "delete_published_posts",
                        "delete_others_posts",
                        "edit_private_posts",
                        "edit_published_posts",
                        "create_posts"))
                .mapMetaCap(true)
                .supports(List.of("title", "slug", "excerpt", "editor", "revisions", "author"))
                .showInRest(true)
                .restBase("template-parts")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    private static PostTypeDefinition globalStyles() {
        Map<String, String> capabilities = themeOptions(
                "edit_posts",
                "edit_others_posts",
                "delete_published_posts",
                "delete_others_posts",
                "edit_published_posts",
                "create_posts");
        capabilities.put("read", "edit_posts");
        return PostTypeDefinition.builder("wp_global_styles")
                .labels(ordered("name", "Global Styles"))
                .description("Global styles to include in themes.")
                .publicly(false)
                .hierarchical(false)
                .showUi(false)
                .capabilityType("post")
                .capabilities(capabilities)
                .mapMetaCap(true)
                .supports(List.of("title", "editor", "revisions"))
                .withoutSupport("autosave")
                .showInRest(true)
                .restBase("global-styles")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    private static PostTypeDefinition navigation() {
        return PostTypeDefinition.builder("wp_navigation")
                .labels(ordered(
                        "name", "Navigation Menus",
                        "singular_name", "Navigation Menu",
                        "add_new", "Add Navigation Menu",
                        "add_new_item", "Add Navigation Menu",
                        "edit_item", "Edit Navigation Menu",
                        "new_item", "New Navigation Menu",
                        "view_item", "View Navigation Menu",
                        "search_items", "Search Navigation Menus",
                        "not_found", "No Navigation Menu found.",
                        "not_found_in_trash", "No Navigation Menu found in Trash.",
                        "parent_item_colon", "Parent Navigation Menu:",
                        "archives", "Navigation Menu archives",
                        "insert_into_item", "Insert into Navigation Menu",
                        "uploaded_to_this_item", "Uploaded to this Navigation Menu",
                        "filter_items_list", "Filter Navigation Menu list",
                        "items_list_navigation", "Navigation Menus list navigation",
                        "items_list", "Navigation Menus list",
                        "item_updated", "Navigation Menu updated."))
                .description("Navigation menus that can be inserted into your site.")
                .publicly(false)
                .hierarchical(false)
                .showUi(true)
                .showInMenu(false)
                .showInAdminBar(false)
                .capabilityType("post")
                .capabilities(themeOptions(
                        "edit_posts",
                        "edit_others_posts",
                        "delete_posts",
                        "publish_posts",
                        "read_private_posts",
                        "delete_private_posts",
                        "delete_published_posts",
                        "delete_others_posts",
                        "edit_private_posts",
                        "edit_published_posts",
                        "create_posts"))
                .mapMetaCap(true)
                .supports(List.of("title", "editor", "revisions"))
                .showInRest(true)
                .restBase("navigation")
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    /**
     * Where an embed rendered without a post keeps its oEmbed answer ({@link org.quarkword.posts.OEmbedCachePosts}):
     * not public, no UI, no REST, the supports of an empty list (title, editor, autosave).
     */
    private static PostTypeDefinition oembedCache() {
        return PostTypeDefinition.builder("oembed_cache")
                .labels(ordered("name", "oEmbed Responses", "singular_name", "oEmbed Response"))
                .publicly(false)
                .hierarchical(false)
                .showUi(false)
                .capabilityType("post")
                .mapMetaCap(true)
                .supports(List.of())
                .showInRest(false)
                .noQueryVar()
                .rewrite(false)
                .builtIn()
                .build();
    }

    /** Each of WordPress's generic capability names given, mapped to {@code edit_theme_options}. */
    private static Map<String, String> themeOptions(String... names) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String name : names) {
            map.put(name, "edit_theme_options");
        }
        return map;
    }

    private static Map<String, String> ordered(String... keysAndValues) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
