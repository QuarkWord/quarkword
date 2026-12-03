package org.quarkword.lib.wprestschema;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The validator's answers. The full set of WordPress's answers, messages included, is the case file
 * ({@link RecordedCasesTest}); these tables keep the shapes readable by family.
 */
class RestSchemaTest {

    /**
     * WordPress's answers ({@code rest_validate_value_from_schema} with php on the 7.1.3 tree), carried over from the
     * render pipeline's attribute validator: a value and its schema, accepted or refused.
     */
    @Test
    void acceptsAndRefusesAsWordPress() {
        // strings
        valid("\"\"", "{\"type\":\"string\"}");
        invalid("null", "{\"type\":\"string\"}");
        invalid("1.0", "{\"type\":\"string\"}");
        invalid("\"\u00e9\"", "{\"type\":\"string\",\"minLength\":2}");
        valid("\"\u00e9\u00e9\"", "{\"type\":\"string\",\"minLength\":2}");
        invalid("\"\u00e9\u00e9\u00e9\"", "{\"type\":\"string\",\"maxLength\":2}");
        valid("\"a\\uD83D\\uDE00\"", "{\"type\":\"string\",\"maxLength\":2}");
        invalid("\"a\\uD83D\\uDE00\"", "{\"type\":\"string\",\"maxLength\":1}");
        // booleans
        for (String ok : List.of("\"TRUE\"", "\"True\"", "0", "\"0\"", "true", "\"false\"")) {
            valid(ok, "{\"type\":\"boolean\"}");
        }
        for (String bad : List.of("\"yes\"", "1.0", "2", "\"\"", "null")) {
            invalid(bad, "{\"type\":\"boolean\"}");
        }
        // integers
        for (String ok : List.of("\"7.0\"", "\" 7\"", "\"7 \"", "\"1e2\"", "-0.0", "\"-3\"", "\"+3\"", "1.0e20", "7")) {
            valid(ok, "{\"type\":\"integer\"}");
        }
        for (String bad : List.of("\"0x1A\"", "true", "\".5\"", "\"7.5\"", "\"\"", "null", "1.5")) {
            invalid(bad, "{\"type\":\"integer\"}");
        }
        // numbers
        for (String ok : List.of(
                "\"1e2\"",
                "\" 1\"",
                "\"1 \"",
                "\".5\"",
                "\"5.\"",
                "\"1\\n\"",
                "\"\\n1\"",
                "\"\\t1\"",
                "\"1\\t\"",
                "\"\\u000b1\"",
                "\"1\\f\"",
                "2.5")) {
            valid(ok, "{\"type\":\"number\"}");
        }
        for (String bad : List.of("\"abc\"", "true", "\"\"", "\"inf\"", "\"0x10\"", "\"1_000\"")) {
            invalid(bad, "{\"type\":\"number\"}");
        }
        invalid("1", "{\"type\":\"integer\",\"minimum\":2}");
        valid("2", "{\"type\":\"integer\",\"minimum\":2}");
        valid("\"3\"", "{\"type\":\"integer\",\"minimum\":2}");
        invalid("2", "{\"type\":\"integer\",\"maximum\":2,\"exclusiveMaximum\":true}");
        valid("1", "{\"type\":\"integer\",\"maximum\":2,\"exclusiveMaximum\":true}");
        invalid("5", "{\"type\":\"integer\",\"minimum\":5,\"exclusiveMinimum\":true}");
        valid("5", "{\"type\":\"number\",\"maximum\":5}");
        invalid("5.5", "{\"type\":\"number\",\"maximum\":5}");
        valid("1.5", "{\"type\":\"number\",\"multipleOf\":0.5}");
        invalid("1.2", "{\"type\":\"number\",\"multipleOf\":0.5}");
        valid("\"2\"", "{\"type\":\"number\",\"multipleOf\":0.5}");
        invalid("0.3", "{\"type\":\"number\",\"multipleOf\":0.1}");
        valid("0.2", "{\"type\":\"number\",\"multipleOf\":0.1}");
        invalid("1.0", "{\"type\":\"number\",\"multipleOf\":0.1}");
        valid("\"4.5\"", "{\"type\":\"number\",\"multipleOf\":1.5}");
        // enums compare the value converted to the type
        valid("\"1\"", "{\"type\":\"integer\",\"enum\":[1,2]}");
        valid("1.0", "{\"type\":\"integer\",\"enum\":[1,2]}");
        invalid("\"3\"", "{\"type\":\"integer\",\"enum\":[1,2]}");
        valid("\" 2\"", "{\"type\":\"integer\",\"enum\":[2]}");
        valid("\"2.0\"", "{\"type\":\"integer\",\"enum\":[2]}");
        valid("\"1e1\"", "{\"type\":\"integer\",\"enum\":[10]}");
        invalid("2", "{\"type\":\"integer\",\"enum\":[\"2\"]}");
        valid("2", "{\"type\":\"integer\",\"enum\":[2.0]}");
        valid("\"true\"", "{\"type\":\"boolean\",\"enum\":[true]}");
        valid("1", "{\"type\":\"boolean\",\"enum\":[true]}");
        invalid("false", "{\"type\":\"boolean\",\"enum\":[true]}");
        valid("\"0\"", "{\"type\":\"boolean\",\"enum\":[false]}");
        valid("\"FALSE\"", "{\"type\":\"boolean\",\"enum\":[false]}");
        valid("\"1\"", "{\"type\":\"string\",\"enum\":[\"a\",\"1\"]}");
        invalid("1", "{\"type\":\"string\",\"enum\":[\"a\",\"1\"]}");
        invalid("\"1\"", "{\"type\":\"number\",\"enum\":[\"1\"]}");
        invalid("\"x\"", "{\"type\":\"string\",\"enum\":[\"X\"]}");
        valid("\"a\"", "{\"enum\":[\"a\"]}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"enum\":[{\"a\":1}]}");
        invalid("{\"a\":1}", "{\"type\":\"object\",\"enum\":[{\"a\":\"1\"}]}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"enum\":[{\"a\":1.0}]}");
        valid("[1,2]", "{\"type\":\"array\",\"enum\":[[1,2]]}");
        invalid("[1,2]", "{\"type\":\"array\",\"enum\":[[2,1]]}");
        valid("\"1,2\"", "{\"type\":\"array\",\"enum\":[[\"1\",\"2\"]]}");
        valid("\"1,2\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"enum\":[[1,2]]}");
        valid("null", "{\"type\":\"null\",\"enum\":[null]}");
        // type lists: the first type the value fits decides
        String menum = "{\"type\":[\"string\",\"boolean\"],\"enum\":[\"all\",\"insert\",false]}";
        valid("false", menum);
        invalid("\"false\"", menum);
        valid("\"all\"", menum);
        invalid("\"nope\"", menum);
        invalid("true", menum);
        valid("0", menum);
        invalid("true", "{\"type\":[\"boolean\",\"string\"],\"enum\":[\"true\"]}");
        invalid("\"true\"", "{\"type\":[\"boolean\",\"string\"],\"enum\":[\"true\"]}");
        valid("\"true\"", "{\"type\":[\"boolean\",\"string\"],\"enum\":[true]}");
        valid("\"\"", "{\"type\":[\"object\",\"string\"],\"enum\":[\"\"]}");
        valid("[\"a\"]", "{\"type\":[\"array\",\"string\"]}");
        valid("\"x\"", "{\"type\":[\"string\",\"boolean\"]}");
        valid("1", "{\"type\":[\"string\",\"boolean\"]}");
        invalid("null", "{\"type\":[\"string\",\"boolean\"]}");
        valid("\"x\"", "{\"type\":\"bogus\"}");
        valid("\"x\"", "{\"type\":[\"bogus\",\"integer\"]}");
        invalid("\"x\"", "{\"type\":[]}");
        // objects
        valid("\"\"", "{\"type\":\"object\"}");
        invalid("\"x\"", "{\"type\":\"object\"}");
        invalid("1", "{\"type\":\"object\"}");
        invalid("null", "{\"type\":\"object\"}");
        valid("{\"a\":null}", "{\"type\":\"object\"}");
        String props = "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}}}";
        invalid("{\"a\":\"x\"}", props);
        valid("{\"a\":1,\"b\":\"z\"}", props);
        valid("{\"a\":\"1\"}", props);
        invalid("[]", "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"required\":[\"a\"]}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"required\":[\"a\"]}");
        invalid(
                "{\"a\":1}",
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\",\"required\":true},\"b\":{\"type\":\"integer\",\"required\":true}}}");
        invalid("{\"z\":\"q\"}", "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"integer\"}}");
        valid("{\"z\":3}", "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"integer\"}}");
        invalid(
                "{\"a\":1,\"b\":2}",
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"additionalProperties\":false}");
        invalid("[]", "{\"type\":\"object\",\"minProperties\":1}");
        invalid("\"\"", "{\"type\":\"object\",\"minProperties\":1}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"minProperties\":1}");
        invalid("{\"a\":1}", "{\"type\":\"object\",\"maxProperties\":0}");
        // arrays
        for (String ok : List.of(
                "\"a,b\"", "\"a\"", "\"\"", "1", "[1,[2]]", "{\"1\":\"a\",\"3\":\"b\"}", "{\"0\":\"a\",\"1\":\"b\"}")) {
            valid(ok, "{\"type\":\"array\"}");
        }
        invalid("null", "{\"type\":\"array\"}");
        invalid("{\"x\":\"a\"}", "{\"type\":\"array\"}");
        valid("[1,\"2\"]", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("[1,\"x\"]", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        valid("[]", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("\"1,x\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        valid("\"1\\t2\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("\"1;2\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("[]", "{\"type\":\"array\",\"minItems\":1}");
        valid("[0]", "{\"type\":\"array\",\"minItems\":1}");
        invalid("\"a, b  c\"", "{\"type\":\"array\",\"maxItems\":2}");
        valid("\"a, b  c\"", "{\"type\":\"array\",\"maxItems\":3}");
        invalid("[1,1]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,\"1\"]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,1.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,2]", "{\"type\":\"array\",\"uniqueItems\":true}");
        invalid("[[1],[1]]", "{\"type\":\"array\",\"uniqueItems\":true}");
        invalid("[{\"a\":1,\"b\":2},{\"b\":2,\"a\":1}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        // null
        valid("null", "{\"type\":\"null\"}");
        for (String bad : List.of("\"\"", "0", "\"null\"")) {
            invalid(bad, "{\"type\":\"null\"}");
        }
        // formats
        for (String ok : List.of("\"#fff\"", "\"#FFF\"", "\"#ffffff\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"hex-color\"}");
        }
        for (String bad : List.of("\"red\"", "\"\"", "\"#fffffff\"", "\"#ff\"", "\"fff\"", "\"#ggg\"", "\" #fff\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"hex-color\"}");
        }
        for (String ok : List.of(
                "\"2020-01-01T00:00:00Z\"",
                "\"2020-01-01 00:00:00\"",
                "\"2020-01-01T00:00:00\"",
                "\"2020-01-01T00:00:00+02:00\"",
                "\"2020-01-01T00:00:00.123Z\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"date-time\"}");
        }
        for (String bad : List.of(
                "\"x\"",
                "\"2020-01-01t00:00:00z\"",
                "\"2020-13-01T00:00:00Z\"",
                "\"2020-01-01T25:00:00Z\"",
                "\"2020-1-1T00:00:00Z\"",
                "\"20200101T000000Z\"",
                "\"2020-01-01T00:00:00-0200\"",
                "\"2020-01-01T00:00Z\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"date-time\"}");
        }
        for (String ok : List.of(
                "\"123e4567-e89b-12d3-a456-426614174000\"",
                "\"123e4567-e89b-02d3-a456-426614174000\"",
                "\"00000000-0000-0000-0000-000000000000\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"uuid\"}");
        }
        for (String bad : List.of(
                "\"x\"",
                "\"123E4567-E89B-12D3-A456-426614174000\"",
                "\"123e4567e89b12d3a456426614174000\"",
                "\"{123e4567-e89b-12d3-a456-426614174000}\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"uuid\"}");
        }
        for (String ok : List.of("\"1.2.3.4\"", "\"::1\"", "\"2001:db8::1\"", "\"01.2.3.4\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"ip\"}");
        }
        for (String bad : List.of("\"x\"", "\"1.2.3\"", "\"256.1.1.1\"", "\"1.2.3.4 \"", "\"\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"ip\"}");
        }
        for (String ok : List.of(
                "\"a@b.co\"",
                "\"a.b@c.de\"",
                "\"a..b@c.de\"",
                "\".a@c.de\"",
                "\"a@c.d-e\"",
                "\"A@B.CO\"",
                "\"x@yz.ab\"",
                "\"a+b@c.de\"",
                "\"a@b.c.d\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"email\"}");
        }
        for (String bad : List.of(
                "\"a\"",
                "\"a@b\"",
                "\"a@-c.de\"",
                "\"a@c-.de\"",
                "\"a b@c.de\"",
                "\"a@c..de\"",
                "\"a@c.de.\"",
                "\"a@localhost\"",
                "\"1@2.3\"",
                "\"a@b.c\"",
                "\"ab@cd\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"email\"}");
        }
        for (String ok :
                List.of("\"http://x\"", "\"not a url\"", "\"\"", "\"javascript:alert(1)\"", "\"http://x y\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"uri\"}");
        }
        for (String ok : List.of("\"plain\"", "\"a<b>c\"", "\"<b>x</b>\"", "\"a\\nb\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"text-field\"}");
            valid(ok, "{\"type\":\"string\",\"format\":\"textarea-field\"}");
        }
        // anyOf / oneOf
        valid("1", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"enum\":[\"x\"]}]}");
        valid("\"x\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"enum\":[\"x\"]}]}");
        invalid("\"y\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"enum\":[\"x\"]}]}");
        invalid("1", "{\"type\":\"integer\",\"anyOf\":[{\"minimum\":5}]}");
        invalid("1", "{\"anyOf\":[{\"type\":\"integer\",\"minimum\":5},{\"type\":\"string\"}]}");
        valid("1", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]}");
        invalid("\"1\"", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]}");
        invalid("true", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]}");
        invalid("7", "{\"oneOf\":[{\"type\":\"integer\",\"minimum\":5},{\"type\":\"integer\",\"maximum\":9}]}");
        valid("7", "{\"oneOf\":[{\"type\":\"integer\",\"minimum\":5},{\"type\":\"string\"}]}");
        // --- hostile schema shapes (a)-(k), each pair recorded with php on WordPress 7.1.3
        // (a) a type list with a name that is not built in accepts what fits nothing listed; built-in names only refuse
        // it
        valid("\"x\"", "{\"type\":[\"integer\",\"bogus\"]}");
        valid("[1]", "{\"type\":[\"integer\",\"bogus\"]}");
        valid("\"x\"", "{\"type\":[\"bogus\"]}");
        invalid("true", "{\"type\":[\"integer\",\"string\"]}");
        valid("\"x\"", "{\"type\":[\"integer\",\"bogus\"],\"enum\":[\"x\"]}");
        invalid("\"x\"", "{\"type\":[\"integer\",\"bogus\"],\"enum\":[\"y\"]}");
        invalid("\"zzz\"", "{\"type\":[\"integer\",\"bogus\"],\"format\":\"hex-color\"}");
        valid("\"#fff\"", "{\"type\":[\"integer\",\"bogus\"],\"format\":\"hex-color\"}");
        valid("\"zzz\"", "{\"type\":[\"integer\",\"bogus\"],\"maxLength\":1}");
        valid("\"1\"", "{\"type\":[\"bogus\",\"integer\"],\"enum\":[1]}");
        invalid("\"1\"", "{\"type\":[\"bogus\",\"integer\"],\"enum\":[\"1\"]}");
        // (b) anyOf takes the first match and oneOf the only one; a sub-schema inherits only the type; the parent's
        // keywords follow
        invalid("\"123\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"maxLength\":2}");
        valid("\"12\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"maxLength\":2}");
        valid("123", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"maxLength\":2}");
        invalid("1", "{\"type\":\"integer\",\"anyOf\":[{\"minimum\":5}]}");
        valid("7", "{\"type\":\"integer\",\"anyOf\":[{\"minimum\":5}]}");
        valid("1", "{\"anyOf\":[{\"minimum\":5}]}");
        invalid("7", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"number\"}]}");
        valid("7.5", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"number\"}]}");
        invalid("\"ab\"", "{\"oneOf\":[{\"type\":\"string\",\"maxLength\":2},{\"type\":\"string\",\"minLength\":2}]}");
        valid("\"a\"", "{\"oneOf\":[{\"type\":\"string\",\"maxLength\":2},{\"type\":\"string\",\"minLength\":2}]}");
        invalid("1", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"enum\":[\"1\"]}");
        valid("\"1\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"enum\":[\"1\"]}");
        valid("\"1\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}],\"enum\":[1]}");
        invalid("\"1\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}],\"enum\":[\"1\"]}");
        invalid("\"7\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}],\"minimum\":8}");
        valid("\"7\"", "{\"anyOf\":[{\"type\":\"string\",\"enum\":[\"7\"]},{\"type\":\"integer\"}],\"minimum\":8}");
        invalid("3", "{\"type\":\"integer\",\"oneOf\":[{\"minimum\":5},{\"maximum\":2}]}");
        invalid("7", "{\"type\":\"integer\",\"oneOf\":[{\"minimum\":5},{\"maximum\":9}]}");
        invalid("\"zzz\"", "{\"anyOf\":[{\"type\":\"string\"}],\"format\":\"hex-color\"}");
        valid(
                "[\"1\"]",
                "{\"type\":\"array\",\"items\":{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]},\"enum\":[[1]]}");
        // (c) an empty enum is skipped (PHP empty: [], null, false, 0, "0"); a non-empty enum that is no list refuses;
        // a map's values count
        valid("\"x\"", "{\"type\":\"string\",\"enum\":[]}");
        invalid("\"x\"", "{\"type\":\"string\",\"enum\":\"abc\"}");
        invalid("\"abc\"", "{\"type\":\"string\",\"enum\":\"abc\"}");
        valid("\"x\"", "{\"enum\":\"0\"}");
        valid("\"x\"", "{\"enum\":0}");
        valid("\"x\"", "{\"enum\":false}");
        invalid("\"x\"", "{\"enum\":true}");
        invalid("\"x\"", "{\"enum\":1}");
        valid("\"x\"", "{\"enum\":{\"a\":\"x\"}}");
        invalid("\"abc\"", "{\"enum\":{\"a\":\"x\"}}");
        valid("null", "{\"enum\":[null]}");
        // (d) a format is checked without a type and with a type that is not built in, never with another built-in type
        valid("\"12345678-1234-1234-1234-123456789abc\"", "{\"format\":\"uuid\"}");
        invalid("\"1.2.3.4\"", "{\"format\":\"uuid\"}");
        invalid("\"x\"", "{\"type\":\"rich-text\",\"format\":\"ip\"}");
        valid("\"1.2.3.4\"", "{\"type\":\"rich-text\",\"format\":\"ip\"}");
        invalid("1", "{\"format\":\"hex-color\"}");
        invalid("null", "{\"format\":\"email\"}");
        invalid("1.5", "{\"format\":\"uuid\"}");
        invalid("[1]", "{\"format\":\"uuid\"}");
        valid("true", "{\"type\":\"boolean\",\"format\":\"email\"}");
        valid("1", "{\"type\":\"integer\",\"format\":\"hex-color\"}");
        valid("1", "{\"type\":[\"bogus\",\"integer\"],\"format\":\"uuid\"}");
        invalid("\"1.2.3.4\"", "{\"type\":[\"bogus\",\"integer\"],\"format\":\"uuid\"}");
        invalid("\"\"", "{\"format\":\"hex-color\"}");
        valid("\"12345678-1234-1234-1234-123456789abc\"", "{\"type\":null,\"format\":\"uuid\"}");
        // the type-error shapes: WordPress's format functions take only strings (ip: anything but a string), QuarkWord
        // refuses
        invalid("[1]", "{\"format\":\"hex-color\"}"); // a PHP type error in WordPress (README, D2)
        invalid(
                "{\"a\":1}",
                "{\"type\":\"rich-text\",\"format\":\"date-time\"}"); // a PHP type error in WordPress (README, D2)
        invalid("[1]", "{\"format\":\"email\"}"); // a PHP type error in WordPress (README, D2)
        invalid("[1]", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (README, D2)
        invalid("true", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (README, D2)
        invalid("1", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (README, D2)
        invalid("null", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (README, D2)
        invalid("[1]", "{\"format\":\"hex-color\",\"enum\":[\"\"]}"); // a PHP type error in WordPress (README, D2)
        invalid("[1]", "{\"format\":\"uri\",\"enum\":[\"\"]}"); // a PHP type error in WordPress (README, D2)
        // (e) multipleOf 0 refuses every number (fmod gives NAN)
        invalid("2", "{\"type\":\"number\",\"multipleOf\":0}");
        invalid("0", "{\"type\":\"integer\",\"multipleOf\":0}");
        invalid("\"4\"", "{\"type\":\"number\",\"multipleOf\":0.0}");
        valid("4", "{\"type\":\"number\",\"multipleOf\":-2}");
        valid("4", "{\"type\":\"number\",\"multipleOf\":\"2\"}");
        valid("4", "{\"type\":\"number\",\"multipleOf\":null}");
        invalid("4", "{\"type\":\"number\",\"multipleOf\":false}");
        // (f) only PHP integer keys make a map an array: 0 or -?[1-9][0-9]* within 64 bits
        invalid("{\"01\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"1.5\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\" 1\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"-0\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"00\":\"a\"}", "{\"type\":\"array\"}");
        valid("{\"-1\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"9223372036854775808\":\"a\"}", "{\"type\":\"array\"}");
        valid("{\"9223372036854775807\":\"a\"}", "{\"type\":\"array\"}");
        valid("{\"1\":\"a\",\"3\":\"b\"}", "{\"type\":\"array\"}");
        valid("{\"1\":\"a\",\"3\":\"b\"}", "{\"type\":\"array\",\"enum\":[[\"a\",\"b\"]]}");
        invalid("{\"1\":\"a\"}", "{\"type\":\"object\",\"enum\":[[\"a\"]]}");
        valid("{\"0\":\"a\"}", "{\"type\":\"object\",\"enum\":[[\"a\"]]}");
        valid("{\"01\":\"a\"}", "{\"type\":\"object\",\"enum\":[{\"01\":\"a\"}]}");
        invalid("[[\"a\",\"b\"],{\"0\":\"a\",\"1\":\"b\"}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        invalid("[{\"1\":\"a\",\"0\":\"b\"},{\"0\":\"b\",\"1\":\"a\"}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[{\"0\":\"a\"},{\"1\":\"a\"}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[-0.0,0.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[0,-0.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,1.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        // (g) a $ anchor matches before one final line feed: hex colours, UUIDs, IPv4 addresses, date-times and email
        // local parts
        valid("\"#fff\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\"}");
        invalid("\"#fff\\n\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\"}");
        invalid("\"#fff\\r\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\"}");
        valid("\"12345678-1234-1234-1234-123456789abc\\n\"", "{\"type\":\"string\",\"format\":\"uuid\"}");
        valid("\"1.2.3.4\\n\"", "{\"type\":\"string\",\"format\":\"ip\"}");
        invalid("\"::1\\n\"", "{\"type\":\"string\",\"format\":\"ip\"}");
        valid("\"2020-01-01T00:00:00Z\\n\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"a\\n@b.co\"", "{\"type\":\"string\",\"format\":\"email\"}");
        invalid("\"a@b.co\\n\"", "{\"type\":\"string\",\"format\":\"email\"}");
        invalid("\"a@b\\n.co\"", "{\"type\":\"string\",\"format\":\"email\"}");
        invalid("\"a\\t@b.co\"", "{\"type\":\"string\",\"format\":\"email\"}");
        // (h) date-time is what rest_parse_date's pattern and strtotime take
        valid("\"2020-01-01t00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00z\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T00:00:00+99\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+99:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T00:00:00+24:59\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+25:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+00:60\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+0200\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+2:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-00-00T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2021-02-31T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-32T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-13-01T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T24:59:59\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T25:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T23:60:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T23:59:60\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:61\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T00:00:00.123456789123Z\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00.Z\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"0000-00-00T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        // (i) the enum compares the value sanitised by its format (sanitize_text_field, sanitize_textarea_field,
        // sanitize_hex_color, sanitize_url)
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\" 7\"]}");
        valid("\" 7\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"7\"]}");
        valid("\"a   b\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"a b\"]}");
        valid("\"a\\nb\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"a b\"]}");
        valid("\"a\\nb\"", "{\"type\":\"string\",\"format\":\"textarea-field\",\"enum\":[\"a\\nb\"]}");
        invalid("\"a\\nb\"", "{\"type\":\"string\",\"format\":\"textarea-field\",\"enum\":[\"a b\"]}");
        valid("\"<b>x</b>\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"x\"]}");
        valid("\"a%20b\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"ab\"]}");
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"email\",\"enum\":[\"7\"]}");
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"uuid\",\"enum\":[\"7\"]}");
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"bogus\",\"enum\":[\"7\"]}");
        valid("\" 7\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"http://7\"]}");
        valid("\"x.y\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"http://x.y\"]}");
        valid("\"http://x.y/a b\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"http://x.y/a%20b\"]}");
        invalid("\"javascript:alert(1)\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"alert(1)\"]}");
        invalid("\"zzz\"", "{\"type\":\"string\",\"format\":\"hex-color\",\"enum\":[\"\"]}");
        invalid("\"\"", "{\"type\":\"string\",\"format\":\"hex-color\",\"enum\":[\"\"]}");
        valid("\"#fff\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\",\"enum\":[\"#fff\\n\"]}");
        invalid("\" a@b.co \"", "{\"type\":\"string\",\"format\":\"email\",\"enum\":[\"a@b.co\"]}");
        invalid(
                "\" 2020-01-01T00:00:00Z\"",
                "{\"type\":\"string\",\"format\":\"date-time\",\"enum\":[\"2020-01-01T00:00:00Z\"]}");
        valid("[1]", "{\"format\":\"text-field\",\"enum\":[\"\"]}");
        valid("1", "{\"format\":\"text-field\",\"enum\":[\"1\"]}");
        valid("true", "{\"type\":\"rich-text\",\"format\":\"text-field\",\"enum\":[\"1\"]}");
        invalid("true", "{\"type\":\"rich-text\",\"format\":\"text-field\",\"enum\":[1]}");
        // (j) the required list wins over the per-property flag, which counts only without a list and only as true
        valid(
                "{\"a\":1}",
                "{\"type\":\"object\",\"required\":[\"a\"],\"properties\":{\"a\":{\"type\":\"integer\"},\"b\":{\"type\":\"integer\",\"required\":true}}}");
        valid(
                "{}",
                "{\"type\":\"object\",\"required\":[],\"properties\":{\"b\":{\"type\":\"integer\",\"required\":true}}}");
        invalid(
                "{}",
                "{\"type\":\"object\",\"required\":true,\"properties\":{\"b\":{\"type\":\"integer\",\"required\":true}}}");
        invalid("{}", "{\"type\":\"object\",\"properties\":{\"b\":{\"type\":\"integer\",\"required\":true}}}");
        valid("{}", "{\"type\":\"object\",\"properties\":{\"b\":{\"required\":1}}}");
        invalid("{}", "{\"type\":\"object\",\"required\":null,\"properties\":{\"b\":{\"required\":true}}}");
        invalid("{}", "{\"type\":\"object\",\"required\":{\"x\":\"a\"}}");
        valid("{\"a\":null}", "{\"type\":\"object\",\"required\":[\"a\"]}");
        // (k) an integer beyond 64 bits is a float in PHP: no boolean, an integer and a number; (int) wraps it for the
        // enum
        invalid("18446744073709551617", "{\"type\":\"boolean\"}");
        valid("18446744073709551617", "{\"type\":\"integer\"}");
        valid("18446744073709551617", "{\"type\":\"number\"}");
        invalid("9223372036854775808", "{\"type\":\"boolean\"}");
        invalid("9223372036854775807", "{\"type\":\"boolean\"}");
        valid("\"18446744073709551617\"", "{\"type\":\"integer\"}");
        valid("18446744073709551616", "{\"type\":\"integer\",\"enum\":[0]}");
        invalid("18446744073709551616", "{\"type\":\"integer\",\"enum\":[1]}");
        invalid("1e+20", "{\"type\":\"integer\",\"enum\":[-8446744073709551616]}");
        valid("9223372036854775808", "{\"type\":\"integer\",\"minimum\":1}");
        invalid("18446744073709551617", "{\"type\":\"string\"}");
        valid("18446744073709551617", "{\"type\":\"array\"}");
        valid("1e400", "{\"type\":\"integer\"}");
        invalid("1e400", "{\"type\":\"number\",\"maximum\":1}");
        valid("1e400", "{\"type\":\"integer\",\"enum\":[0]}");
        invalid("1e400", "{\"type\":\"boolean\"}");
        // bound keywords that are not numbers
        invalid("\"ab\"", "{\"type\":\"string\",\"minLength\":\"3\"}");
        invalid("\"ab\"", "{\"type\":\"string\",\"maxLength\":1.5}");
        valid("\"ab\"", "{\"type\":\"string\",\"maxLength\":true}");
        valid("7", "{\"type\":\"number\",\"minimum\":\"5\"}");
        valid("7", "{\"type\":\"number\",\"minimum\":null}");
        valid("5", "{\"type\":\"number\",\"minimum\":5,\"exclusiveMinimum\":\"0\"}");
        invalid("5", "{\"type\":\"number\",\"minimum\":5,\"exclusiveMinimum\":\"yes\"}");
        valid("[1]", "{\"type\":\"array\",\"items\":true}");
        valid("[1]", "{\"type\":\"array\",\"items\":[{\"type\":\"string\"}]}");
        invalid("{\"a\":1}", "{\"type\":\"object\",\"properties\":{\"a\":null},\"additionalProperties\":false}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"properties\":{\"a\":true},\"additionalProperties\":false}");
        valid("[\"1\"]", "{\"type\":\"object\",\"properties\":{\"0\":{\"type\":\"integer\"}}}");
        invalid("\"\"", "{\"type\":\"object\",\"required\":[\"a\"]}");
    }

    @Test
    void errorsCarryWordPressesCodesMessagesAndData() {
        assertThat(answer("\"x\"", "{\"type\":\"integer\"}", "count"))
                .isEqualTo("{\"code\":\"rest_invalid_type\",\"message\":\"count is not of type integer.\","
                        + "\"data\":{\"param\":\"count\"}}");
        assertThat(answer(
                        "{\"a\":[1,\"x\"]}",
                        "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"array\","
                                + "\"items\":{\"type\":\"integer\"}}}}",
                        "p"))
                .isEqualTo("{\"code\":\"rest_invalid_type\",\"message\":\"p[a][1] is not of type integer.\","
                        + "\"data\":{\"param\":\"p[a][1]\"}}");
        assertThat(answer("5", "{\"type\":\"number\",\"minimum\":5.5,\"maximum\":9,\"exclusiveMaximum\":true}", "p"))
                .isEqualTo("{\"code\":\"rest_out_of_bounds\",\"message\":\"p must be between 5 (inclusive) and 9 "
                        + "(exclusive)\"}");
        assertThat(answer("\"abc\"", "{\"type\":\"string\",\"maxLength\":1.5}", "p"))
                .isEqualTo("{\"code\":\"rest_too_long\",\"message\":\"p must be at most 2 character long.\"}");
        assertThat(answer("\"q\"", "{\"enum\":[\"a/b\",[1.0,\"\u00e9\"],null,true]}", "p"))
                .isEqualTo(
                        "{\"code\":\"rest_not_in_enum\",\"message\":\"p is not one of a/b, [1,\\\"\\\\u00e9\\\"], null, "
                                + "and 1.\"}");
        assertThat(answer(
                        "1",
                        "{\"oneOf\":[{\"title\":\"A\",\"type\":\"integer\"},{\"title\":\"B\",\"type\":\"number\"}]}",
                        "p"))
                .isEqualTo("{\"code\":\"rest_one_of_multiple_matches\",\"message\":\"p matches A and B, but should "
                        + "match only one.\",\"data\":{\"positions\":[0,1]}}");
        assertThat(answer("\"x\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"minLength\":5}]}", "p"))
                .isEqualTo("{\"code\":\"rest_no_matching_schema\",\"message\":\"p does not match the expected format. "
                        + "Reason: p must be at least 5 characters long.\",\"data\":{\"position\":1}}");
    }

    @Test
    void shapesWordPressStopsOnAreRefused() {
        // WordPress fails with a PHP error on these (README, D2)
        assertThat(answer("\"x\"", "\"s\"", "p"))
                .isEqualTo("{\"code\":\"rest_invalid_schema\",\"message\":\"p cannot be validated: its schema is not "
                        + "valid.\"}");
        assertThat(RestSchema.isValid(node("\"x\""), node("{\"anyOf\":[\"s\"]}")))
                .isFalse();
        assertThat(RestSchema.isValid(node("\"x\""), node("{\"type\":\"string\",\"anyOf\":[5]}")))
                .isFalse();
        assertThat(RestSchema.isValid(node("[1]"), node("{\"type\":\"array\",\"items\":\"s\"}")))
                .isFalse();
        assertThat(RestSchema.isValid(node("\"x\""), node("{\"type\":[\"bogus\",[\"string\"]]}")))
                .isFalse();
        assertThat(answer("[1]", "{\"format\":\"hex-color\"}", "p"))
                .isEqualTo("{\"code\":\"rest_invalid_hex_color\",\"message\":\"Invalid hex color.\"}");
        // a schema that is no object and no string has no keyword: every value is valid, as in WordPress
        assertThat(RestSchema.isValid(node("\"x\""), node("5"))).isTrue();
        assertThat(RestSchema.isValid(node("\"x\""), node("[1]"))).isTrue();
    }

    @Test
    void helpersForTheSanitizer() {
        assertThat(RestSchema.matchingType(node("\"\""), List.of("integer", "string")))
                .contains("string");
        assertThat(RestSchema.matchingType(node("\"7\""), List.of("integer", "string")))
                .contains("integer");
        assertThat(RestSchema.matchingType(node("\"x\""), List.of("integer", "bogus")))
                .contains("");
        assertThat(RestSchema.matchingType(node("\"x\""), List.of("integer", "boolean")))
                .isEqualTo(Optional.empty());
        assertThat(RestSchema.arrayItems(node("\"a, b  c\"")).toString()).isEqualTo("[\"a\", \"b\", \"c\"]");
        assertThat(RestSchema.arrayItems(node("{\"1\":\"a\",\"3\":\"b\"}")).toString())
                .isEqualTo("[\"a\", \"b\"]");
        assertThat(RestSchema.hasUniqueItems(List.of(node("[\"a\",\"b\"]"), node("{\"0\":\"a\",\"1\":\"b\"}"))))
                .isFalse();
        assertThat(RestSchema.hasUniqueItems(
                        List.of(node("{\"1\":\"a\",\"0\":\"b\"}"), node("{\"0\":\"b\",\"1\":\"a\"}"))))
                .isFalse();
        assertThat(RestSchema.hasUniqueItems(List.of(node("-0.0"), node("0.0"))))
                .isTrue();
        assertThat(RestSchema.hasUniqueItems(List.of(node("1"), node("1.0")))).isTrue();
        assertThat(RestSchema.hasUniqueItems(List.of(node("1"), node("1")))).isFalse();
    }

    private static String answer(String value, String schema, String param) {
        return Functions.answer(RestSchema.validate(node(value), node(schema), param))
                .toString();
    }

    /**
     * WordPress's answers of {@code rest_sanitize_value_from_schema} (php on the 7.1.3 tree): the sanitized value as
     * JSON, or the error; a nested error stays in the value as WordPress's encoder writes a {@code WP_Error}.
     */
    @Test
    void sanitizesAsWordPress() {
        sanitized(
                "[\"1\",\"01\"]",
                "{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"uniqueItems\":true}",
                "rest_duplicate_items",
                "p has duplicate items.");
        sanitized(
                "[[\"1\",\"01\"]]",
                "{\"type\":\"array\",\"items\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"uniqueItems\":true}}",
                "[{\"errors\":{\"rest_duplicate_items\":[\"p[0] has duplicate items.\"]},\"error_data\":[]}]");
        sanitized(
                "{\"x\":[1,\"1\"]}",
                "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"array\",\"items\":{\"type\":\"string\"},"
                        + "\"uniqueItems\":true}}",
                "{\"x\":{\"errors\":{\"rest_duplicate_items\":[\"p[x] has duplicate items.\"]},\"error_data\":[]}}");
        // the matched sub-schema's error becomes the value, which the parent's array type then empties
        sanitized(
                "[\"1\",\"01\"]",
                "{\"anyOf\":[{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"uniqueItems\":true}]}",
                "[]");
        sanitized("\"7\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}]}", "\"7\"");
        sanitized("7", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}]}", "7");
        sanitized(
                "\"x\"",
                "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"boolean\"}]}",
                "rest_no_matching_schema",
                "p does not match any of the expected formats.");
        sanitized(
                "\"5\"",
                "{\"oneOf\":[{\"title\":\"A\",\"type\":\"integer\"},{\"title\":\"B\",\"type\":\"number\"}]}",
                "rest_one_of_multiple_matches",
                "p matches A and B, but should match only one.");
        // types
        sanitized("5", "{\"type\":true}", "5");
        sanitized("\"1e30\"", "{\"type\":\"integer\"}", "9223372036854775807");
        sanitized("2.5", "{\"type\":\"integer\",\"default\":7}", "2");
        sanitized("\"FALSE\"", "{\"type\":\"boolean\"}", "false");
        sanitized("[1]", "{\"type\":\"string\"}", "\"Array\"");
        sanitized("\"x\"", "{\"type\":[\"integer\",\"null\"]}", "null");
        sanitized("\"a, b c\"", "{\"type\":\"array\"}", "[\"a\",\"b\",\"c\"]");
        sanitized("null", "{\"type\":\"array\"}", "[]");
        sanitized("\"\"", "{\"type\":\"object\"}", "{}");
        sanitized(
                "{\"a\":\"1\",\"b\":\"2\"}",
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"additionalProperties\":false}",
                "{\"a\":1}");
        sanitized(
                "{\"a\":\"1\",\"b\":\"2\"}",
                "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"integer\"}}",
                "{\"a\":1,\"b\":2}");
        // formats: for a string, a missing type or one that is not built in; true is hex-color
        sanitized("\"#fff\"", "{\"type\":\"bogus\",\"format\":\"hex-color\"}", "\"#fff\"");
        sanitized("\"#ggg\"", "{\"type\":\"bogus\",\"format\":\"hex-color\"}", "\"\"");
        sanitized("\"x\"", "{\"type\":\"string\",\"format\":true}", "\"\"");
        sanitized("\"x\"", "{\"type\":[\"integer\",\"bogus\"],\"format\":\"text-field\"}", "\"x\"");
        sanitized("\" <b>a</b>  b \"", "{\"type\":\"string\",\"format\":\"text-field\"}", "\"a b\"");
        sanitized("\"javascript:x\"", "{\"format\":\"uri\"}", "\"\"");
        sanitized("null", "{\"format\":\"uri\"}", "\"\"");
        // WordPress stops with a PHP error (README D2)
        sanitized("[1]", "{\"format\":\"uri\"}", "rest_invalid_type", "p is not of type string.");
        sanitized(
                "\"7\"",
                "{\"items\":\"x\",\"type\":\"array\"}",
                "rest_invalid_schema",
                "p[0] cannot be validated: its schema is not valid.");
    }

    @Test
    void anErrorAnswerIsAlsoWordPressesJson() {
        Sanitized answer = RestSchema.sanitize(
                Functions.parse("\"5\""),
                Functions.parse(
                        "{\"oneOf\":[{\"title\":\"A\",\"type\":\"integer\"},{\"title\":\"B\",\"type\":\"number\"}]}"),
                "p");
        assertThat(answer.isError()).isTrue();
        assertThat(answer.value().toString())
                .isEqualTo(
                        "{\"errors\":{\"rest_one_of_multiple_matches\":[\"p matches A and B, but should match only one.\"]},"
                                + "\"error_data\":{\"rest_one_of_multiple_matches\":{\"positions\":[0,1]}}}");
        JsonNode list = Functions.parse("[\"a\"]");
        Sanitized kept =
                RestSchema.sanitize(list, Functions.parse("{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}"));
        assertThat(kept.value().toString()).isEqualTo("[0]");
        assertThat(list.toString()).as("the value given is not changed").isEqualTo("[\"a\"]");
    }

    private static void sanitized(String value, String schema, String json) {
        Sanitized answer = RestSchema.sanitize(Functions.parse(value), Functions.parse(schema), "p");
        assertThat(answer.error()).as("%s for %s", value, schema).isEmpty();
        assertThat(answer.value().toString()).as("%s for %s", value, schema).isEqualTo(json);
    }

    private static void sanitized(String value, String schema, String code, String message) {
        Sanitized answer = RestSchema.sanitize(Functions.parse(value), Functions.parse(schema), "p");
        assertThat(answer.error()).as("%s for %s", value, schema).isPresent();
        assertThat(answer.error().get().code()).as("%s for %s", value, schema).isEqualTo(code);
        assertThat(answer.error().get().message())
                .as("%s for %s", value, schema)
                .isEqualTo(message);
    }

    private static void valid(String value, String schema) {
        assertThat(RestSchema.isValid(node(value), node(schema)))
                .as("%s is valid for %s", value, schema)
                .isTrue();
    }

    private static void invalid(String value, String schema) {
        assertThat(RestSchema.isValid(node(value), node(schema)))
                .as("%s is invalid for %s", value, schema)
                .isFalse();
    }

    private static JsonNode node(String text) {
        return Functions.parse(text);
    }
}
