package org.quarkword.theme.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.quarkword.theme.runtime.Bounded.bounded;
import static org.quarkword.theme.runtime.FileHeadersTest.latin1;
import static org.quarkword.theme.runtime.FileHeadersTest.styleSheet;
import static org.quarkword.theme.runtime.FileHeadersTest.utf8;

import java.io.IOException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.theme.FileHeaders;

class ThemeHeaderValuesTest {

    @Test
    void styleHeadersInWordPressOrder() {
        assertThat(ThemeHeaderValues.STYLE_HEADERS)
                .containsExactly(
                        entry("Name", "Theme Name"),
                        entry("ThemeURI", "Theme URI"),
                        entry("Description", "Description"),
                        entry("Author", "Author"),
                        entry("AuthorURI", "Author URI"),
                        entry("Version", "Version"),
                        entry("Template", "Template"),
                        entry("Status", "Status"),
                        entry("Tags", "Tags"),
                        entry("TextDomain", "Text Domain"),
                        entry("DomainPath", "Domain Path"),
                        entry("RequiresWP", "Requires at least"),
                        entry("RequiresPHP", "Requires PHP"),
                        entry("UpdateURI", "Update URI"));
    }

    @Test
    void getAndDisplayAsWordPress() throws IOException {
        ThemeHeaderValues values = theme("qwa-headers");
        assertThat(values.get())
                .containsExactly(
                        entry("Name", "QWA <em>Headers</em> alert(1) link"),
                        entry("ThemeURI", ""),
                        entry(
                                "Description",
                                "It's \"quoted\" -- with <strong>strong</strong>  and <a href=\"https://e.x\">a link</a>"),
                        entry("Author", "Jo <a href=\"https://example.com\">Doe</a> bold"),
                        entry("AuthorURI", "https://example.com/a%20b?x=y"),
                        entry("Version", "1.0 beta"),
                        entry("Template", ""),
                        entry("Status", "publish"),
                        entry("TextDomain", "qwa-headers"),
                        entry("DomainPath", "/languages"),
                        entry("RequiresWP", "6.5"),
                        entry("RequiresPHP", "7.4"),
                        entry("UpdateURI", "false"));
        assertThat(values.tags().toString())
                .isEqualTo(
                        "{\"0\":\"blog\",\"2\":\"one-column\",\"3\":\"wide-blocks\",\"4\":\"blog\",\"5\":\"custom-colors\"}");
        assertThat(values.display())
                .containsExactly(
                        entry("Name", "QWA <em>Headers</em> alert(1) link"),
                        entry("ThemeURI", ""),
                        entry(
                                "Description",
                                "It&#8217;s &#8220;quoted&#8221; &#8212; with <strong>strong</strong>  and"
                                        + " <a href=\"https://e.x\">a link</a>"),
                        entry(
                                "Author",
                                "<a href=\"https://example.com/a%20b?x=y\">Jo <a href=\"https://example.com\">Doe</a>"
                                        + " bold</a>"),
                        entry("AuthorURI", "https://example.com/a%20b?x=y"),
                        entry("Version", "1.0 beta"),
                        entry("Template", ""),
                        entry("Status", "publish"),
                        entry("Tags", "blog, one-column, wide-blocks, blog, custom-colors"),
                        entry("TextDomain", "qwa-headers"),
                        entry("DomainPath", "/languages"),
                        entry("RequiresWP", "6.5"),
                        entry("RequiresPHP", "7.4"),
                        entry("UpdateURI", "false"));
    }

