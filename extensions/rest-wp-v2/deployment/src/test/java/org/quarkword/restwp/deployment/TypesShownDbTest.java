package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.specification.RequestSpecification;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.restwp.runtime.RestJson;

/**
 * The template, template part and global styles post types shown in REST as WordPress 7.1.3 shows them: listed by
 * {@code /wp/v2/types} for every caller between {@code wp_block} and {@code wp_navigation}, with WordPress's bytes per
 * context; their edit context only for callers with {@code edit_theme_options}. Their routes belong to their own
 * controllers, so the posts routes never serve them; who may open the editor does not change. Members of the main
 * site: one of each role.
 */
class TypesShownDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(TypesShownDbTest.class);

    /** The three types' items as WordPress answers them (view and embed as anyone, edit as an administrator). */
    private static final String TEMPLATE_VIEW =
            "{\"description\":\"Templates to include in your theme.\",\"hierarchical\":false,\"has_archiv"
                    + "e\":false,\"name\":\"Templates\",\"slug\":\"wp_template\",\"icon\":null,\"taxonomies\":[],\""
                    + "rest_base\":\"templates\",\"rest_namespace\":\"wp\\/v2\",\"template\":[],\"template_lock\":f"
                    + "alse,\"_links\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/type"
                    + "s\"}],\"wp:items\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/templates\"}],\"c"
                    + "uries\":[{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{rel}\",\"templated\":true}]}}";

    private static final String TEMPLATE_EDIT =
            "{\"capabilities\":{\"edit_post\":\"edit_template\",\"read_post\":\"read_template\",\"delete_"
                    + "post\":\"delete_template\",\"edit_posts\":\"edit_theme_options\",\"edit_others_posts\":\"edi"
                    + "t_theme_options\",\"delete_posts\":\"edit_theme_options\",\"publish_posts\":\"edit_theme_opt"
                    + "ions\",\"read_private_posts\":\"edit_theme_options\",\"read\":\"edit_theme_options\",\"delet"
                    + "e_private_posts\":\"edit_theme_options\",\"delete_published_posts\":\"edit_theme_options\","
                    + "\"delete_others_posts\":\"edit_theme_options\",\"edit_private_posts\":\"edit_theme_options\""
                    + ",\"edit_published_posts\":\"edit_theme_options\",\"create_posts\":\"edit_theme_options\"},\""
                    + "description\":\"Templates to include in your theme.\",\"hierarchical\":false,\"has_archive\""
                    + ":false,\"visibility\":{\"show_in_nav_menus\":false,\"show_ui\":false},\"viewable\":false,\"l"
                    + "abels\":{\"name\":\"Templates\",\"singular_name\":\"Template\",\"add_new\":\"Add Template\","
                    + "\"add_new_item\":\"Add Template\",\"edit_item\":\"Edit Template\",\"new_item\":\"New Templat"
                    + "e\",\"view_item\":\"View Template\",\"view_items\":\"View Posts\",\"search_items\":\"Search "
                    + "Templates\",\"not_found\":\"No templates found.\",\"not_found_in_trash\":\"No templates foun"
                    + "d in Trash.\",\"parent_item_colon\":\"Parent Template:\",\"all_items\":\"Templates\",\"archi"
                    + "ves\":\"Template archives\",\"attributes\":\"Post Attributes\",\"insert_into_item\":\"Insert"
                    + " into template\",\"uploaded_to_this_item\":\"Uploaded to this template\",\"featured_image\":"
                    + "\"Featured image\",\"set_featured_image\":\"Set featured image\",\"remove_featured_image\":"
                    + "\"Remove featured image\",\"use_featured_image\":\"Use as featured image\",\"filter_items_li"
                    + "st\":\"Filter templates list\",\"filter_by_date\":\"Filter by date\",\"items_list_navigation"
                    + "\":\"Templates list navigation\",\"items_list\":\"Templates list\",\"item_published\":\"Post"
                    + " published.\",\"item_published_privately\":\"Post published privately.\",\"item_reverted_to_"
                    + "draft\":\"Post reverted to draft.\",\"item_trashed\":\"Post trashed.\",\"item_scheduled\":\""
                    + "Post scheduled.\",\"item_updated\":\"Template updated.\",\"item_link\":\"Post Link\",\"item_"
                    + "link_description\":\"A link to a post.\",\"menu_name\":\"Templates\",\"name_admin_bar\":\"Te"
                    + "mplate\",\"template_name\":\"Single item: Template\"},\"name\":\"Templates\",\"slug\":\"wp_t"
                    + "emplate\",\"icon\":null,\"supports\":{\"title\":true,\"slug\":true,\"excerpt\":true,\"editor"
                    + "\":true,\"revisions\":true,\"author\":true,\"autosave\":true},\"taxonomies\":[],\"rest_base"
                    + "\":\"templates\",\"rest_namespace\":\"wp\\/v2\",\"template\":[],\"template_lock\":false,\"_l"
                    + "inks\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/types\"}],\"w"
                    + "p:items\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/templates\"}],\"curies\":["
                    + "{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{rel}\",\"templated\":true}]}}";
    private static final String TEMPLATE_EMBED =
            "{\"name\":\"Templates\",\"slug\":\"wp_template\",\"icon\":null,\"rest_base\":\"templates\","
                    + "\"rest_namespace\":\"wp\\/v2\",\"template\":[],\"template_lock\":false,\"_links\":{\"collect"
                    + "ion\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/types\"}],\"wp:items\":[{\"hre"
                    + "f\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/templates\"}],\"curies\":[{\"name\":\"wp\","
                    + "\"href\":\"https:\\/\\/api.w.org\\/{rel}\",\"templated\":true}]}}";
    private static final String TEMPLATE_PART_VIEW =
            "{\"description\":\"Template parts to include in your templates.\",\"hierarchical\":false,\"h"
                    + "as_archive\":false,\"name\":\"Template Parts\",\"slug\":\"wp_template_part\",\"icon\":null,"
                    + "\"taxonomies\":[],\"rest_base\":\"template-parts\",\"rest_namespace\":\"wp\\/v2\",\"template"
                    + "\":[],\"template_lock\":false,\"_links\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\"
                    + "/wp-json\\/wp\\/v2\\/types\"}],\"wp:items\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp"
                    + "\\/v2\\/template-parts\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{"
                    + "rel}\",\"templated\":true}]}}";
    private static final String TEMPLATE_PART_EDIT =
            "{\"capabilities\":{\"edit_post\":\"edit_post\",\"read_post\":\"read_post\",\"delete_post\":"
                    + "\"delete_post\",\"edit_posts\":\"edit_theme_options\",\"edit_others_posts\":\"edit_theme_opt"
                    + "ions\",\"delete_posts\":\"edit_theme_options\",\"publish_posts\":\"edit_theme_options\",\"re"
                    + "ad_private_posts\":\"edit_theme_options\",\"read\":\"edit_theme_options\",\"delete_private_p"
                    + "osts\":\"edit_theme_options\",\"delete_published_posts\":\"edit_theme_options\",\"delete_oth"
                    + "ers_posts\":\"edit_theme_options\",\"edit_private_posts\":\"edit_theme_options\",\"edit_publ"
                    + "ished_posts\":\"edit_theme_options\",\"create_posts\":\"edit_theme_options\"},\"description"
                    + "\":\"Template parts to include in your templates.\",\"hierarchical\":false,\"has_archive\":f"
                    + "alse,\"visibility\":{\"show_in_nav_menus\":false,\"show_ui\":false},\"viewable\":false,\"lab"
                    + "els\":{\"name\":\"Template Parts\",\"singular_name\":\"Template Part\",\"add_new\":\"Add Tem"
                    + "plate Part\",\"add_new_item\":\"Add Template Part\",\"edit_item\":\"Edit Template Part\",\"n"
                    + "ew_item\":\"New Template Part\",\"view_item\":\"View Template Part\",\"view_items\":\"View P"
                    + "osts\",\"search_items\":\"Search Template Parts\",\"not_found\":\"No template parts found.\""
                    + ",\"not_found_in_trash\":\"No template parts found in Trash.\",\"parent_item_colon\":\"Parent"
                    + " Template Part:\",\"all_items\":\"Template Parts\",\"archives\":\"Template part archives\","
                    + "\"attributes\":\"Post Attributes\",\"insert_into_item\":\"Insert into template part\",\"uplo"
                    + "aded_to_this_item\":\"Uploaded to this template part\",\"featured_image\":\"Featured image\""
                    + ",\"set_featured_image\":\"Set featured image\",\"remove_featured_image\":\"Remove featured i"
                    + "mage\",\"use_featured_image\":\"Use as featured image\",\"filter_items_list\":\"Filter templ"
                    + "ate parts list\",\"filter_by_date\":\"Filter by date\",\"items_list_navigation\":\"Template "
                    + "parts list navigation\",\"items_list\":\"Template parts list\",\"item_published\":\"Post pub"
                    + "lished.\",\"item_published_privately\":\"Post published privately.\",\"item_reverted_to_draf"
                    + "t\":\"Post reverted to draft.\",\"item_trashed\":\"Post trashed.\",\"item_scheduled\":\"Post"
                    + " scheduled.\",\"item_updated\":\"Template part updated.\",\"item_link\":\"Post Link\",\"item"
                    + "_link_description\":\"A link to a post.\",\"menu_name\":\"Template Parts\",\"name_admin_bar"
                    + "\":\"Template Part\",\"template_name\":\"Single item: Template Part\"},\"name\":\"Template P"
                    + "arts\",\"slug\":\"wp_template_part\",\"icon\":null,\"supports\":{\"title\":true,\"slug\":tru"
                    + "e,\"excerpt\":true,\"editor\":true,\"revisions\":true,\"author\":true,\"autosave\":true},\"t"
                    + "axonomies\":[],\"rest_base\":\"template-parts\",\"rest_namespace\":\"wp\\/v2\",\"template\":"
                    + "[],\"template_lock\":false,\"_links\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\/wp"
                    + "-json\\/wp\\/v2\\/types\"}],\"wp:items\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/"
                    + "v2\\/template-parts\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{rel"
                    + "}\",\"templated\":true}]}}";
    private static final String TEMPLATE_PART_EMBED =
            "{\"name\":\"Template Parts\",\"slug\":\"wp_template_part\",\"icon\":null,\"rest_base\":\"tem"
                    + "plate-parts\",\"rest_namespace\":\"wp\\/v2\",\"template\":[],\"template_lock\":false,\"_link"
                    + "s\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/types\"}],\"wp:i"
                    + "tems\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/template-parts\"}],\"curies\""
                    + ":[{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{rel}\",\"templated\":true}]}}";
    private static final String GLOBAL_STYLES_VIEW =
            "{\"description\":\"Global styles to include in themes.\",\"hierarchical\":false,\"has_archiv"
                    + "e\":false,\"name\":\"Global Styles\",\"slug\":\"wp_global_styles\",\"icon\":null,\"taxonomie"
                    + "s\":[],\"rest_base\":\"global-styles\",\"rest_namespace\":\"wp\\/v2\",\"template\":[],\"temp"
                    + "late_lock\":false,\"_links\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/w"
                    + "p\\/v2\\/types\"}],\"wp:items\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/glob"
                    + "al-styles\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{rel}\",\"temp"
                    + "lated\":true}]}}";
    private static final String GLOBAL_STYLES_EDIT =
            "{\"capabilities\":{\"edit_post\":\"edit_post\",\"read_post\":\"read_post\",\"delete_post\":"
                    + "\"delete_post\",\"edit_posts\":\"edit_theme_options\",\"edit_others_posts\":\"edit_theme_opt"
                    + "ions\",\"delete_posts\":\"delete_posts\",\"publish_posts\":\"publish_posts\",\"read_private_"
                    + "posts\":\"read_private_posts\",\"read\":\"edit_posts\",\"delete_private_posts\":\"delete_pri"
                    + "vate_posts\",\"delete_published_posts\":\"edit_theme_options\",\"delete_others_posts\":\"edi"
                    + "t_theme_options\",\"edit_private_posts\":\"edit_private_posts\",\"edit_published_posts\":\"e"
                    + "dit_theme_options\",\"create_posts\":\"edit_theme_options\"},\"description\":\"Global styles"
                    + " to include in themes.\",\"hierarchical\":false,\"has_archive\":false,\"visibility\":{\"show"
                    + "_in_nav_menus\":false,\"show_ui\":false},\"viewable\":false,\"labels\":{\"name\":\"Global St"
                    + "yles\",\"singular_name\":\"Global Styles\",\"add_new\":\"Add\",\"add_new_item\":\"Add Post\""
                    + ",\"edit_item\":\"Edit Post\",\"new_item\":\"New Post\",\"view_item\":\"View Post\",\"view_it"
                    + "ems\":\"View Posts\",\"search_items\":\"Search Posts\",\"not_found\":\"No posts found.\",\"n"
                    + "ot_found_in_trash\":\"No posts found in Trash.\",\"parent_item_colon\":null,\"all_items\":\""
                    + "Global Styles\",\"archives\":\"Global Styles\",\"attributes\":\"Post Attributes\",\"insert_i"
                    + "nto_item\":\"Insert into post\",\"uploaded_to_this_item\":\"Uploaded to this post\",\"featur"
                    + "ed_image\":\"Featured image\",\"set_featured_image\":\"Set featured image\",\"remove_feature"
                    + "d_image\":\"Remove featured image\",\"use_featured_image\":\"Use as featured image\",\"filte"
                    + "r_items_list\":\"Filter posts list\",\"filter_by_date\":\"Filter by date\",\"items_list_navi"
                    + "gation\":\"Posts list navigation\",\"items_list\":\"Posts list\",\"item_published\":\"Post p"
                    + "ublished.\",\"item_published_privately\":\"Post published privately.\",\"item_reverted_to_dr"
                    + "aft\":\"Post reverted to draft.\",\"item_trashed\":\"Post trashed.\",\"item_scheduled\":\"Po"
                    + "st scheduled.\",\"item_updated\":\"Post updated.\",\"item_link\":\"Post Link\",\"item_link_d"
                    + "escription\":\"A link to a post.\",\"menu_name\":\"Global Styles\",\"name_admin_bar\":\"Glob"
                    + "al Styles\",\"template_name\":\"Single item: Global Styles\"},\"name\":\"Global Styles\",\"s"
                    + "lug\":\"wp_global_styles\",\"icon\":null,\"supports\":{\"title\":true,\"editor\":true,\"revi"
                    + "sions\":true},\"taxonomies\":[],\"rest_base\":\"global-styles\",\"rest_namespace\":\"wp\\/v2"
                    + "\",\"template\":[],\"template_lock\":false,\"_links\":{\"collection\":[{\"href\":\"http:\\/"
                    + "\\/localhost\\/wp-json\\/wp\\/v2\\/types\"}],\"wp:items\":[{\"href\":\"http:\\/\\/localhost"
                    + "\\/wp-json\\/wp\\/v2\\/global-styles\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https:\\/\\"
                    + "/api.w.org\\/{rel}\",\"templated\":true}]}}";
    private static final String GLOBAL_STYLES_EMBED =
            "{\"name\":\"Global Styles\",\"slug\":\"wp_global_styles\",\"icon\":null,\"rest_base\":\"glob"
                    + "al-styles\",\"rest_namespace\":\"wp\\/v2\",\"template\":[],\"template_lock\":false,\"_links"
                    + "\":{\"collection\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/types\"}],\"wp:it"
                    + "ems\":[{\"href\":\"http:\\/\\/localhost\\/wp-json\\/wp\\/v2\\/global-styles\"}],\"curies\":["
                    + "{\"name\":\"wp\",\"href\":\"https:\\/\\/api.w.org\\/{rel}\",\"templated\":true}]}}";

    private static final String FORBIDDEN =
            "{\"code\":\"rest_forbidden_context\",\"message\":\"Sorry, you are not allowed to edit posts in"
                    + " this post type.\",\"data\":{\"status\":%d}}";

    private static final List<String> TYPES = List.of("wp_template", "wp_template_part", "wp_global_styles");

    static long subscriber;
    static long contributor;
    static long author;
    static long editor;
    static long administrator;

    @BeforeAll
    static void members() {
        AgroalDataSource data = Jdbc.dataSource();
        subscriber = TestData.memberOfMain(data, "subscriber").value();
        contributor = TestData.memberOfMain(data, "contributor").value();
        author = TestData.memberOfMain(data, "author").value();
        editor = TestData.memberOfMain(data, "editor").value();
        administrator = TestData.memberOfMain(data, "administrator").value();
    }

    private static RequestSpecification as(long user) {
        return Http.as(user == 0 ? null : "test-" + user);
    }

    private static JsonNode json(String text) {
        try {
            return RestJson.READER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> keys(JsonNode node) {
        List<String> keys = new ArrayList<>();
        node.fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    @Test
    void hc1TypesListTheThreeTypesInOrder() {
        // WordPress's order, without the types QuarkWord does not register (nav_menu_item and the font types)
        List<String> order = List.of(
                "post",
                "page",
                "attachment",
                "wp_block",
                "wp_template",
                "wp_template_part",
                "wp_global_styles",
                "wp_navigation");
        Map<String, String> views = Map.of(
                "wp_template",
                TEMPLATE_VIEW,
                "wp_template_part",
                TEMPLATE_PART_VIEW,
                "wp_global_styles",
                GLOBAL_STYLES_VIEW);
        Map<String, String> embeds = Map.of(
                "wp_template",
                TEMPLATE_EMBED,
                "wp_template_part",
                TEMPLATE_PART_EMBED,
                "wp_global_styles",
                GLOBAL_STYLES_EMBED);
        for (long user : new long[] {0, subscriber, contributor, author, editor, administrator}) {
            JsonNode listed = json(as(user).get("/wp-json/wp/v2/types").asString());
            assertThat(keys(listed)).as("user %d", user).isEqualTo(order);
            for (String type : TYPES) {
                assertThat(listed.get(type)).as(type).isEqualTo(json(views.get(type)));
                as(user).get("/wp-json/wp/v2/types/" + type)
                        .then()
                        .statusCode(200)
                        .body(equalTo(views.get(type)));
            }
        }
        JsonNode embedded = json(as(0).get("/wp-json/wp/v2/types?context=embed").asString());
        assertThat(keys(embedded)).isEqualTo(order);
        for (String type : TYPES) {
            assertThat(embedded.get(type)).as(type).isEqualTo(json(embeds.get(type)));
            as(0).get("/wp-json/wp/v2/types/" + type + "?context=embed")
                    .then()
                    .statusCode(200)
                    .body(equalTo(embeds.get(type)));
        }
    }

    @Test
    void hc1EditContextNeedsThemeOptions() {
        Map<String, String> edits = Map.of(
                "wp_template",
                TEMPLATE_EDIT,
                "wp_template_part",
                TEMPLATE_PART_EDIT,
                "wp_global_styles",
                GLOBAL_STYLES_EDIT);
        for (String type : TYPES) {
            String item = "/wp-json/wp/v2/types/" + type + "?context=edit";
            as(0).get(item).then().statusCode(401).body(equalTo(FORBIDDEN.formatted(401)));
            for (long user : new long[] {subscriber, contributor, author, editor}) {
                as(user).get(item).then().statusCode(403).body(equalTo(FORBIDDEN.formatted(403)));
            }
            as(administrator).get(item).then().statusCode(200).body(equalTo(edits.get(type)));
        }
        // the edit context collection skips the types the caller cannot edit
        assertThat(keys(json(
                        as(contributor).get("/wp-json/wp/v2/types?context=edit").asString())))
                .containsExactly("post", "attachment", "wp_block");
        assertThat(keys(json(as(author).get("/wp-json/wp/v2/types?context=edit").asString())))
                .containsExactly("post", "attachment", "wp_block");
        assertThat(keys(json(as(editor).get("/wp-json/wp/v2/types?context=edit").asString())))
                .containsExactly("post", "page", "attachment", "wp_block");
        JsonNode all =
                json(as(administrator).get("/wp-json/wp/v2/types?context=edit").asString());
        assertThat(keys(all))
                .containsExactly(
                        "post",
                        "page",
                        "attachment",
                        "wp_block",
                        "wp_template",
                        "wp_template_part",
                        "wp_global_styles",
                        "wp_navigation");
        for (String type : TYPES) {
            assertThat(all.get(type)).as(type).isEqualTo(json(edits.get(type)));
        }
    }

    @Test
    void hc1SupportsShowAutosave() {
        // editor brings autosave to the template types; global styles registers without it
        for (String type : List.of("wp_template", "wp_template_part")) {
            assertThat(as(administrator)
                            .get("/wp-json/wp/v2/types/" + type + "?context=edit&_fields=supports")
                            .asString())
                    .as(type)
                    .isEqualTo("{\"supports\":{\"title\":true,\"slug\":true,\"excerpt\":true,\"editor\":true,"
                            + "\"revisions\":true,\"author\":true,\"autosave\":true}}");
        }
        assertThat(as(administrator)
                        .get("/wp-json/wp/v2/types/wp_global_styles?context=edit&_fields=supports")
                        .asString())
                .isEqualTo("{\"supports\":{\"title\":true,\"editor\":true,\"revisions\":true}}");
    }

    @Test
    void postsRoutesDoNotServeTheThreeTypes() {
        String noRoute = "{\"code\":\"rest_no_route\",\"message\":\"No route was found matching the URL and"
                + " request method.\",\"data\":{\"status\":404}}";
        for (String path : List.of("/wp-json/wp/v2/templates/1", "/wp-json/wp/v2/global-styles")) {
            for (long user : new long[] {0, subscriber, contributor, administrator}) {
                as(user).get(path).then().statusCode(404).body(equalTo(noRoute));
            }
        }
        // the template collections are the templates controller's, which refuses who may not read templates
        for (String path : List.of("/wp-json/wp/v2/templates", "/wp-json/wp/v2/template-parts")) {
            as(0).get(path)
                    .then()
                    .statusCode(401)
                    .body(equalTo("{\"code\":\"rest_cannot_manage_templates\",\"message\":\"Sorry, you are not"
                            + " allowed to access the templates on this site.\",\"data\":{\"status\":401}}"));
            as(administrator).get(path).then().statusCode(200);
        }
        // a global styles id is the global styles controller's: a post that is not a global styles config is none
        for (long user : new long[] {0, subscriber, contributor, administrator}) {
            as(user).get("/wp-json/wp/v2/global-styles/1")
                    .then()
                    .statusCode(404)
                    .body(equalTo("{\"code\":\"rest_global_styles_not_found\",\"message\":\"No global styles"
                            + " config exists with that ID.\",\"data\":{\"status\":404}}"));
        }
        JsonNode routes = json(as(0).get("/wp-json/wp/v2").asString()).get("routes");
        String id = "(?P<id>([^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)[\\/\\w%-]+)";
        String parent = id.replace("(?P<id>", "(?P<parent>");
        List<String> expected = new ArrayList<>();
        for (String base : List.of("/wp/v2/templates", "/wp/v2/template-parts")) {
            expected.addAll(List.of(
                    base + "/" + parent + "/revisions",
                    base + "/" + parent + "/revisions/(?P<id>[\\d]+)",
                    base + "/" + id + "/autosaves",
                    base + "/" + parent + "/autosaves/(?P<id>[\\d]+)",
                    base,
                    base + "/lookup",
                    base + "/" + id));
        }
        assertThat(keys(routes).stream().filter(route -> route.startsWith("/wp/v2/template")))
                .containsExactlyElementsOf(expected);
        assertThat(keys(routes).stream().filter(route -> route.startsWith("/wp/v2/global-styles")))
                .hasSize(5);
    }

    @Test
    void editorOpensAsBefore() {
        // who may read the editor's registries is who may edit posts of some type: the three types, edited with
        // edit_theme_options only, add nobody
        for (String path : List.of("/wp-json/wp/v2/block-patterns/patterns", "/wp-json/wp/v2/block-types")) {
            as(author).get(path).then().statusCode(200);
            as(contributor).get(path).then().statusCode(200);
            as(subscriber).get(path).then().statusCode(403);
            as(0).get(path).then().statusCode(401);
        }
        as(subscriber)
                .get("/wp-json/wp/v2/block-patterns/patterns")
                .then()
                .body(equalTo("{\"code\":\"rest_cannot_view\",\"message\":\"Sorry, you are not allowed to view"
                        + " the registered block patterns.\",\"data\":{\"status\":403}}"));
    }
}
