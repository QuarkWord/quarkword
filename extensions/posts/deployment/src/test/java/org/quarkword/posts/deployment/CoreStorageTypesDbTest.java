package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.security.ForbiddenException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.MetaCapabilityNames;

/**
 * The types WordPress registers to store navigation menus, templates, template parts and global styles: registered
 * with WordPress 7.1.3's arguments (the expected values are its {@code get_post_type_object} for each type); the
 * navigation menus are shown in the REST API, as WordPress shows them, the other three are left out of it.
 */
class CoreStorageTypesDbTest {

    static final List<String> KEYS = List.of("wp_template", "wp_template_part", "wp_global_styles", "wp_navigation");

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(CoreStorageTypesDbTest.class);

    @Inject
    PostTypes types;

    @Inject
    Posts posts;

    @Inject
    @All
    List<MetaCapabilityNames> metaNames;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static JsonNode wordpress() throws Exception {
        // read from the module's test resources: the application under test does not carry the file
        return new ObjectMapper()
                .readTree(Path.of("src/test/resources/wordpress-core-storage-types.json")
                        .toFile());
    }

    private static Map<String, String> texts(JsonNode object) {
        Map<String, String> map = new LinkedHashMap<>();
        // WordPress leaves a flat type's parent_item_colon null: QuarkWord has no such label then
        object.properties().stream()
                .filter(entry -> !entry.getValue().isNull())
                .forEach(entry -> map.put(entry.getKey(), entry.getValue().textValue()));
        return map;
    }

    @Test
    void typesAreRegisteredAndOnlyMenusAreInRest() throws Exception {
        JsonNode wordpress = wordpress();
        SoftAssertions soft = new SoftAssertions();
        for (String key : KEYS) {
            JsonNode expected = wordpress.get(key);
            PostTypeDefinition type = types.find(key).orElseThrow();
            soft.assertThat(type.builtIn()).as(key).isTrue();
            // navigation menus have their REST routes; the others are stored only until theirs exist
            soft.assertThat(type.showInRest()).as(key).isEqualTo(key.equals("wp_navigation"));
            soft.assertThat(type.restBase())
                    .as(key)
                    .contains(expected.get("rest_base").textValue());
            soft.assertThat(type.labels()).as(key + " labels").containsExactlyEntriesOf(texts(expected.get("labels")));
            soft.assertThat(type.description())
                    .as(key)
                    .isEqualTo(expected.get("description").textValue());
            soft.assertThat(type.publicly())
                    .as(key)
                    .isEqualTo(expected.get("public").booleanValue());
            soft.assertThat(type.hierarchical())
                    .as(key)
                    .isEqualTo(expected.get("hierarchical").booleanValue());
            soft.assertThat(type.excludeFromSearch())
                    .as(key)
                    .isEqualTo(expected.get("exclude_from_search").booleanValue());
            soft.assertThat(type.publiclyQueryable())
                    .as(key)
                    .isEqualTo(expected.get("publicly_queryable").booleanValue());
            soft.assertThat(type.embeddable())
                    .as(key)
                    .isEqualTo(expected.get("embeddable").booleanValue());
            soft.assertThat(type.showUi())
                    .as(key)
                    .isEqualTo(expected.get("show_ui").booleanValue());
            soft.assertThat(type.showInMenu())
                    .as(key)
                    .isEqualTo(expected.get("show_in_menu").booleanValue());
            soft.assertThat(type.showInNavMenus())
                    .as(key)
                    .isEqualTo(expected.get("show_in_nav_menus").booleanValue());
            soft.assertThat(type.showInAdminBar())
                    .as(key)
                    .isEqualTo(expected.get("show_in_admin_bar").booleanValue());
            soft.assertThat(type.capabilityType())
                    .as(key)
                    .isEqualTo(expected.get("capability_type").textValue());
            soft.assertThat(type.mapMetaCap())
                    .as(key)
                    .isEqualTo(expected.get("map_meta_cap").booleanValue());
            soft.assertThat(type.hasArchive())
                    .as(key)
                    .isEqualTo(expected.get("has_archive").booleanValue());
            soft.assertThat(type.rewrite()).as(key).isEmpty();
            // WordPress keeps the key as query_var but never adds it to the query variables of a type that is not
            // publicly queryable; QuarkWord has no query variable for such a type
            soft.assertThat(type.queryVar()).as(key).isEmpty();
            List<String> supports = new ArrayList<>();
            expected.get("supports").forEach(feature -> supports.add(feature.textValue()));
            soft.assertThat(type.supports()).as(key + " supports").containsExactlyElementsOf(supports);
            soft.assertThat(types.capabilitiesOrPost(key).names())
                    .as(key + " capabilities")
                    .containsExactlyEntriesOf(texts(expected.get("cap")));
        }
        soft.assertAll();
    }

    @Test
    void typesFollowWordPresssRegistrationOrder() {
        assertThat(types.all())
                .extracting(PostTypeDefinition::key)
                .containsExactly(
                        "post",
                        "page",
                        "attachment",
                        "oembed_cache",
                        "wp_block",
                        "wp_template",
                        "wp_template_part",
                        "wp_global_styles",
                        "wp_navigation");
        assertThat(types.searchable()).containsExactly("post", "page", "attachment");
    }

    @Test
    void templateMetaCapabilitiesMapAsThePostOnes() {
        Map<String, String> names = new LinkedHashMap<>();
        metaNames.forEach(bean -> names.putAll(bean.metaCapabilities()));
        assertThat(names)
                .containsEntry("edit_template", "edit_post")
                .containsEntry("read_template", "read_post")
                .containsEntry("delete_template", "delete_post");
    }

    @Test
    void storingANavigationMenuNeedsEditThemeOptions() throws Exception {
        UserId editor = TestData.memberOfMain(dataSource, "editor");
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        PostChanges menu = PostChanges.builder()
                .type("wp_navigation")
                .title("Main menu")
                .content("<!-- wp:navigation-link {\"id\":100} /-->")
                .status("publish")
                .build();
        assertThatThrownBy(() -> Identities.onSite(TestData.MAIN, Identities.user(editor), () -> posts.create(menu)))
                .isInstanceOf(ForbiddenException.class);
        assertThat(Identities.onSite(TestData.MAIN, Identities.user(admin), () -> posts.create(menu))
                        .type())
                .isEqualTo("wp_navigation");
    }
}
