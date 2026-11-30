package org.quarkword.lib.wpstyleengine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The store-only path: the store holds what getStyles with the same selector and context stores. */
class StoreStylesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static String stored(StyleStores stores) {
        return StyleEngine.stylesheetFromContext(
                stores, "block-supports", StylesheetOptions.defaults().withPrettify(false));
    }

    @Test
    void storesWhatGetStylesStores() throws Exception {
        List<String> styles = List.of(
                "{\"color\":{\"text\":\"#00f\",\"background\":\"var:preset|color|accent-1\"}}",
                "{\"color\":{\"gradient\":\"linear-gradient(red,blue)\"},\"typography\":{\"fontSize\":\"12px\"}}",
                "{\"spacing\":{\"padding\":{\"top\":\"1px\",\"left\":\"var:preset|spacing|20\"}},\"border\":{\"radius\":\"2px\"}}",
                "{\"color\":{\"text\":\"red;}body{x\"}}",
                "{\"color\":{\"text\":0}}",
                "{\"color\":{\"text\":[]}}",
                "{}",
                "\"x\"",
                "[1]",
                "{\"unknown\":1}");
        for (String selector : new String[] {".a", ".a b, .a c", ".a:hover"}) {
            StyleStores viaGet = new StyleStores();
            StyleStores viaStore = new StyleStores();
            for (String text : styles) {
                JsonNode node = JSON.readTree(text);
                StyleEngine.getStyles(
                        node, StyleOptions.defaults().withSelector(selector).withContext(viaGet, "block-supports"));
                StyleEngine.storeStyles(node, selector, viaStore, "block-supports");
            }
            assertThat(stored(viaStore)).isEqualTo(stored(viaGet)).isNotEmpty();
            assertThat(viaStore.names()).isEqualTo(viaGet.names());
        }
    }

    @Test
    void nothingIsStoredWithoutDeclarationsOrSelector() throws Exception {
        StyleStores stores = new StyleStores();
        StyleEngine.storeStyles(JSON.readTree("{}"), ".a", stores, "block-supports");
        StyleEngine.storeStyles(JSON.readTree("{\"color\":{\"text\":\"red\"}}"), null, stores, "block-supports");
        StyleEngine.storeStyles(JSON.readTree("{\"color\":{\"text\":\"red\"}}"), "", stores, "block-supports");
        StyleEngine.storeStyles(JSON.readTree("{\"color\":{\"text\":\"red\"}}"), "0", stores, "block-supports");
        assertThat(stores.names()).isEmpty();
        assertThatThrownBy(() -> StyleEngine.storeStyles(
                        JSON.readTree("{\"color\":{\"text\":\"red\"}}"), " ", stores, "block-supports"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StyleEngine.storeStyles(JSON.readTree("{}"), ".a", stores, "0"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
