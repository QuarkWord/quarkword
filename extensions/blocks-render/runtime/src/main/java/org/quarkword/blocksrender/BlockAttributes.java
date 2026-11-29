package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.AttributeValidator;

/**
 * WordPress's {@code prepare_attributes_for_render}: the attributes a renderer receives, from the parsed ones and the
 * type's schema (the registry's attributes of the type, supports included).
 */
public final class BlockAttributes {

    private BlockAttributes() {}

    /**
     * Each given attribute in its order: one the schema does not declare is kept as it is; a declared one is kept
     * when it is valid for its schema and dropped otherwise. Values are validated, never changed: a numeric string
     * stays a string, a {@code "false"} stays a string. Then each declared attribute still missing gets its
     * {@code default}, in schema order, when that default is present and not null. A new node; the input is left
     * alone.
     */
    public static ObjectNode prepare(BlockType type, ObjectNode attributes, ObjectNode schema) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(attributes, "attributes");
        Objects.requireNonNull(schema, "schema");
        ObjectNode prepared = attributes.objectNode();
        for (Map.Entry<String, JsonNode> attribute : attributes.properties()) {
            String name = attribute.getKey();
            JsonNode definition = schema.get(name);
            if (definition == null) {
                prepared.set(name, attribute.getValue().deepCopy());
            } else if (AttributeValidator.valid(attribute.getValue(), definition, type.name() + "." + name)) {
                prepared.set(name, attribute.getValue().deepCopy());
            }
        }
        for (Map.Entry<String, JsonNode> definition : schema.properties()) {
            String name = definition.getKey();
            if (prepared.has(name)) {
                continue;
            }
            JsonNode fallback = definition.getValue().get("default");
            if (fallback != null && !fallback.isNull()) {
                prepared.set(name, fallback.deepCopy());
            }
        }
        return prepared;
    }
}
