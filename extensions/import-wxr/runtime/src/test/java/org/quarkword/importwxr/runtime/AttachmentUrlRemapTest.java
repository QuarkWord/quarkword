package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.runtime.AttachmentUrlRemap.Entry;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;

class AttachmentUrlRemapTest {

    static final String OLD_PHOTO = "http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo.png";
    static final String NEW_PHOTO = "http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1.png";
    static final List<Entry> PHOTO = List.of(new Entry(OLD_PHOTO, NEW_PHOTO));

    @Test
    void fixturePost100() {
        String out = AttachmentUrlRemap.remap(BaseUrlRewriterTest.post100(), PHOTO);

        assertThat(out)
                .contains("\"url\":\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1.png\"} -->")
                .contains("<img src=\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1-300x200.png\"")
                .contains("srcset=\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1-300x200.png 300w, "
                        + "http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1.png 40w\"");
        assertThat(out)
                .as("a longer name and another file are not touched")
                .contains("and http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo2.png and")
                .contains("<a href=\"http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo-1.png\">x</a>");

        String escaped = "{\"url\":\"http:\\/\\/127.0.0.1:8099\\/old\\/wp-content\\/uploads\\/2019\\/03\\/photo.png\"}";
        assertThat(AttachmentUrlRemap.remap(escaped, PHOTO))
                .isEqualTo("{\"url\":\"http:\\/\\/127.0.0.1:8099\\/wp-content\\/uploads\\/2019\\/03\\/photo-1.png\"}");
        assertThat(AttachmentUrlRemap.remap(OLD_PHOTO + "\n123\nimage/png\n", PHOTO))
                .isEqualTo(NEW_PHOTO + "\n123\nimage/png\n");
    }

    /**
     * The base URL rewrite runs first, so its URLs already point at the site; the map then holds each attachment under
     * its original URL and under that URL rewritten, and sub-sizes are remapped in both forms.
     */
    @Test
    void rewriteThenRemapStillMapsSubSizes() {
        String site = "http://127.0.0.1:8099";
        String rewritten = BaseUrlRewriter.rewrite(BaseUrlRewriterTest.post100(), BaseUrlRewriterTest.OLD, site);
        assertThat(rewritten)
                .contains("<img src=\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-300x200.png\"");
        String movedKey = BaseUrlRewriter.rewriteUrl(OLD_PHOTO, BaseUrlRewriterTest.OLD, site);
        assertThat(movedKey).isEqualTo("http://127.0.0.1:8099/wp-content/uploads/2019/03/photo.png");

        String out = AttachmentUrlRemap.remap(
                rewritten, List.of(new Entry(OLD_PHOTO, NEW_PHOTO), new Entry(movedKey, NEW_PHOTO)));

        assertThat(out)
                .contains("<img src=\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1-300x200.png\"")
                .contains("\"url\":\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1.png\"} -->")
                .contains("srcset=\"http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1-300x200.png 300w, "
                        + "http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1.png 40w\"")
                .contains("and http://127.0.0.1:8099/wp-content/uploads/2019/03/photo2.png and");
    }

    @Test
    void aMatchEndsWhereTheFilePathEnds() {
        String photo = OLD_PHOTO;
        assertThat(AttachmentUrlRemap.remap(
                        "url(" + photo + ") '" + photo + "' " + photo + "?ver=2#x, " + photo + "&amp;" + photo + "<"
                                + photo + "]" + photo + ";",
                        PHOTO))
                .isEqualTo("url(" + NEW_PHOTO + ") '" + NEW_PHOTO + "' " + NEW_PHOTO + "?ver=2#x, " + NEW_PHOTO
                        + "&amp;" + NEW_PHOTO + "<" + NEW_PHOTO + "]" + NEW_PHOTO + ";");
        assertUnchanged(photo + ".bak " + photo + "x " + photo.replace("photo.png", "photo.PNG") + " x" + photo + " "
                + photo.replace("http:", "https:") + " " + photo.replace("2019/03/", "2019/03/a/"));
    }

    @Test
    void subSizes() {
        String dir = "http://127.0.0.1:8099/old/wp-content/uploads/2019/03/";
        String newDir = "http://127.0.0.1:8099/wp-content/uploads/2019/03/";
        assertThat(AttachmentUrlRemap.remap(
                        dir + "photo-1x1.png " + dir + "photo-12345x99999.png " + dir + "photo-150x150.png\"", PHOTO))
                .isEqualTo(newDir + "photo-1-1x1.png " + newDir + "photo-1-12345x99999.png " + newDir
                        + "photo-1-150x150.png\"");
        assertUnchanged(dir + "photo-123456x2.png " + dir + "photo-2x123456.png " + dir + "photo-x2.png "
                + dir + "photo-2x.png " + dir + "photo-300x200.jpg " + dir + "photo300x200.png " + dir
                + "photo-300x200-1.png " + dir + "-300x200.png " + dir + "photo-1-300x200.png");
    }

