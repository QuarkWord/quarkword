package org.quarkword.theme.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.quarkword.theme.runtime.Bounded.bounded;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.theme.FileHeaders;

class FileHeadersTest {

    private static final Map<String, String> NAME_VERSION_TEMPLATE =
            headers("Name", "Theme Name", "Version", "Version", "Template", "Template");

    private static final Map<String, String> NAME_VERSION_STATUS_AUTHOR =
            headers("Name", "Theme Name", "Version", "Version", "Status", "Status", "Author", "Author");

    @Test
    void readsAsWordPress() throws IOException {
        assertThat(FileHeaders.read(styleSheet("qwa-noname"), NAME_VERSION_TEMPLATE))
                .containsExactly(entry("Name", ""), entry("Version", "1"), entry("Template", ""));
        // BOM and CRLF; the value's trailing space is trimmed
        assertThat(FileHeaders.read(styleSheet("qwa-bom"), NAME_VERSION_TEMPLATE))
                .containsExactly(
                        entry("Name", "QWA Bom"), entry("Version", "3.1"), entry("Template", "twentytwentyfive"));
        // a BOM right before the header name on the first line hides that header
        assertThat(FileHeaders.read(styleSheet("qwa-bom2"), NAME_VERSION_TEMPLATE))
                .containsExactly(entry("Name", ""), entry("Version", "1"), entry("Template", ""));
        // CR-only line ends
        assertThat(FileHeaders.read(styleSheet("qwa-cr"), NAME_VERSION_TEMPLATE))
                .containsExactly(entry("Name", "QWA CR"), entry("Version", "4"), entry("Template", ""));
        // the header starts after the first 8,192 bytes
        assertThat(FileHeaders.read(styleSheet("qwa-late"), NAME_VERSION_TEMPLATE))
                .containsExactly(entry("Name", ""), entry("Version", ""), entry("Template", ""));
        // the header line crosses the 8,192-byte boundary
        assertThat(FileHeaders.read(styleSheet("qwa-edge"), NAME_VERSION_TEMPLATE))
                .containsExactly(entry("Name", "QWA Ed"), entry("Version", ""), entry("Template", ""));
    }

    @Test
    void theEightKilobyteProbesAreWhereWordPressFoundThem() throws IOException {
        byte[] late = styleSheet("qwa-late");
        byte[] edge = styleSheet("qwa-edge");
        assertThat(late).hasSize(8229);
        assertThat(new String(late, StandardCharsets.ISO_8859_1).indexOf("Theme Name"))
                .isEqualTo(8194);
        assertThat(edge).hasSize(8212);
        assertThat(new String(edge, StandardCharsets.ISO_8859_1).indexOf("Theme Name"))
                .isEqualTo(8174);
    }

    @Test
    void rawHeadersOfAStyleSheet() throws IOException {
        assertThat(FileHeaders.read(styleSheet("qwa-headers"), ThemeHeaderValues.STYLE_HEADERS))
                .containsExactly(
                        entry("Name", "QWA <em>Headers</em> <script>alert(1)</script> <a href=\"x\">link</a>"),
                        entry("ThemeURI", "javascript:alert(1)"),
                        entry(
                                "Description",
                                "It's \"quoted\" -- with <strong>strong</strong> <img src=x> and"
                                        + " <a href=\"https://e.x\">a link</a>"),
                        entry("Author", "Jo <a href=\"https://example.com\" onclick=\"x()\">Doe</a> <b>bold</b>"),
                        entry("AuthorURI", "https://example.com/a b?x=<y>"),
                        entry("Version", "<b>1.0</b> beta"),
                        entry("Template", ""),
                        entry("Status", ""),
                        entry("Tags", "blog, , one-column ,<b>wide-blocks</b>, blog, custom-colors"),
                        entry("TextDomain", "qwa-headers"),
                        entry("DomainPath", "/languages"),
                        entry("RequiresWP", "6.5<br>"),
                        entry("RequiresPHP", "7.4"),
                        entry("UpdateURI", "false"));
    }

