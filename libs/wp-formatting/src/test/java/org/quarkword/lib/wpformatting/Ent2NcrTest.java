package org.quarkword.lib.wpformatting;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** {@code ent2ncr} as php runs of WordPress 7.1.3 print it. */
class Ent2NcrTest {

    @Test
    void namedReferencesBecomeNumeric() {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("Tom &amp; Jerry", "Tom &#38; Jerry");
        cases.put("&amp;lt;", "&#38;lt;");
        cases.put("&AMP;", "&AMP;");
        cases.put("&amp", "&amp");
        cases.put("a &nbsp;&nbsp; b", "a &#160;&#160; b");
        cases.put("&#38; &#x26;", "&#38; &#x26;");
        cases.put("&quot;&apos;", "&#34;&apos;");
        cases.put("<b>&lt;</b>", "<b>&#60;</b>");
        cases.put("&ampx;", "&ampx;");
        cases.put("&&amp;;", "&&#38;;");
        cases.put("Tom &amp; Jerry x \"q\" 's' &nbsp; &copy;", "Tom &#38; Jerry x \"q\" 's' &#160; &#169;");
        // the first and last names of the table, a case-sensitive pair, the longest name, one beyond HTML 4
        cases.put("&AElig;&zwnj;&Dagger;&dagger;&thetasym;&die;", "&#198;&#8204;&#8225;&#8224;&#977;&#168;");
        cases.put("&brkbar;&hibar;&brvbar;&macr;", "&#166;&#175;&#166;&#175;");
        // HTML5-only names are kept
        cases.put("&apos;&nbsp &NewLine; &check;", "&apos;&nbsp &NewLine; &check;");
        cases.put("no reference", "no reference");
        cases.forEach((given, printed) ->
                assertThat(Formatting.ent2ncr(given)).as(given).isEqualTo(printed));
    }
}