    @Test
    void longerStemAndExactNameWin() {
        String dir = "http://h.test/u/";
        List<Entry> entries = List.of(
                new Entry(dir + "photo.png", dir + "photo-9.png"),
                new Entry(dir + "photo-1.png", dir + "photo-1-5.png"),
                new Entry(dir + "photo-300x200.png", dir + "other.png"));
        assertThat(AttachmentUrlRemap.remap(
                        dir + "photo.png " + dir + "photo-1.png " + dir + "photo-1-300x200.png " + dir
                                + "photo-300x200.png " + dir + "photo-640x480.png",
                        entries))
                .isEqualTo(dir + "photo-9.png " + dir + "photo-1-5.png " + dir + "photo-1-5-300x200.png " + dir
                        + "other.png " + dir + "photo-9-640x480.png");
    }

    @Test
    void aRefusedNewUrlIsSkippedAndReported() {
        Entry spaces = new Entry(OLD_PHOTO, "http://h/a b.png");
        Entry relative = new Entry("http://h.test/u/b.png", "/relative.png");
        Entry quote = new Entry("http://h.test/u/c.png", "http://h/\"x");
        Entry script = new Entry("http://h.test/u/d.png", "javascript://x/%0Aalert%281%29");
        Entry ftp = new Entry("http://h.test/u/e.png", "ftp://h.test/e.png");
        Entry good = new Entry("http://h.test/u/f.png", "HTTPS://n.test/u/f-1.png");
        AttachmentUrlRemap remap = AttachmentUrlRemap.of(List.of(spaces, relative, quote, script, ftp, good));

        assertThat(remap.refused()).containsExactly(spaces, relative, quote, script, ftp);
        String text = OLD_PHOTO + " http://h.test/u/b.png http://h.test/u/c.png http://h.test/u/d.png "
                + "http://h.test/u/e.png http://h.test/u/f.png";
        assertThat(remap.remap(text)).isEqualTo(text.replace("http://h.test/u/f.png", "HTTPS://n.test/u/f-1.png"));
        // the one-call form skips them the same way
        assertThat(AttachmentUrlRemap.remap(text, List.of(spaces, good)))
                .isEqualTo(text.replace("http://h.test/u/f.png", "HTTPS://n.test/u/f-1.png"));
    }

    @Test
    void entries() {
        // an old URL that can never be found is ignored and not reported; the first of two equal keys wins
        AttachmentUrlRemap remap = AttachmentUrlRemap.of(List.of(
                new Entry("/a.png", NEW_PHOTO),
                new Entry("http://h.test/u/http://x.png", NEW_PHOTO),
                new Entry(OLD_PHOTO, NEW_PHOTO),
                new Entry(OLD_PHOTO, "http://h.test/other.png")));
        assertThat(remap.refused()).isEmpty();
        assertThat(remap.remap("/a.png http://h.test/u/http://x.png " + OLD_PHOTO))
                .isEqualTo("/a.png http://h.test/u/http://x.png " + NEW_PHOTO);
        assertThat(AttachmentUrlRemap.remap("", PHOTO)).isEmpty();
        assertThat(AttachmentUrlRemap.remap(OLD_PHOTO, List.of())).isEqualTo(OLD_PHOTO);
        // a caret survives upload-name cleaning, so it is a name character
        assertThat(AttachmentUrlRemap.remap(
                        "http://h.test/u/a^b.png http://h.test/u/a^b-10x20.png",
                        List.of(new Entry("http://h.test/u/a^b.png", "http://n.test/u/a^b-1.png"))))
                .isEqualTo("http://n.test/u/a^b-1.png http://n.test/u/a^b-1-10x20.png");
    }

    @Test
    void aUrlEndsBeforeSentencePunctuation() {
        String p = OLD_PHOTO;
        String n = NEW_PHOTO;
        assertThat(AttachmentUrlRemap.remap(
                        "See " + p + ". Or " + p + "! Or " + p + ": that. **" + p + "** and " + p + "..." + " (" + p
                                + ".) end " + p + ".",
                        PHOTO))
                .isEqualTo("See " + n + ". Or " + n + "! Or " + n + ": that. **" + n + "** and " + n + "..." + " (" + n
                        + ".) end " + n + ".");
        String size = p.replace("photo.png", "photo-300x200.png");
        assertThat(AttachmentUrlRemap.remap("See " + size + ".", PHOTO))
                .isEqualTo("See " + n.replace("photo-1.png", "photo-1-300x200.png") + ".");
        // punctuation followed by more of a name is part of another name
        assertUnchanged(p + ".bak " + p + ".webp " + p + ":8080 " + p + "!x " + p + "*.png " + p + "-x " + p + "_x " + p
                + "~ " + p + "/x " + p + "./x");
    }