    @Test
    void aThemeWithoutNameDisplaysItsDirectory() throws IOException {
        ThemeHeaderValues values = theme("qwa-noname");
        assertThat(values.get())
                .contains(
                        entry("Name", ""),
                        entry("Author", "Nobody"),
                        entry("AuthorURI", ""),
                        entry("Description", ""),
                        entry("ThemeURI", ""),
                        entry("Version", "1"),
                        entry("RequiresPHP", ""),
                        entry("RequiresWP", ""),
                        entry("TextDomain", ""));
        assertThat(values.tags().toString()).isEqualTo("[]");
        assertThat(values.display())
                .contains(
                        entry("Name", "qwa-noname"),
                        entry("Author", "Nobody"),
                        entry("AuthorURI", ""),
                        entry("Description", ""),
                        entry("ThemeURI", ""),
                        entry("Tags", ""));
        assertThat(theme("qwa-bom2").display()).containsEntry("Name", "qwa-bom2");
        assertThat(theme("qwa-late").display()).containsEntry("Name", "qwa-late");
        assertThat(theme("qwa-edge").display()).containsEntry("Name", "QWA Ed");
        assertThat(theme("qwa-bom").display()).containsEntry("Name", "QWA Bom");
        assertThat(theme("qwa-cr").display()).containsEntry("Name", "QWA CR");
    }

    @Test
    void defaultThemeNamesGetTheirDirectory() {
        assertThat(ThemeHeaderValues.of("qwg-x", Map.of("Name", "Twenty Twenty-Five"))
                        .display())
                .containsEntry("Name", "Twenty Twenty-Five/qwg-x");
        assertThat(ThemeHeaderValues.of("twentytwentyfive", Map.of("Name", "Twenty Twenty-Five"))
                        .display())
                .containsEntry("Name", "Twenty Twenty-Five");
        assertThat(ThemeHeaderValues.of("qwa-wpdefault", Map.of("Name", "WordPress Default"))
                        .get())
                .containsEntry("Name", "WordPress Default/qwa-wpdefault");
        assertThat(ThemeHeaderValues.of("qwa-wpclassic", Map.of("Name", "WordPress Classic", "Version", "2"))
                        .display())
                .containsEntry("Name", "WordPress Classic/qwa-wpclassic")
                .containsEntry("Version", "2");
        // only the last path segment is compared with the default theme's directory
        assertThat(ThemeHeaderValues.of("qwg/default", Map.of("Name", "WordPress Default"))
                        .display())
                .containsEntry("Name", "WordPress Default");
        assertThat(ThemeHeaderValues.of("qwg/qwa-wpclassic2", Map.of("Name", "WordPress Classic"))
                        .display())
                .containsEntry("Name", "WordPress Classic/qwg/qwa-wpclassic2");
    }

