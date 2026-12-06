package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.UnauthorizedException;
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
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * The taxonomies WordPress registers to store which theme a template, template part or global styles post belongs to,
 * and a template part's area: registered with WordPress 7.1.3's arguments (the expected values are its
 * {@code get_taxonomy} for each), and left out of the REST API.
 */
class TemplateTaxonomiesDbTest {

    static final List<String> KEYS = List.of("wp_theme", "wp_template_part_area");

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.with(TemplateTaxonomiesDbTest.class);

    @Inject
    Taxonomies taxonomies;

    @Inject
    Terms terms;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static JsonNode wordpress() throws Exception {
        // read from the module's test resources: the application under test does not carry the file
        return new ObjectMapper()
                .readTree(Path.of("src/test/resources/wordpress-core-storage-taxonomies.json")
                        .toFile());
    }

    private static Map<String, String> texts(JsonNode object) {
        Map<String, String> map = new LinkedHashMap<>();
        // WordPress leaves a flat taxonomy's parent labels null: QuarkWord has no such label then
        object.properties().stream()
                .filter(entry -> !entry.getValue().isNull())
                .forEach(entry -> map.put(entry.getKey(), entry.getValue().textValue()));
        return map;
    }

    private static List<String> strings(JsonNode array) {
        List<String> list = new ArrayList<>();
        array.forEach(value -> list.add(value.textValue()));
        return list;
    }

    @Test
    void registered() throws Exception {
        JsonNode wordpress = wordpress();
        SoftAssertions soft = new SoftAssertions();
        for (String key : KEYS) {
            JsonNode expected = wordpress.get(key);
            TaxonomyDefinition taxonomy = taxonomies.find(key).orElseThrow();
            soft.assertThat(taxonomy.builtIn()).as(key).isTrue();
            soft.assertThat(taxonomy.objectTypes())
                    .as(key)
                    .containsExactlyElementsOf(strings(expected.get("object_type")));
            soft.assertThat(taxonomy.labels())
                    .as(key + " labels")
                    .containsExactlyEntriesOf(texts(expected.get("labels")));
            soft.assertThat(taxonomy.description())
                    .as(key)
                    .isEqualTo(expected.get("description").textValue());
            soft.assertThat(taxonomy.publicly())
                    .as(key)
                    .isEqualTo(expected.get("public").booleanValue());
            soft.assertThat(taxonomy.publiclyQueryable())
                    .as(key)
                    .isEqualTo(expected.get("publicly_queryable").booleanValue());
            soft.assertThat(taxonomy.hierarchical())
                    .as(key)
                    .isEqualTo(expected.get("hierarchical").booleanValue());
            soft.assertThat(taxonomy.showUi())
                    .as(key)
                    .isEqualTo(expected.get("show_ui").booleanValue());
            soft.assertThat(taxonomy.showInMenu())
                    .as(key)
                    .isEqualTo(expected.get("show_in_menu").booleanValue());
            soft.assertThat(taxonomy.showInNavMenus())
                    .as(key)
                    .isEqualTo(expected.get("show_in_nav_menus").booleanValue());
            soft.assertThat(taxonomy.showTagcloud())
                    .as(key)
                    .isEqualTo(expected.get("show_tagcloud").booleanValue());
            soft.assertThat(taxonomy.showInQuickEdit())
                    .as(key)
                    .isEqualTo(expected.get("show_in_quick_edit").booleanValue());
            soft.assertThat(taxonomy.showAdminColumn())
                    .as(key)
                    .isEqualTo(expected.get("show_admin_column").booleanValue());
            soft.assertThat(taxonomy.showInRest())
                    .as(key)
                    .isEqualTo(expected.get("show_in_rest").booleanValue());
            soft.assertThat(taxonomy.showInRest()).as(key).isFalse();
            // WordPress's rest_base false: no REST base
            soft.assertThat(taxonomy.restBase()).as(key).isEmpty();
            soft.assertThat(taxonomy.defaultTerm()).as(key).isEmpty();
            soft.assertThat(taxonomy.sort()).as(key).isFalse();
            // WordPress's query_var and rewrite false: no query variable, no rewrite rules
            soft.assertThat(taxonomy.queryVar()).as(key).isEmpty();
            soft.assertThat(taxonomy.rewrite()).as(key).isEmpty();
            soft.assertThat(taxonomy.capabilities())
                    .as(key + " capabilities")
                    .containsExactlyEntriesOf(texts(expected.get("cap")));
        }
        soft.assertAll();
    }

    @Test
    void registeredInWordPresssOrder() throws Exception {
        List<String> order = strings(wordpress().get("order")).stream()
                .filter(key -> taxonomies.registered(key))
                .toList();
        assertThat(taxonomies.all().stream().map(TaxonomyDefinition::key).toList())
                .containsExactlyElementsOf(order);
        assertThat(taxonomies.forType("wp_template").stream().map(TaxonomyDefinition::key))
                .containsExactly("wp_theme");
        assertThat(taxonomies.forType("wp_template_part").stream().map(TaxonomyDefinition::key))
                .containsExactly("wp_theme", "wp_template_part_area");
        assertThat(taxonomies.forType("wp_global_styles").stream().map(TaxonomyDefinition::key))
                .containsExactly("wp_theme");
    }

    @Test
    void termsCountPublishedTemplatesAndStayPrivate() throws Exception {
        SiteId site = TestData.site(dataSource);
        PostId header = TestData.post(dataSource, site, "wp_template_part", "publish", "header", "Header");
        PostId draft = TestData.post(dataSource, site, "wp_template_part", "draft", "footer", "Footer");
        TermId theme = TestData.term(dataSource, site, "wp_theme", "twentytwentyfive", "twentytwentyfive", null);
        TermId area = TestData.term(dataSource, site, "wp_template_part_area", "header", "header", null);
        Identities.onSite(site, Identities.system(), () -> {
            terms.setPostTerms(header, "wp_theme", List.of(TermRef.id(theme)), false);
            terms.setPostTerms(header, "wp_template_part_area", List.of(TermRef.id(area)), false);
            return terms.setPostTerms(draft, "wp_theme", List.of(TermRef.id(theme)), false);
        });
        assertThat(Jdbc.count(dataSource, "select count from qw_term where id = ?", theme.value()))
                .isEqualTo(1);
        assertThat(Jdbc.count(dataSource, "select count from qw_term where id = ?", area.value()))
                .isEqualTo(1);
        // neither publicly queryable nor in REST: only those who may assign the terms read them
        assertThatThrownBy(() -> Identities.onSite(site, Identities.anonymous(), () -> terms.find(theme)))
                .isInstanceOf(UnauthorizedException.class);
    }
}
