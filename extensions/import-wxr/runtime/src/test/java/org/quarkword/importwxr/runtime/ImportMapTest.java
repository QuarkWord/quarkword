package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class ImportMapTest {

    @Test
    void aNodeIsKeptAsItReadsBackFromItsColumn() throws Exception {
        // a mark as a step builds it: the ids are longs
        ObjectNode built = JsonNodeFactory.instance.objectNode();
        built.put("parent", 542L).put("thumbnail", 9_000_000_000L);
        built.putArray("urls").add("http://old.example.test/a.png");

        JsonNode stored = ImportMap.stored(built);

        // read back, a number that fits an int is one, and a row that held the long would differ from what it
        // stored at every flush
        JsonNode readBack = new ObjectMapper().readTree(built.toString());
        assertThat(stored).isEqualTo(readBack);
        assertThat(stored.get("parent").isInt()).isTrue();
        assertThat(stored.get("thumbnail").isLong()).isTrue();
        assertThat(built).isNotEqualTo(readBack);
        assertThat(stored.toString()).isEqualTo(built.toString());
        assertThat(ImportMap.stored(null)).isNull();
    }
}
