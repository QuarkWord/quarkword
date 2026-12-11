package org.quarkword.lib.wpformatting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.lib.wpformatting.WordCountType.CHARACTERS_EXCLUDING_SPACES;
import static org.quarkword.lib.wpformatting.WordCountType.CHARACTERS_INCLUDING_SPACES;
import static org.quarkword.lib.wpformatting.WordCountType.WORDS;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Values recorded from WordPress 7.1.3's time-to-read counter on PHP 8.4. */
class ReadingTimeTest {

    /** Words, characters without spaces and characters with them. */
    private static void counts(String text, int words, int excluding, int including) {
        assertThat(ReadingTime.count(text, WORDS)).as("words of %s", text).isEqualTo(words);
        assertThat(ReadingTime.count(text, CHARACTERS_EXCLUDING_SPACES))
                .as("characters without spaces of %s", text)
                .isEqualTo(excluding);
        assertThat(ReadingTime.count(text, CHARACTERS_INCLUDING_SPACES))
                .as("characters with spaces of %s", text)
                .isEqualTo(including);
    }

    @Test
    void sampleOfEachType() {
        counts("Héllo wörld — it's 3 o'clock&nbsp;now; 日本語のテキスト 😀 a--b", 9, 40, 49);
    }

    @Test
    void blankAndComments() {
        counts("  ", 0, 0, 0);
        counts("\u0000", 0, 0, 0);
        counts("<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->", 1, 1, 1);
        counts("<p>a</p><p>b</p>", 2, 2, 2);
        counts("a<!-- x\ny -->b", 1, 2, 2);
        counts("a<!-- x", 2, 6, 7);
        counts("<!-- <a --> x -->y", 1, 1, 1);
        counts("a<!--->b-->c", 1, 2, 2);
    }

    @Test
    void tagsNeedALetterAndAClosingBracket() {
        counts("<P>a</P>b", 2, 2, 2);
        counts("a<b", 1, 3, 3);
        counts("a <b\nc> d", 2, 2, 4);
        counts("<1>x", 1, 4, 4);
        counts("< p>x", 1, 4, 5);
        counts("</>", 0, 3, 3);
        counts("a<scr<ipt>b", 2, 2, 2);
        counts("<K>x", 1, 4, 4);
        counts("<a <!-- b> c -->d", 2, 5, 7);
    }

    @Test
    void entitiesAndSpaces() {
        counts("a&nbsp;b", 2, 2, 3);
        counts("a&NbSp;b", 2, 2, 3);
        counts("a&#160;b", 2, 2, 3);
        counts("a&#xA0;b", 1, 3, 3);
        counts("a&a b;c", 2, 6, 7);
        counts("a&;b", 1, 4, 4);
        counts("x&a;b;y", 1, 5, 5);
        counts("x&　;y", 1, 3, 3);
        counts("x& ;y", 2, 4, 5);
        counts("a&<b>;c", 2, 4, 4);
        counts("&#128512; x", 1, 2, 3);
    }

    @Test
    void dashesPunctuationAndWhiteSpace() {
        counts("1 2 3", 0, 3, 5);
        counts("a—b", 2, 3, 3);
        counts("a–b", 1, 3, 3);
        counts("a---b", 2, 5, 5);
        counts("a-&amp;-b", 2, 5, 5);
        counts("a&--;b", 1, 3, 3);
        counts("a　b", 2, 2, 3);
        counts("a b", 1, 2, 3);
        counts("a\u0085b", 1, 2, 3);
        counts("a b", 1, 2, 2);
        counts("x­x", 1, 3, 2);
        counts("a\u001cb", 1, 3, 3);
        counts("a﻿b", 1, 3, 3);
        counts("😀😀 x", 2, 3, 4);
        counts("ab̀c", 1, 4, 4);
        counts("a\tb\u000bc\fd\re", 5, 5, 5);
    }

    @Test
    void passwordFormTextCounts13() {
        String form = "<form action=\"https://example.com/wp-login.php?action=postpass\" class=\"post-password-form\""
                + " method=\"post\"><input type=\"hidden\" name=\"redirect_to\" value=\"https://example.com/?p=10\" />"
                + "\n\t<p>This content is password-protected. To view it, please enter the password below.</p>"
                + "\n\t<p><label for=\"pwbox-10\">Password: <input name=\"post_password\" id=\"pwbox-10\""
                + " type=\"password\" spellcheck=\"false\" required size=\"20\" /></label> <input type=\"submit\""
                + " name=\"Submit\" value=\"Enter\" /></p></form>\n\t";
        assertThat(ReadingTime.count(form, WORDS)).isEqualTo(13);
    }

    @Test
    void hostileTextIsLinear() {
        bounded("words", 400_000, () -> ReadingTime.count("word ".repeat(100_000), WORDS));
        assertThat(ReadingTime.count("word ".repeat(100_000), WORDS)).isEqualTo(100_000);
        for (String unit : new String[] {"<a", "<!--", "&", "&;", "&a", "--", "<a>", "😀"}) {
            String text = unit.repeat(1_000_000 / unit.length());
            for (WordCountType type : WordCountType.values()) {
                bounded(unit + " " + type, text.length(), () -> ReadingTime.count(text, type));
            }
        }
    }

    /**
     * An unclosed comment opener followed by 999,999 bytes counts as the shorter texts of its shape count in WordPress
     * (2 words; every character but the space), where WordPress's comment pattern gives up and counts 0 (D13).
     */
    @Test
    void unclosedCommentPastTheBacktrackLimitIsCounted() {
        String text = "a <!--" + "x".repeat(999_999);
        assertThat(bounded("words", text.length(), () -> ReadingTime.count(text, WORDS)))
                .isEqualTo(2);
        assertThat(ReadingTime.count(text, CHARACTERS_EXCLUDING_SPACES)).isEqualTo(1_000_004);
        assertThat(ReadingTime.count(text, CHARACTERS_INCLUDING_SPACES)).isEqualTo(1_000_005);
        // just below the limit WordPress gives the same counts (2; 1,000,003 and 1,000,004 for 999,998 bytes)
        String shorter = "a <!--" + "x".repeat(999_998);
        assertThat(ReadingTime.count(shorter, WORDS)).isEqualTo(2);
        assertThat(ReadingTime.count(shorter, CHARACTERS_EXCLUDING_SPACES)).isEqualTo(1_000_003);
    }

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            assertThat(threads.getCurrentThreadAllocatedBytes() - before)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }
}