    @Test
    void headerNamesIgnoreCaseAndMayFollowTheOpeningTag() {
        Map<String, String> pattern = headers("title", "Title", "slug", "Slug", "categories", "Categories");
        String upper = "<?php\n/**\n * TITLE: Upper Case Keys\n * SLUG: qwa-block/case\n * categories: Text\n */\n?>\n"
                + "<!-- wp:paragraph --><p>o-case</p><!-- /wp:paragraph -->\n";
        assertThat(FileHeaders.read(utf8(upper), pattern))
                .containsExactly(
                        entry("title", "Upper Case Keys"),
                        entry("slug", "qwa-block/case"),
                        entry("categories", "Text"));
        String sameLine = "<?php // Title: Same Line\n# Slug: qwa-block/sameline\n?><p>s</p>\n";
        assertThat(FileHeaders.read(utf8(sameLine), pattern))
                .containsExactly(
                        entry("title", "Same Line"), entry("slug", "qwa-block/sameline"), entry("categories", ""));
    }

    @Test
    void onlyTheFirstMatchingLineCountsEvenWhenItIsEmpty() {
        String emptyFirst = "<?php\n/**\n * Title: \n * Title: Later\n * Slug: qwa-block/emptytitle\n */\n?>\n";
        assertThat(FileHeaders.read(utf8(emptyFirst), headers("title", "Title", "slug", "Slug")))
                .containsExactly(entry("title", ""), entry("slug", "qwa-block/emptytitle"));
    }

    @Test
    void prefixesCutsAndTrimsAsWordPress() {
        String file = String.join(
                "\n",
                "<? Alpha: short",
                "  <?php Beta: spaced-php",
                "\t#@ * // Gamma: marks",
                "<?php// Delta: glued",
                "x Eps: letter",
                "Zeta : spacecolon",
                "eTA:case",
                "<?PHP Theta: upperphp",
                "\u00EF\u00BB\u00BFIota: bom-at-line-start",
                "Kappa: a \u00EF\u00BB\u00BF b",
                "Lambda: v */ after",
                "Mu: v?>x",
                "Nu: v \t*/",
                "Xi: tail\f",
                "Omicron: tail\u000B",
                "Pi:\t tabbed \t",
                "Rho: a\rb",
                "Sigma:",
                "Sigma: later",
                "<?php <?php Tau: twice",
                "\t<?php\tUpsilon: tabphp",
                "Phi:   \u0000",
                "Chi: a*/b?>c",
                "Psi:*/x",
                "");
        Map<String, String> greek = new LinkedHashMap<>();
        for (String name : new String[] {
            "Alpha", "Beta", "Gamma", "Delta", "Eps", "Zeta", "Eta", "Theta", "Iota", "Kappa", "Lambda", "Mu", "Nu",
            "Xi", "Omicron", "Pi", "Rho", "Sigma", "Tau", "Upsilon", "Phi", "Chi", "Psi"
        }) {
            greek.put(name, name);
        }
        assertThat(FileHeaders.read(latin1(file), greek))
                .containsExactly(
                        entry("Alpha", "short"),
                        entry("Beta", "spaced-php"),
                        entry("Gamma", "marks"),
                        entry("Delta", "glued"),
                        entry("Eps", ""),
                        entry("Zeta", ""),
                        entry("Eta", "case"),
                        entry("Theta", "upperphp"),
                        entry("Iota", ""),
                        entry("Kappa", "a \uFEFF b"),
                        entry("Lambda", "v"),
                        entry("Mu", "v"),
                        entry("Nu", "v"),
                        entry("Xi", "tail\f"),
                        entry("Omicron", "tail"),
                        entry("Pi", "tabbed"),
                        entry("Rho", "a"),
                        entry("Sigma", ""),
                        entry("Tau", ""),
                        entry("Upsilon", "tabphp"),
                        entry("Phi", ""),
                        entry("Chi", "a"),
                        entry("Psi", ""));
    }