    @Test
    void aUrlEndsBeforeCjkTextAndNonAsciiPunctuation() {
        String p = OLD_PHOTO;
        String n = NEW_PHOTO;
        assertThat(AttachmentUrlRemap.remap(
                        "见" + p + "，好 " + p + "好 " + p + "。 " + p + "」 " + p + "…" + " " + p + "の写真 " + p + "사진",
                        PHOTO))
                .isEqualTo("见" + n + "，好 " + n + "好 " + n + "。 " + n + "」 " + n + "…" + " " + n + "の写真 " + n + "사진");
        // a letter of a script written with spaces continues the name
        assertUnchanged(p + "é " + p + "ж " + p + "ü.png");
        // CJK file names: the name itself is matched, and a longer CJK name is another file
        String old = "http://h.test/u/照片.png";
        String moved = "http://n.test/u/照片-1.png";
        List<Entry> entries = List.of(new Entry(old, moved), new Entry("http://h.test/u/图", "http://n.test/u/图-1"));
        assertThat(AttachmentUrlRemap.remap(
                        old + "好 http://h.test/u/照片-10x20.png。 http://h.test/u/照片片.png http://h.test/u/图片.png "
                                + "http://h.test/u/图好 http://h.test/u/图。 http://h.test/u/图.好",
                        entries))
                .isEqualTo(moved + "好 http://n.test/u/照片-1-10x20.png。 http://h.test/u/照片片.png "
                        + "http://h.test/u/图片.png http://h.test/u/图好 http://n.test/u/图-1。 http://n.test/u/图-1.好");
    }

    @Test
    void subSizesOfScaledAndRotatedUploads() {
        String d = "http://old.test/u/";
        String n = "http://new.test/u/";
        List<Entry> entries = List.of(
                new Entry(d + "big-scaled.jpg", n + "big-scaled-1.jpg"),
                new Entry(d + "turn-rotated.jpg", n + "turn-rotated.jpg"),
                new Entry(d + "own-scaled.jpg", n + "own-scaled.jpg"),
                new Entry(d + "own.jpg", n + "own-2.jpg"),
                new Entry(d + "both-scaled.png", n + "both-scaled.png"),
                new Entry(d + "both-rotated.png", n + "both-rotated-1.png"),
                new Entry(d + "-scaled.jpg", n + "x.jpg"));
        AttachmentUrlRemap remap = AttachmentUrlRemap.of(entries);
        // sub-sizes named after the original map to the new attachment's sub-sizes; the attachment keeps its own
        assertThat(remap.remap(d + "big-1024x683.jpg " + d + "big-scaled.jpg " + d + "big-scaled-300x200.jpg " + d
                        + "turn-150x150.jpg"))
                .isEqualTo(n + "big-scaled-1-1024x683.jpg " + n + "big-scaled-1.jpg " + n + "big-scaled-1-300x200.jpg "
                        + n + "turn-rotated-150x150.jpg");
        // the original itself is no entry, and neither is another extension
        assertThat(remap.remap(
                        d + "big.jpg " + d + "big-1024x683.png " + d + "big-rotated-1x1.jpg " + d + "-10x10.jpg"))
                .isEqualTo(d + "big.jpg " + d + "big-1024x683.png " + d + "big-rotated-1x1.jpg " + d + "-10x10.jpg");
        // an attachment whose own name is the original's owns those sub-sizes
        assertThat(remap.remap(d + "own-150x150.jpg " + d + "own-scaled-150x150.jpg " + d + "own.jpg"))
                .isEqualTo(n + "own-2-150x150.jpg " + n + "own-scaled-150x150.jpg " + n + "own-2.jpg");
        // scaled before rotated when both exist
        assertThat(remap.remap(d + "both-10x10.png")).isEqualTo(n + "both-scaled-10x10.png");
        // the escaped-slash form
        assertThat(remap.remap("{\"u\":\"http:\\/\\/old.test\\/u\\/big-1024x683.jpg\"}"))
                .isEqualTo("{\"u\":\"http:\\/\\/new.test\\/u\\/big-scaled-1-1024x683.jpg\"}");
    }

