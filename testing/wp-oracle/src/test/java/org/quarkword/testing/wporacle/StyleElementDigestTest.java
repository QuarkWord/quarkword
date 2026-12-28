package org.quarkword.testing.wporacle;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StyleElementDigestTest {

    @Test
    void elementInTheMiddleBecomesItsLineAndKeepsTheLineFeedAfterIt() {
        String page = "<head>\n<link rel='x' />\n<style id=\"x\">\nb{c}\n</style>\n<style id=\"y\">d</style>\n</head>";
        assertThat(StyleElementDigest.digest(page, "x"))
                .isEqualTo("<head>\n<link rel='x' />\n"
                        + "<!-- x 28 a5d8c81040d84b63039a0f66198f8648153d5d04e20ed641dbcd55e2250b6e7a -->\n"
                        + "<style id=\"y\">d</style>\n</head>");
    }

    @Test
    void elementAtTheEnd() {
        assertThat(StyleElementDigest.digest("a<style id=\"x\">q</style>", "x"))
                .isEqualTo("a<!-- x 23 4a6696bfe1740e75fde4a1202ee5da39aca0536e2058884d63a1d4ef7dca369e -->");
    }

    @Test
    void onlyTheFirstElementIsReplaced() {
        String page = "<style id=\"x\">q</style><style id=\"x\">q</style>";
        assertThat(StyleElementDigest.digest(page, "x"))
                .isEqualTo("<!-- x 23 4a6696bfe1740e75fde4a1202ee5da39aca0536e2058884d63a1d4ef7dca369e -->"
                        + "<style id=\"x\">q</style>");
    }

    @Test
    void lengthCountsUtf8BytesAndTheEndTagIgnoresLetterCase() {
        // later attributes are allowed; the end tag may be upper case and carry a space
        assertThat(StyleElementDigest.digest("<style id=\"x\" media=\"all\">\u00e9</STYLE >\n", "x"))
                .isEqualTo("<!-- x 37 0b515dd584b830b98fd7bf03c3517a26dfd59fc5a828f9273f604cedc3981860 -->\n");
    }

    @Test
    void attributesInAnotherOrderOrAnotherIdAreNotMatched() {
        String page =
                "<style media=\"all\" id=\"x\">q</style>\n<style id=\"xy\">q</style>\n<style id=\"x-y\">q</style>";
        assertThat(StyleElementDigest.digest(page, "x")).isEqualTo(page);
    }

    @Test
    void anEndTagInsideACommentIsStillTheEnd() {
        // raw text ends at the first end tag, as an HTML parser reads it: the comment does not hide it
        assertThat(StyleElementDigest.digest("<style id=\"x\">/* <!-- </style> --> */q</style>\n", "x"))
                .isEqualTo("<!-- x 30 60a21680c327c17b3ad6929db7678a7ace36253f53627c7ddea503ab13d2f56b -->"
                        + " --> */q</style>\n");
    }

    @Test
    void aLongerTagNameIsNoEndTag() {
        assertThat(StyleElementDigest.digest("<style id=\"x\">q</styles></style>", "x"))
                .isEqualTo("<!-- x 32 0cc191907c460603dbb29b0f21098bf33a948f8c2be55d398f505648f059d698 -->");
    }

    @Test
    void withoutAnElementOrItsEndThePageIsUnchanged() {
        assertThat(StyleElementDigest.digest("<head></head>", "x")).isEqualTo("<head></head>");
        assertThat(StyleElementDigest.digest("", "x")).isEmpty();
        assertThat(StyleElementDigest.digest("<style id=\"x\">q</styl", "x")).isEqualTo("<style id=\"x\">q</styl");
        assertThat(StyleElementDigest.digest("<style id=\"x\"", "x")).isEqualTo("<style id=\"x\"");
    }

    @Test
    void theGlobalStylesLine() {
        assertThat(StyleElementDigest.line(
                        "global-styles-inline-css", "<style id=\"global-styles-inline-css\">\n:root{--a:1}\n</style>"))
                .isEqualTo("<!-- global-styles-inline-css 59 "
                        + "9846113c0b570e4e64d90177b8909399b611d02c5ed90eae13f2cba758706461 -->");
    }
}