    @Test
    void aBareZeroAfterTheColonReadsAsEmpty() {
        String file = "Version:0\nTheme Name: 0\nStatus:  0 \nAuthor:0 \n";
        assertThat(FileHeaders.read(utf8(file), NAME_VERSION_STATUS_AUTHOR))
                .containsExactly(entry("Name", "0"), entry("Version", ""), entry("Status", "0"), entry("Author", "0"));
    }

    @Test
    void invalidUtf8ReadsAsWordPressPrintsIt() {
        // a Latin-1 byte, and multi-byte characters cut at the 8,192-byte limit, print as '?'
        assertThat(FileHeaders.read(latin1("Theme Name: Th\u00E8me\nVersion: 1\n"), NAME_VERSION_STATUS_AUTHOR))
                .containsExactly(
                        entry("Name", "Th?me"), entry("Version", "1"), entry("Status", ""), entry("Author", ""));
        String twoByteCut = "/*\nTheme Name: " + "a".repeat(8176) + "\u00C3\u00A9tail\n";
        assertThat(FileHeaders.read(latin1(twoByteCut), NAME_VERSION_STATUS_AUTHOR))
                .containsEntry("Name", "a".repeat(8176) + "?");
        String threeByteCut = "/*\nTheme Name: " + "a".repeat(8175) + "\u00E2\u0082\u00ACtail\n";
        assertThat(FileHeaders.read(latin1(threeByteCut), NAME_VERSION_STATUS_AUTHOR))
                .containsEntry("Name", "a".repeat(8175) + "?");
        // maximal invalid subparts each print as one '?'
        assertThat(FileHeaders.read(latin1("X: \u00C3\u00A9\u00C3\n"), headers("x", "X")))
                .containsEntry("x", "\u00E9?");
        assertThat(FileHeaders.read(latin1("X: x\u00C0\u00AFy\n"), headers("x", "X")))
                .containsEntry("x", "x??y");
        assertThat(FileHeaders.read(latin1("X: \u00ED\u00A0\u0080z\n"), headers("x", "X")))
                .containsEntry("x", "???z");
        assertThat(FileHeaders.read(latin1("X: \u00F4\u0090\u0080\u0080w\n"), headers("x", "X")))
                .containsEntry("x", "????w");
        assertThat(FileHeaders.read(latin1("X: \u00E2\u0082\u00E2\u0082\u00AC\n"), headers("x", "X")))
                .containsEntry("x", "?\u20AC");
        assertThat(FileHeaders.read(latin1("X: a\u00F0\u009F\u0098\n"), headers("x", "X")))
                .containsEntry("x", "a?");
        assertThat(FileHeaders.read(latin1("X: \u00FF\n"), headers("x", "X"))).containsEntry("x", "?");
    }