    /** An attachment without a new file keeps its own names: nothing is written for them, nobody else takes them. */
    @Test
    void ownersWithoutANewFileKeepTheirNames() {
        String d = "http://old.test/u/";
        String n = "http://new.test/u/";
        Entry scaled = new Entry(d + "photo-scaled.jpg", n + "photo-scaled.jpg");
        Entry other = new Entry(d + "other-scaled.jpg", n + "other-scaled-1.jpg");
        String text = d + "photo-300x200.jpg " + d + "photo.jpg " + d + "photo-scaled.jpg " + d
                + "photo-scaled-10x10.jpg " + d + "other-300x200.jpg";
        String scaledOnly = d + "photo-300x200.jpg " + d + "photo.jpg " + n + "photo-scaled.jpg " + n
                + "photo-scaled-10x10.jpg " + n + "other-scaled-1-300x200.jpg";

        // without an owner, the scaled upload's entry takes the names built from its original
        assertThat(AttachmentUrlRemap.of(List.of(scaled, other)).remap(text))
                .isEqualTo(scaledOnly.replace(d + "photo-300x200.jpg", n + "photo-scaled-300x200.jpg"));
        // photo.jpg is another attachment that got no new file: its sub-sizes stay its own
        AttachmentUrlRemap owned = AttachmentUrlRemap.of(List.of(scaled, other), List.of(d + "photo.jpg"));
        assertThat(owned.remap(text)).isEqualTo(scaledOnly);
        assertThat(owned.refused()).isEmpty();
        // the same when photo.jpg is an entry whose new URL is refused, whatever the order
        Entry refused = new Entry(d + "photo.jpg", "javascript://x/photo.jpg");
        assertThat(AttachmentUrlRemap.of(List.of(scaled, other, refused)).remap(text))
                .isEqualTo(scaledOnly);
        assertThat(AttachmentUrlRemap.of(List.of(refused, other, scaled)).remap(text))
                .isEqualTo(scaledOnly);
        assertThat(AttachmentUrlRemap.of(List.of(refused, scaled)).refused()).containsExactly(refused);
        // an entry wins over an owner of the same URL; an owner that is no plain URL is ignored
        assertThat(AttachmentUrlRemap.of(List.of(scaled), List.of(d + "photo-scaled.jpg", "/photo.jpg", "x"))
                        .remap(d + "photo-scaled.jpg " + d + "photo-300x200.jpg"))
                .isEqualTo(n + "photo-scaled.jpg " + n + "photo-scaled-300x200.jpg");
        // an owner alone changes nothing, and gives its scaled original's names to nobody
        AttachmentUrlRemap owners = AttachmentUrlRemap.of(List.of(), List.of(d + "big-scaled.jpg"));
        assertThat(owners.remap(d + "big-scaled.jpg " + d + "big-10x10.jpg " + d + "big-scaled-10x10.jpg"))
                .isEqualTo(d + "big-scaled.jpg " + d + "big-10x10.jpg " + d + "big-scaled-10x10.jpg");
    }

    @Test
    void escapedFormEndsAndMixedSlashes() {
        String escaped = "http:\\/\\/127.0.0.1:8099\\/old\\/wp-content\\/uploads\\/2019\\/03\\/photo.png";
        String moved = "http:\\/\\/127.0.0.1:8099\\/wp-content\\/uploads\\/2019\\/03\\/photo-1.png";
        assertThat(AttachmentUrlRemap.remap(
                        escaped + "\\n " + escaped + "\\\" " + escaped + ". " + escaped.replace("\\/old\\/", "/old/"),
                        PHOTO))
                .isEqualTo(moved + "\\n " + moved + "\\\" " + moved + ". " + moved);
        assertUnchanged(escaped + "\\/x " + escaped + ".bak");
    }

    @Test
    void nonAsciiFileNames() {
        String old = "http://h.test/u/été.jpg";
        String moved = "http://n.test/u/été-1.jpg";
        assertThat(AttachmentUrlRemap.remap(
                        "<img src=\"http://h.test/u/été-10x20.jpg\">" + old + "\u00A0x",
                        List.of(new Entry(old, moved))))
                .isEqualTo("<img src=\"http://n.test/u/été-1-10x20.jpg\">" + moved + "\u00A0x");
    }

    /** Text without any entry's URL comes back unchanged, whatever it holds. */
    @Test
    void textWithoutEntriesKeepsEveryByte() {
        Gen<String> piece = Gens.elements(
                "http://",
                "http:\\/\\/",
                "127.0.0.1:8099",
                "/old",
                "/wp-content",
                "/uploads/2019/03/",
                "photo",
                "-300x200",
                ".png",
                "2",
                "-1",
                "\\/",
                "\"",
                " ",
                "x",
                ":",
                "//");
        Gen<String> text = Gens.lists(piece, 0, 40).map(list -> String.join("", list));
        Properties.check("attachment remap without entries", 2000, text, t -> {
            String out = AttachmentUrlRemap.remap(t, List.of(new Entry("http://other.test/a.png", NEW_PHOTO)));
            assertThat(out).isEqualTo(t);
            assertThat(AttachmentUrlRemap.remap(t, List.of(new Entry(OLD_PHOTO, OLD_PHOTO))))
                    .isEqualTo(t);
        });
    }

    private static void assertUnchanged(String text) {
        assertThat(AttachmentUrlRemap.remap(text, PHOTO)).as(text).isEqualTo(text);
    }
}