    @Test
    void hostileHeaders() {
        byte[] evil = latin1("/*\nTheme Name: Evil\u0000Name <script>x</script>\n"
                + "Theme URI: data:text/html;base64,PHNjcmlwdD4=\n"
                + "Author: <a href=\"https://a.example\" onclick=\"steal()\">A</a> <img src=x onerror=y>\n"
                + "Author URI: javascript:alert(1)\n"
                + "Description: \"Hi\" -- <a href=\"javascript:x\" title=\"t\">j</a> <em>e</em>\n"
                + "Version: 1.0<script>\nStatus: 0\nTags: 0, a,,0 ,b\nRequires PHP: 8<b>.1</b>\n"
                + "Update URI: https://u.example/<x>\n*/\n");
        ThemeHeaderValues x = read("qwa-hostile", evil);
        assertThat(x.get())
                .containsExactly(
                        entry("Name", "EvilName x"),
                        entry("ThemeURI", ""),
                        entry("Description", "\"Hi\" -- <a href=\"x\" title=\"t\">j</a> <em>e</em>"),
                        entry("Author", "<a href=\"https://a.example\">A</a> "),
                        entry("AuthorURI", ""),
                        entry("Version", "1.0"),
                        entry("Template", ""),
                        entry("Status", "publish"),
                        entry("TextDomain", ""),
                        entry("DomainPath", ""),
                        entry("RequiresWP", ""),
                        entry("RequiresPHP", "8.1"),
                        entry("UpdateURI", "https://u.example/"));
        assertThat(x.tags().toString()).isEqualTo("{\"1\":\"a\",\"4\":\"b\"}");
        assertThat(x.display())
                .contains(
                        entry("Name", "EvilName x"),
                        entry("ThemeURI", ""),
                        entry("Description", "&#8220;Hi&#8221; &#8212; <a href=\"x\" title=\"t\">j</a> <em>e</em>"),
                        entry("Author", "<a href=\"https://a.example\">A</a> "),
                        entry("AuthorURI", ""),
                        entry("Status", "publish"),
                        entry("Tags", "a, b"));

        byte[] odd = utf8("/*\nTheme Name: QWA Y\nTheme URI: https://e.x/?a=1&b=2 c\nAuthor URI: 0\nDescription: 0\n"
                + "Tags: a,b,c\n*/\n");
        ThemeHeaderValues y = read("qwa-odd", odd);
        assertThat(y.get())
                .contains(
                        entry("ThemeURI", "https://e.x/?a=1&b=2%20c"),
                        entry("Description", "0"),
                        entry("Author", ""),
                        entry("AuthorURI", "http://0"));
        assertThat(y.tags().toString()).isEqualTo("[\"a\",\"b\",\"c\"]");
        assertThat(y.display())
                .contains(
                        entry("ThemeURI", "https://e.x/?a=1&#038;b=2%20c"),
                        entry("Description", "0"),
                        entry("Author", "<a href=\"http://0\"></a>"),
                        entry("AuthorURI", "http://0"),
                        entry("Tags", "a, b, c"));

        ThemeHeaderValues zero = read("qwa-zero", utf8("/*\nTheme Name: 0\nAuthor:\n*/\n"));
        assertThat(zero.get()).contains(entry("Name", "0"), entry("Author", ""), entry("Status", "publish"));
        assertThat(zero.display()).contains(entry("Name", "qwa-zero"), entry("Author", "Anonymous"));

        // only a Status that is empty or 0 as written is publish; one emptied by sanitising stays empty
        ThemeHeaderValues bold = read("qwr-st1", utf8("/*\nTheme Name: QWR S1\nStatus: <b></b>\n*/\n"));
        assertThat(bold.get()).containsEntry("Status", "");
        assertThat(bold.display()).containsEntry("Status", "");
        ThemeHeaderValues script = read("qwr-st2", utf8("/*\nTheme Name: QWR S2\nStatus: <script></script>\n*/\n"));
        assertThat(script.get()).containsEntry("Status", "");
        assertThat(script.display()).containsEntry("Status", "");

        StringBuilder big = new StringBuilder("/*\nTheme Name: QWA Big\nVersion: 5\n*/\n");
        big.append("b{}\n".repeat((1_048_576 - big.length()) / 4));
        byte[] megabyte = utf8(big.toString());
        ThemeHeaderValues large = bounded("1 MB style sheet", megabyte.length, () -> read("qwa-big", megabyte));
        assertThat(large.display()).contains(entry("Name", "QWA Big"), entry("Version", "5"));

        byte[] longLine = utf8("/*\nTheme Name: " + "L".repeat(9000) + "\nVersion: 6\n*/\n");
        ThemeHeaderValues longName =
                bounded("9,000-byte header line", longLine.length, () -> read("qwa-long", longLine));
        assertThat(longName.get()).contains(entry("Name", "L".repeat(8177)), entry("Version", ""));
        assertThat(longName.display()).contains(entry("Name", "L".repeat(8177)), entry("Version", ""));

        String prefix = "/*\nDescription: Th\u00E8me\nTheme Name: ";
        byte[] cut = latin1(prefix + "a".repeat(8191 - prefix.length()) + "\u00C3\u00A9tail\n");
        ThemeHeaderValues cutName = read("qwa-cut", cut);
        assertThat(cutName.get()).contains(entry("Name", "a".repeat(8157) + "?"), entry("Description", "Th?me"));
        assertThat(cutName.display())
                .contains(
                        entry("Name", "a".repeat(8157) + "?"),
                        entry("Description", "Th?me"),
                        entry("Author", "Anonymous"));
    }

    private static ThemeHeaderValues theme(String stylesheet) throws IOException {
        return read(stylesheet, styleSheet(stylesheet));
    }

    private static ThemeHeaderValues read(String stylesheet, byte[] file) {
        return ThemeHeaderValues.of(stylesheet, FileHeaders.read(file, ThemeHeaderValues.STYLE_HEADERS));
    }
}