    @Test
    void hostileFiles() {
        StringBuilder big = new StringBuilder("/*\nTheme Name: Big\n*/\n");
        big.append("a{}\n".repeat((1_048_576 - big.length()) / 4));
        big.append("x".repeat(1_048_576 - big.length()));
        byte[] megabyte = utf8(big.toString());
        assertThat(megabyte).hasSize(1_048_576);
        assertThat(bounded(
                        "1 MB style sheet",
                        megabyte.length,
                        () -> FileHeaders.read(megabyte, NAME_VERSION_STATUS_AUTHOR)))
                .containsExactly(entry("Name", "Big"), entry("Version", ""), entry("Status", ""), entry("Author", ""));

        byte[] nul = utf8("/*\nTheme Name: QWA\u0000Nul\nVersion: 1\u00002\n*/\n");
        assertThat(FileHeaders.read(nul, NAME_VERSION_STATUS_AUTHOR))
                .containsExactly(
                        entry("Name", "QWA\u0000Nul"),
                        entry("Version", "1\u00002"),
                        entry("Status", ""),
                        entry("Author", ""));

        byte[] longLine = utf8("/*\nTheme Name: " + "n".repeat(9000) + "\nVersion: 2\n*/\n");
        assertThat(bounded(
                        "9,000-byte header line",
                        longLine.length,
                        () -> FileHeaders.read(longLine, NAME_VERSION_STATUS_AUTHOR)))
                .containsExactly(
                        entry("Name", "n".repeat(8177)),
                        entry("Version", ""),
                        entry("Status", ""),
                        entry("Author", ""));

        byte[] noNewline = utf8("Theme Name: " + "x".repeat(8180));
        assertThat(noNewline).hasSize(8192);
        assertThat(FileHeaders.read(noNewline, NAME_VERSION_STATUS_AUTHOR)).containsEntry("Name", "x".repeat(8180));

        byte[] noNewlineOver = utf8("Version: 1" + "y".repeat(9000));
        assertThat(FileHeaders.read(noNewlineOver, NAME_VERSION_STATUS_AUTHOR))
                .containsEntry("Version", "1" + "y".repeat(8182))
                .containsEntry("Name", "");

        byte[] manyLines = utf8("x: y\n".repeat(1100) + "Theme Name: Found\n" + "Version: v\n".repeat(2000));
        assertThat(bounded(
                        "3,101 header lines",
                        manyLines.length,
                        () -> FileHeaders.read(manyLines, NAME_VERSION_STATUS_AUTHOR)))
                .containsExactly(
                        entry("Name", "Found"), entry("Version", "v"), entry("Status", ""), entry("Author", ""));

        byte[] lateAfterLines = utf8("Tag: v\n".repeat(3000) + "Theme Name: After\n");
        assertThat(FileHeaders.read(lateAfterLines, NAME_VERSION_STATUS_AUTHOR)).containsEntry("Name", "");

        byte[] noHeader = utf8("z".repeat(8192));
        assertThat(FileHeaders.read(noHeader, NAME_VERSION_STATUS_AUTHOR))
                .containsExactly(entry("Name", ""), entry("Version", ""), entry("Status", ""), entry("Author", ""));

        byte[] leadingNul = utf8("\u0000\u0000\u0000Theme Name: afternul\n\u0000Version: 3\n");
        assertThat(FileHeaders.read(leadingNul, NAME_VERSION_STATUS_AUTHOR))
                .containsExactly(entry("Name", ""), entry("Version", ""), entry("Status", ""), entry("Author", ""));

        // ten thousand requested headers over a full 8 KB of lines stay bounded
        Map<String, String> many = new LinkedHashMap<>();
        for (int i = 0; i < 10_000; i++) {
            many.put("k" + i, "Header " + i);
        }
        byte[] lines = utf8("* Header 9999: last\n".repeat(410));
        Map<String, String> read = bounded("10,000 headers", 10_000, () -> FileHeaders.read(lines, many));
        assertThat(read).hasSize(10_000).containsEntry("k9999", "last").containsEntry("k9998", "");
        assertThat(read.values().stream().filter(value -> !value.isEmpty())).containsExactly("last");

        assertThat(FileHeaders.read(new byte[0], NAME_VERSION_STATUS_AUTHOR))
                .containsExactly(entry("Name", ""), entry("Version", ""), entry("Status", ""), entry("Author", ""));
    }

    static byte[] styleSheet(String theme) throws IOException {
        try (InputStream in = FileHeadersTest.class.getResourceAsStream("/headers/" + theme + "/style.css")) {
            assertThat(in).as(theme).isNotNull();
            return in.readAllBytes();
        }
    }

    static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /** One byte per character: {@code \u00C3} is the byte 0xC3. */
    static byte[] latin1(String bytes) {
        return bytes.getBytes(StandardCharsets.ISO_8859_1);
    }

    static Map<String, String> headers(String... keysAndNames) {
        Map<String, String> headers = new LinkedHashMap<>();
        for (int i = 0; i < keysAndNames.length; i += 2) {
            headers.put(keysAndNames[i], keysAndNames[i + 1]);
        }
        return headers;
    }
}
