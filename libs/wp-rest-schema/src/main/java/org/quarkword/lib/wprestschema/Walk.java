package org.quarkword.lib.wprestschema;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The validation and the sanitizing as one walk over an explicit stack, so that a value or a schema nested as deep as
 * a JSON parser allows never deepens the Java stack: each step of WordPress's recursive functions is a frame that
 * either finishes with its answer or asks for a nested answer (a list item, a property, a sub-schema of {@code anyOf}
 * or {@code oneOf}, the enum comparison's sanitizing) and resumes with it. The order of the checks, and so every
 * answer, is that of the recursive functions it replaces.
 */
final class Walk {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final ArrayDeque<Frame> stack = new ArrayDeque<>();

    /** The answer of the frame that finished last. */
    private Object result;

    private Walk() {}

    /**
     * {@code rest_validate_value_from_schema}: null when valid, else the error.
     *
     * @throws RestSchema.Stop where WordPress stops with a PHP error
     */
    static SchemaError check(JsonNode value, JsonNode schema, String param) {
        return (SchemaError) new Walk().run(checkAny(value, schema, param));
    }

    /**
     * {@code rest_sanitize_value_from_schema}: the sanitized value, an {@link Sanitize.ErrorValue} where WordPress
     * returns an error.
     *
     * @throws Sanitize.Fatal where WordPress's sanitizing stops with a PHP error
     * @throws RestSchema.Stop where the validation of an {@code anyOf} or {@code oneOf} sub-schema stops
     */
    static JsonNode sanitize(JsonNode value, JsonNode schema, String param) {
        return (JsonNode) new Walk().run(new Node(value, schema, param));
    }

    private Object run(Frame first) {
        stack.push(first);
        while (!stack.isEmpty()) {
            try {
                stack.peek().step(this);
            } catch (Sanitize.Fatal fatal) {
                unwind(fatal);
            }
        }
        return result;
    }

    /**
     * A sanitizing error that stops PHP: the nearest enum comparison that asked for the sanitizing refuses the value
     * (README D2), else the whole walk ends with it.
     */
    private void unwind(Sanitize.Fatal fatal) {
        while (!stack.isEmpty()) {
            if (stack.pop() instanceof Check check && check.stage == Check.ENUM_RESULT) {
                throw new RestSchema.Stop(Errors.notInEnum(check.param, check.args.get("enum")));
            }
        }
        throw fatal;
    }

    private void push(Frame frame) {
        stack.push(frame);
    }

    private void finish(Object answer) {
        stack.pop();
        result = answer;
    }

    /** One step of a recursive function: it finishes, or pushes the frame whose answer it needs next. */
    private abstract static class Frame {
        abstract void step(Walk walk);
    }

    /**
     * The check against any JSON schema node: an object is a schema; a string stops WordPress with a PHP error, and
     * is refused here (README); anything else (a number, a boolean, null, a list) accepts every value, as PHP finds no
     * keyword in it.
     */
    private static Frame checkAny(JsonNode value, JsonNode schema, String param) {
        if (schema instanceof ObjectNode definition) {
            return new Check(value, definition, param);
        }
        if (schema.isTextual()) {
            throw new RestSchema.Stop(Errors.invalidSchema(param));
        }
        return new Answer(null);
    }

    /** A frame whose answer is known when it is made. */
    private static final class Answer extends Frame {
        private final Object answer;

        Answer(Object answer) {
            this.answer = answer;
        }

        @Override
        void step(Walk walk) {
            walk.finish(answer);
        }
    }

    // --- rest_validate_value_from_schema ----------------------------------------------------------------------------

    private static final class Check extends Frame {
        static final int ANY_OF = 0;
        static final int ONE_OF = 1;
        static final int TYPE = 2;
        static final int ITEMS = 3;
        static final int ARRAY_COUNTS = 4;
        static final int PROPERTIES = 5;
        static final int OBJECT_COUNTS = 6;
        static final int ENUM = 7;
        static final int ENUM_RESULT = 8;
        static final int FORMAT = 9;

        final JsonNode value;
        final String param;
        ObjectNode args;
        int stage = ANY_OF;
        boolean waiting;
        String type;
        List<JsonNode> items;
        int index;
        List<Map.Entry<String, JsonNode>> properties;
        ObjectNode declared;
        boolean hasPatterns;
        JsonNode additional;
        int objectSize;

        Check(JsonNode value, ObjectNode schema, String param) {
            this.value = value;
            this.args = schema;
            this.param = param;
        }

        @Override
        void step(Walk walk) {
            while (true) {
                switch (stage) {
                    case ANY_OF, ONE_OF -> {
                        String keyword = stage == ANY_OF ? "anyOf" : "oneOf";
                        if (!waiting) {
                            if (!Php.isSet(args, keyword)) {
                                stage++;
                                continue;
                            }
                            waiting = true;
                            walk.push(new Combine(stage == ANY_OF, value, args, param));
                            return;
                        }
                        waiting = false;
                        RestSchema.Combined match = (RestSchema.Combined) walk.result;
                        if (match.error() != null) {
                            walk.finish(match.error());
                            return;
                        }
                        args = RestSchema.withTypeOf(args, match.schema());
                        stage++;
                    }
                    case TYPE -> {
                        if (typeStep(walk)) {
                            return;
                        }
                    }
                    case ITEMS -> {
                        if (waiting) {
                            waiting = false;
                            if (walk.result != null) {
                                walk.finish(walk.result);
                                return;
                            }
                            index++;
                        }
                        if (index < items.size()) {
                            waiting = true;
                            walk.push(checkAny(items.get(index), args.get("items"), param + "[" + index + "]"));
                            return;
                        }
                        stage = ARRAY_COUNTS;
                    }
                    case ARRAY_COUNTS -> {
                        SchemaError error = RestSchema.arrayCounts(items, args, param);
                        if (error != null) {
                            walk.finish(error);
                            return;
                        }
                        stage = ENUM;
                    }
                    case PROPERTIES -> {
                        if (waiting) {
                            waiting = false;
                            if (walk.result != null) {
                                walk.finish(walk.result);
                                return;
                            }
                            index++;
                        }
                        if (propertyStep(walk)) {
                            return;
                        }
                    }
                    case OBJECT_COUNTS -> {
                        SchemaError error = RestSchema.objectCounts(objectSize, args, param);
                        if (error != null) {
                            walk.finish(error);
                            return;
                        }
                        stage = ENUM;
                    }
                    case ENUM -> {
                        JsonNode allowed = args.get("enum");
                        if (!Php.isTruthy(allowed)) {
                            stage = FORMAT;
                            continue;
                        }
                        ObjectNode enumArgs = args;
                        if (args.get("type") instanceof JsonNode types && types.isContainerNode()) {
                            enumArgs = RestSchema.shallowCopy(args);
                            enumArgs.put("type", type);
                        }
                        stage = ENUM_RESULT;
                        walk.push(new Node(value, enumArgs, param));
                        return;
                    }
                    case ENUM_RESULT -> {
                        SchemaError error = RestSchema.enumError((JsonNode) walk.result, args.get("enum"), param);
                        if (error != null) {
                            walk.finish(error);
                            return;
                        }
                        stage = FORMAT;
                    }
                    case FORMAT -> {
                        walk.finish(RestSchema.formatError(value, args, type, param));
                        return;
                    }
                    default -> throw new IllegalStateException("stage " + stage);
                }
            }
        }

        /** The type and its own keywords; true when the frame finished. */
        private boolean typeStep(Walk walk) {
            if (args.get("type") instanceof ArrayNode types) {
                for (JsonNode t : types) {
                    if (t.isContainerNode()) {
                        // WordPress stops with a PHP error on a list or a map inside a type list
                        throw new RestSchema.Stop(Errors.invalidSchema(param));
                    }
                }
            }
            type = RestSchema.resolveType(value, args);
            if (type == null) {
                walk.finish(Errors.invalidType(param, RestSchema.typeList(args.get("type"))));
                return true;
            }
            SchemaError error;
            switch (type) {
                case "array" -> {
                    if (!RestSchema.isArray(value)) {
                        walk.finish(Errors.invalidType(param, "array"));
                        return true;
                    }
                    items = RestSchema.arrayItems(value);
                    stage = Php.isSet(args, "items") ? ITEMS : ARRAY_COUNTS;
                    return false;
                }
                case "object" -> {
                    if (!RestSchema.isObject(value)) {
                        walk.finish(Errors.invalidType(param, "object"));
                        return true;
                    }
                    ObjectNode object = RestSchema.asObject(value);
                    declared = args.get("properties") instanceof JsonNode d && d.isContainerNode()
                            ? RestSchema.asObject(d)
                            : null;
                    error = RestSchema.requiredError(object, args, declared, param);
                    if (error != null) {
                        walk.finish(error);
                        return true;
                    }
                    properties = new ArrayList<>(object.properties());
                    objectSize = object.size();
                    hasPatterns = args.get("patternProperties") instanceof ObjectNode patterns && !patterns.isEmpty();
                    additional = args.get("additionalProperties");
                    stage = PROPERTIES;
                    return false;
                }
                default -> error = RestSchema.scalarError(value, args, type, param);
            }
            if (error != null) {
                walk.finish(error);
                return true;
            }
            stage = ENUM;
            return false;
        }

        /** The next property that needs a check; true when the frame waits or finished. */
        private boolean propertyStep(Walk walk) {
            for (; index < properties.size(); index++) {
                Map.Entry<String, JsonNode> property = properties.get(index);
                String key = property.getKey();
                String name = param + "[" + key + "]";
                if (declared != null && Php.isSet(declared, key)) {
                    waiting = true;
                    walk.push(checkAny(property.getValue(), declared.get(key), name));
                    return true;
                }
                if (hasPatterns || additional == null || additional.isNull()) {
                    continue;
                }
                if (additional.isBoolean()) {
                    if (!additional.booleanValue()) {
                        walk.finish(Errors.plain(
                                "rest_additional_properties_forbidden", key + " is not a valid property of Object."));
                        return true;
                    }
                } else if (additional.isContainerNode()) {
                    waiting = true;
                    walk.push(checkAny(property.getValue(), additional, name));
                    return true;
                }
            }
            stage = OBJECT_COUNTS;
            return false;
        }
    }

    /**
     * {@code rest_find_any_matching_schema} ({@code anyOf}: the first sub-schema the value is valid for) and
     * {@code rest_find_one_matching_schema} ({@code oneOf}: the only one); answers a {@link RestSchema.Combined}.
     */
    private static final class Combine extends Frame {
        final boolean any;
        final JsonNode value;
        final ObjectNode parent;
        final String param;
        final List<Map.Entry<JsonNode, JsonNode>> entries;
        final List<RestSchema.Failure> failures = new ArrayList<>();
        final List<ObjectNode> matches = new ArrayList<>();
        final List<JsonNode> positions = new ArrayList<>();
        int index;
        ObjectNode current;
        boolean waiting;

        Combine(boolean any, JsonNode value, ObjectNode parent, String param) {
            this.any = any;
            this.value = value;
            this.parent = parent;
            this.param = param;
            this.entries = RestSchema.entries(parent.get(any ? "anyOf" : "oneOf"));
        }

        @Override
        void step(Walk walk) {
            if (waiting) {
                waiting = false;
                SchemaError error = (SchemaError) walk.result;
                Map.Entry<JsonNode, JsonNode> entry = entries.get(index);
                if (error == null) {
                    if (any) {
                        walk.finish(new RestSchema.Combined(current, null));
                        return;
                    }
                    matches.add(current);
                    positions.add(entry.getKey());
                } else {
                    failures.add(new RestSchema.Failure(error, current, entry.getKey()));
                }
                index++;
            }
            if (index < entries.size()) {
                JsonNode sub = entries.get(index).getValue();
                if (RestSchema.stopsWordPress(sub, parent)) {
                    throw new RestSchema.Stop(Errors.invalidSchema(param));
                }
                current = RestSchema.inheriting(sub, parent);
                waiting = true;
                walk.push(new Check(value, current, param));
                return;
            }
            walk.finish(RestSchema.combinedAnswer(any, value, param, failures, matches, positions));
        }
    }

    // --- rest_sanitize_value_from_schema ----------------------------------------------------------------------------

    private static final class Node extends Frame {
        static final int START = 0;
        static final int ANY_OF = 1;
        static final int ONE_OF = 2;
        static final int TYPE = 3;
        static final int ITEMS = 4;
        static final int PROPERTIES = 5;

        final JsonNode schema;
        final String param;
        ObjectNode args;
        JsonNode current;
        int stage = START;
        int waiting;
        ArrayNode list;
        List<JsonNode> items;
        int index;
        List<Map.Entry<String, JsonNode>> properties;
        ObjectNode object;
        ObjectNode declared;
        boolean hasPatterns;
        JsonNode additional;

        Node(JsonNode value, JsonNode schema, String param) {
            this.current = value;
            this.schema = schema;
            this.param = param;
        }

        @Override
        void step(Walk walk) {
            while (true) {
                switch (stage) {
                    case START -> {
                        if (!(schema instanceof ObjectNode definition)) {
                            if (schema.isTextual()) {
                                // PHP cannot read a keyword of a string
                                throw new Sanitize.Fatal(Errors.invalidSchema(param));
                            }
                            walk.finish(current);
                            return;
                        }
                        args = definition;
                        stage = ANY_OF;
                    }
                    case ANY_OF, ONE_OF -> {
                        // waiting: 0 none, 1 the match, 2 the value sanitized by the match
                        String keyword = stage == ANY_OF ? "anyOf" : "oneOf";
                        if (waiting == 0) {
                            if (!Php.isSet(args, keyword)) {
                                stage++;
                                continue;
                            }
                            waiting = 1;
                            walk.push(new Combine(stage == ANY_OF, current, args, param));
                            return;
                        }
                        if (waiting == 1) {
                            RestSchema.Combined match = (RestSchema.Combined) walk.result;
                            if (match.error() != null) {
                                walk.finish(new Sanitize.ErrorValue(match.error()));
                                return;
                            }
                            args = RestSchema.withTypeOf(args, match.schema());
                            waiting = 2;
                            walk.push(new Node(current, match.schema(), param));
                            return;
                        }
                        waiting = 0;
                        current = (JsonNode) walk.result;
                        stage++;
                    }
                    case TYPE -> {
                        if (typeStep(walk)) {
                            return;
                        }
                    }
                    case ITEMS -> {
                        if (waiting == 1) {
                            waiting = 0;
                            list.add((JsonNode) walk.result);
                            index++;
                        }
                        if (index < items.size()) {
                            waiting = 1;
                            walk.push(new Node(items.get(index), args.get("items"), param + "[" + index + "]"));
                            return;
                        }
                        walk.finish(Sanitize.unique(list, args, param));
                        return;
                    }
                    case PROPERTIES -> {
                        if (waiting == 1) {
                            waiting = 0;
                            object.set(properties.get(index).getKey(), (JsonNode) walk.result);
                            index++;
                        }
                        if (propertyStep(walk)) {
                            return;
                        }
                    }
                    default -> throw new IllegalStateException("stage " + stage);
                }
            }
        }

        /** The type; true when the frame finished. */
        private boolean typeStep(Walk walk) {
            String type = Sanitize.type(current, args.get("type"), param);
            if (type == null) {
                walk.finish(NullNode.getInstance());
                return true;
            }
            switch (type) {
                case "array" -> {
                    list = NODES.arrayNode();
                    items = current instanceof Sanitize.ErrorValue ? List.of() : RestSchema.arrayItems(current);
                    if (Php.isTruthy(args.get("items"))) {
                        stage = ITEMS;
                        return false;
                    }
                    items.forEach(list::add);
                    walk.finish(Sanitize.unique(list, args, param));
                    return true;
                }
                case "object" -> {
                    object = NODES.objectNode();
                    if (!current.isContainerNode()) {
                        // the empty string, any other scalar and an error object all give an empty array
                        walk.finish(object);
                        return true;
                    }
                    properties = new ArrayList<>(RestSchema.asObject(current).properties());
                    declared = args.get("properties") instanceof JsonNode d && d.isContainerNode()
                            ? RestSchema.asObject(d)
                            : null;
                    hasPatterns = args.get("patternProperties") instanceof ObjectNode patterns && !patterns.isEmpty();
                    additional = args.get("additionalProperties");
                    stage = PROPERTIES;
                    return false;
                }
                case "null" -> walk.finish(NullNode.getInstance());
                case "integer" ->
                    walk.finish(Sanitize.integer(current instanceof Sanitize.ErrorValue ? 1 : Php.intCast(current)));
                case "number" ->
                    walk.finish(
                            DoubleNode.valueOf(current instanceof Sanitize.ErrorValue ? 1 : Php.floatCast(current)));
                case "boolean" ->
                    walk.finish(
                            BooleanNode.valueOf(current instanceof Sanitize.ErrorValue || Sanitize.toBoolean(current)));
                default -> {
                    JsonNode formatted = Sanitize.format(current, args.get("format"), param);
                    if (formatted != null) {
                        walk.finish(formatted);
                    } else if (type.equals("string")) {
                        if (current instanceof Sanitize.ErrorValue) {
                            throw new Sanitize.Fatal(Errors.invalidType(param, "string"));
                        }
                        walk.finish(TextNode.valueOf(Php.text(current)));
                    } else {
                        walk.finish(current);
                    }
                }
            }
            return true;
        }

        /** The next property that is sanitized by a schema; true when the frame waits or finished. */
        private boolean propertyStep(Walk walk) {
            for (; index < properties.size(); index++) {
                Map.Entry<String, JsonNode> property = properties.get(index);
                String key = property.getKey();
                String name = param + "[" + key + "]";
                if (declared != null && Php.isSet(declared, key)) {
                    waiting = 1;
                    walk.push(new Node(property.getValue(), declared.get(key), name));
                    return true;
                } else if (hasPatterns || additional == null || additional.isNull()) {
                    // patterns are not evaluated (README): the property is kept as it is
                    object.set(key, property.getValue());
                } else if (additional.isBoolean() && !additional.booleanValue()) {
                    continue;
                } else if (additional.isContainerNode()) {
                    waiting = 1;
                    walk.push(new Node(property.getValue(), additional, name));
                    return true;
                } else {
                    object.set(key, property.getValue());
                }
            }
            walk.finish(object);
            return true;
        }
    }
}
