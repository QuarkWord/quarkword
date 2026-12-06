package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrMeta;

/**
 * The rules of an attachment that need no server: the URL it is fetched from, the name of the fetched file, the folder
 * it goes to, the types never stored, the size in a refusal and what its map row keeps. The names and folders are
 * those WordPress's importer gave in recorded runs against the same URLs and headers.
 */
class AttachmentRulesTest {

    private static final String BASE = "http://127.0.0.1:8099";

    /** The first extension of the types the names here meet, as the media library lists them. */
    private static final Function<String, Optional<String>> EXTENSIONS = type ->
            Optional.ofNullable(Map.of("image/png", "png", "image/jpeg", "jpg", "image/gif", "gif", "text/html", "htm")
                    .get(type));

    private static String name(String url, String disposition, String type) {
        return AttachmentFetcher.fileName(
                url, disposition == null ? List.of() : List.of(disposition), type, EXTENSIONS);
    }

    private static WxrItem item(String attachmentUrl, String guid) {
        return WxrItem.builder()
                .postType("attachment")
                .attachmentUrl(attachmentUrl)
                .guid(guid)
                .build();
    }

    @Test
    void theAttachmentUrlComesBeforeTheGuid() {
        String old = BASE + "/old";
        assertThat(AttachmentStep.remoteUrl(item(BASE + "/a/both.png", BASE + "/a/never.png"), old))
                .isEqualTo(BASE + "/a/both.png");
        assertThat(AttachmentStep.remoteUrl(item(null, BASE + "/a/guid.png"), old))
                .isEqualTo(BASE + "/a/guid.png");
        assertThat(AttachmentStep.remoteUrl(item("", BASE + "/a/guid.png"), old))
                .isEqualTo(BASE + "/a/guid.png");
        assertThat(AttachmentStep.remoteUrl(item(null, null), old)).isEmpty();
    }

    @Test
    void aPathIsReadUnderTheBaseUrl() {
        assertThat(AttachmentStep.remoteUrl(item("/wp-content/uploads/2018/07/rel.png", null), BASE + "/old"))
                .isEqualTo(BASE + "/old/wp-content/uploads/2018/07/rel.png");
        assertThat(AttachmentStep.remoteUrl(item("/wp-content/a.png", null), BASE + "/old/"))
                .isEqualTo(BASE + "/old/wp-content/a.png");
        // a guid that is a path too
        assertThat(AttachmentStep.remoteUrl(item(null, "/a.png"), BASE)).isEqualTo(BASE + "/a.png");
        // a slash alone is no path, and a relative name is none either
        assertThat(AttachmentStep.remoteUrl(item("/", null), BASE + "/old")).isEqualTo("/");
        assertThat(AttachmentStep.remoteUrl(item("a.png", null), BASE + "/old")).isEqualTo("a.png");
    }

    @Test
    void theNameIsTheLastSegmentOfTheUrl() {
        assertThat(name(BASE + "/old/wp-content/uploads/2019/03/photo.png", null, "image/png"))
                .isEqualTo("photo.png");
        // the query and the fragment are no part of it
        assertThat(name(BASE + "/wp-content/uploads/a/query.png?x=1.gif#y.gif", null, "image/png"))
                .isEqualTo("query.png");
        assertThat(name(BASE + "/a/frag.png#x/y.gif", null, null)).isEqualTo("frag.png");
        // escapes stay as they are
        assertThat(name(BASE + "/wp-content/uploads/a/my%20photo.png", null, "image/png"))
                .isEqualTo("my%20photo.png");
        // slashes at the end are dropped
        assertThat(name(BASE + "/a/dir.png//", null, null)).isEqualTo("dir.png");
    }

    @Test
    void aUrlWithoutANameIsNamedByItsHash() {
        // as in the recorded run: the MD5 of the URL, then the extension of the type
        assertThat(name(BASE + "/?img=1", null, "image/png")).isEqualTo("c34f6489004660399b5dec7aa7f29ff8.png");
        assertThat(name("http://files.example.test", null, null)).hasSize(32);
        assertThat(name("http://files.example.test/", null, null)).hasSize(32);
    }

    @Test
    void aNameWithoutExtensionGetsTheFirstOneOfTheType() {
        assertThat(name(BASE + "/old/noext/blob", null, "image/png")).isEqualTo("blob.png");
        assertThat(name(BASE + "/typed", null, "image/jpeg")).isEqualTo("typed.jpg");
        assertThat(name(BASE + "/typed", null, "image/gif")).isEqualTo("typed.gif");
        // the type is compared as the header writes it
        assertThat(name(BASE + "/typed", null, "image/png; charset=binary")).isEqualTo("typed");
        assertThat(name(BASE + "/typed", null, "IMAGE/PNG")).isEqualTo("typed");
        assertThat(name(BASE + "/typed", null, "application/x-unknown")).isEqualTo("typed");
        assertThat(name(BASE + "/typed", null, "")).isEqualTo("typed");
        assertThat(name(BASE + "/typed", null, null)).isEqualTo("typed");
        // a name that ends in a dot has none; a name that begins with one has
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"...\"", "image/png"))
                .isEqualTo("....png");
        assertThat(name(BASE + "/cdraw", "attachment; filename=\".htaccess\"", "image/png"))
                .isEqualTo(".htaccess");
        // a name with an extension keeps it, whatever the type
        assertThat(name(BASE + "/wrongext.jpg", null, "image/png")).isEqualTo("wrongext.jpg");
    }

    @Test
    void theHeaderNamesTheFile() {
        assertThat(name(BASE + "/disp/x", "attachment; filename=\"named file.png\"", "image/png"))
                .isEqualTo("named file.png");
        assertThat(name(BASE + "/cdraw", "attachment; filename=bare.png; size=3", "image/png"))
                .isEqualTo("bare.png");
        assertThat(name(BASE + "/cdraw", "attachment;filename=nospace.png", "image/png"))
                .isEqualTo("nospace.png");
        assertThat(name(BASE + "/cdraw", "attachment; filename = spacedeq.png", "image/png"))
                .isEqualTo("spacedeq.png");
        // every double quote goes, wherever it stands
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"q\\\"uote.png\"", "image/png"))
                .isEqualTo("q\\uote.png");
        // blanks inside the quotes stay: such a name has no type the media library takes
        assertThat(name(BASE + "/cdraw", "inline; filename=\" spaced.png \"", "image/png"))
                .isEqualTo(" spaced.png ");
        // single quotes are no quotes
        assertThat(name(BASE + "/cdraw", "attachment; filename='single.png'", "image/png"))
                .isEqualTo("'single.png'");
        // the header is cut at every semicolon, also inside quotes
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"semi;colon.png\"", "image/png"))
                .isEqualTo("semi.png");
        // escapes are not decoded
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"percent%20enc.png\"", "image/png"))
                .isEqualTo("percent%20enc.png");
        // the name is taken whole: the media library drops its slashes when it cleans it
        assertThat(name(BASE + "/cd", "attachment; filename=\"../../up-header.png\"", "image/png"))
                .isEqualTo("../../up-header.png");
    }

    @Test
    void onlyAPartNamedFilenameCounts() {
        assertThat(name(BASE + "/cdraw", "attachment; FILENAME=\"upper.png\"", "image/png"))
                .isEqualTo("cdraw.png");
        assertThat(name(BASE + "/cdraw", "attachment; xfilename=\"notthis.png\"", "image/png"))
                .isEqualTo("cdraw.png");
        assertThat(name(BASE + "/cdraw", "attachment; filename*=UTF-8''star.png", "image/png"))
                .isEqualTo("cdraw.png");
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"plain.png\"; filename*=UTF-8''star.png", "image/png"))
                .isEqualTo("plain.png");
        assertThat(name(
                        BASE + "/cdraw",
                        "attachment; filename*=UTF-8''star2.png; filename=\"plain2.png\"",
                        "image/png"))
                .isEqualTo("plain2.png");
        // an empty name leaves the URL's
        assertThat(name(BASE + "/cd", "attachment; filename=\"\"", "image/png")).isEqualTo("cd.png");
        assertThat(name(BASE + "/cd", "attachment", "image/png")).isEqualTo("cd.png");
        assertThat(name(BASE + "/cd", "", "image/png")).isEqualTo("cd.png");
    }

    @Test
    void theLastNameOfTheLastHeaderCounts() {
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"first.png\"; filename=\"second.png\"", "image/png"))
                .isEqualTo("second.png");
        assertThat(AttachmentFetcher.fileName(
                        BASE + "/cd2",
                        List.of(
                                "attachment; filename=\"first-header.png\"",
                                "attachment; filename=\"second-header.png\""),
                        "image/png",
                        EXTENSIONS))
                .isEqualTo("second-header.png");
    }

    @Test
    void aNameSentAsUtf8IsReadAsUtf8() {
        // "caf\u00e9 \u00fcber.png" as UTF-8 bytes, one character each, as HTTP hands a header over
        String wire = new String(
                "attachment; filename=\"caf\u00e9 \u00fcber.png\"".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.ISO_8859_1);
        assertThat(name(BASE + "/cdraw", wire, "image/png")).isEqualTo("caf\u00e9 \u00fcber.png");
        // single bytes that are no UTF-8 stay as they are
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"caf\u00e9.png\"", "image/png"))
                .isEqualTo("caf\u00e9.png");
        // and so does text that is no run of bytes
        assertThat(name(BASE + "/cdraw", "attachment; filename=\"\u65e5\u672c.png\"", "image/png"))
                .isEqualTo("\u65e5\u672c.png");
    }

    @Test
    void aUrlIsAskedForAsWordPressAsksForIt() {
        // each as WordPress's recorded requests show it on the wire
        String png = BASE + "/kind/png/";
        assertThat(AttachmentFetcher.encoded(png + "\u0444\u043e\u0442\u043e.png"))
                .isEqualTo(png + "%D1%84%D0%BE%D1%82%D0%BE.png");
        assertThat(AttachmentFetcher.encoded(png + "caf\u00e9.png")).isEqualTo(png + "caf%C3%A9.png");
        assertThat(AttachmentFetcher.encoded(png + "\u65e5\u672c\u8a9e.png"))
                .isEqualTo(png + "%E6%97%A5%E6%9C%AC%E8%AA%9E.png");
        assertThat(AttachmentFetcher.encoded(png + "a[1].png")).isEqualTo(png + "a%5B1%5D.png");
        assertThat(AttachmentFetcher.encoded(png + "a|b.png")).isEqualTo(png + "a%7Cb.png");
        assertThat(AttachmentFetcher.encoded(png + "a{b}.png")).isEqualTo(png + "a%7Bb%7D.png");
        assertThat(AttachmentFetcher.encoded(png + "a^b.png")).isEqualTo(png + "a%5Eb.png");
        assertThat(AttachmentFetcher.encoded(png + "a\"b.png")).isEqualTo(png + "a%22b.png");
        assertThat(AttachmentFetcher.encoded(png + "a`b.png")).isEqualTo(png + "a%60b.png");
        assertThat(AttachmentFetcher.encoded(png + "a<b>.png")).isEqualTo(png + "a%3Cb%3E.png");
        assertThat(AttachmentFetcher.encoded(png + "one two.png")).isEqualTo(png + "one%20two.png");
        assertThat(AttachmentFetcher.encoded(png + "q2.png?n=\u00e9")).isEqualTo(png + "q2.png?n=%C3%A9");
        // a percent sign that starts no escape is one; an escape stays
        assertThat(AttachmentFetcher.encoded(png + "a%zz.png")).isEqualTo(png + "a%25zz.png");
        assertThat(AttachmentFetcher.encoded(png + "a%2.png")).isEqualTo(png + "a%252.png");
        assertThat(AttachmentFetcher.encoded(png + "a%")).isEqualTo(png + "a%25");
        assertThat(AttachmentFetcher.encoded(png + "%D1%84%d0%be2.png")).isEqualTo(png + "%D1%84%d0%be2.png");
        // what a URL may hold stays: the query's entity, the scheme's case, the fragment
        assertThat(AttachmentFetcher.encoded(png + "amp.png?a=1&amp;b=2")).isEqualTo(png + "amp.png?a=1&amp;b=2");
        assertThat(AttachmentFetcher.encoded("HTTP://127.0.0.1:8099/kind/png/upper-scheme.png"))
                .isEqualTo("HTTP://127.0.0.1:8099/kind/png/upper-scheme.png");
        assertThat(AttachmentFetcher.encoded(png + "a.png#top")).isEqualTo(png + "a.png#top");
        // a character outside the basic plane is its four bytes; half of one is the replacement character
        assertThat(AttachmentFetcher.encoded(png + "\ud83d\ude00.png")).isEqualTo(png + "%F0%9F%98%80.png");
        assertThat(AttachmentFetcher.encoded(png + "\ud83d.png")).isEqualTo(png + "%EF%BF%BD.png");
        // blanks around a URL are encoded too, and such a text names no host: it is refused, as in WordPress
        assertThat(AttachmentFetcher.encoded("  " + png + "trim.png  ")).isEqualTo("%20%20" + png + "trim.png%20%20");
        assertThat(AttachmentFetcher.hostOf("  " + png + "trim.png  ")).isEmpty();
        // a control character and a backslash are not encoded: with them a text is no URL
        assertThat(AttachmentFetcher.encoded(png + "a\tb\\c.png")).isEqualTo(png + "a\tb\\c.png");
        assertThat(AttachmentFetcher.hostOf(png + "a\tb.png")).isEmpty();
    }

    @Test
    void aUrlNamesItsHostAndPort() {
        assertThat(AttachmentFetcher.hostOf("http://Files.Example.test/a.png")).contains("files.example.test:80");
        assertThat(AttachmentFetcher.hostOf("https://files.example.test/a b.png"))
                .contains("files.example.test:443");
        assertThat(AttachmentFetcher.hostOf(BASE + "/a.png")).contains("127.0.0.1:8099");
        assertThat(AttachmentFetcher.hostOf("")).isEmpty();
        assertThat(AttachmentFetcher.hostOf("/wp-content/a.png")).isEmpty();
        assertThat(AttachmentFetcher.hostOf("mailto:a@example.test")).isEmpty();
        assertThat(AttachmentFetcher.hostOf(BASE + "/" + "a".repeat(AttachmentFetcher.MAX_URL)))
                .isEmpty();
    }

    @Test
    void theBoundsOfADownloadAreCheckedWhenTheyAreBuilt() {
        // what the start of an application builds: a time that is none, and a host entry that is none, stop it
        assertThat(AttachmentFetcher.bounds(Duration.ofSeconds(30), List.of("old.lan", "127.0.0.1:8099"))
                        .privateHosts())
                .containsExactlyInAnyOrder("old.lan", "127.0.0.1:8099");
        assertThat(AttachmentFetcher.bounds(Duration.ofSeconds(30), List.of()).maxRedirects())
                .isEqualTo(5);
        for (String entry : List.of("not a host", "http://old.lan", "old.lan:0", "old_lan", "-old.lan", "")) {
            assertThatThrownBy(() -> AttachmentFetcher.bounds(Duration.ofSeconds(30), List.of("old.lan", entry)))
                    .as(entry)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("quarkword.import.fetch.allowed-hosts: ");
        }
        for (Duration time : List.of(Duration.ZERO, Duration.ofSeconds(-1))) {
            assertThatThrownBy(() -> AttachmentFetcher.bounds(time, List.of()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageStartingWith("quarkword.import.fetch.timeout: ");
        }
    }

    @Test
    void theNoteOfAFileIsItsKeySizeAndHash() {
        String hash = "ab".repeat(32);
        AttachmentStep.Note note = new AttachmentStep.Note("sites/2/2021/06/blob.png", 100, hash);
        assertThat(note.text()).isEqualTo("100:" + hash + ":sites/2/2021/06/blob.png");
        assertThat(AttachmentStep.Note.parse(note.text())).contains(note);
        // a key may hold colons
        assertThat(AttachmentStep.Note.parse("7:" + hash + ":2021/06/a:b.png"))
                .contains(new AttachmentStep.Note("2021/06/a:b.png", 7, hash));
        // anything else is no note: nothing is removed for it
        for (String other : List.of(
                "",
                "2021/06/blob.png",
                "100:" + hash + ":",
                "100:" + hash,
                ":" + hash + ":2021/06/blob.png",
                "x00:" + hash + ":2021/06/blob.png",
                "-1:" + hash + ":2021/06/blob.png",
                "100:short:2021/06/blob.png",
                "99999999999999999999:" + hash + ":2021/06/blob.png")) {
            assertThat(AttachmentStep.Note.parse(other)).as(other).isEmpty();
        }
    }

    private static YearMonth folder(String attachedFile, String date) {
        List<WxrMeta> meta = new ArrayList<>();
        meta.add(new WxrMeta("other", "2001/01/x.png"));
        if (attachedFile != null) {
            meta.add(new WxrMeta("_wp_attached_file", attachedFile));
        }
        return AttachmentStep.folder(
                meta, date == null ? Optional.empty() : Optional.of(LocalDateTime.parse(date)), YearMonth.of(2026, 12));
    }

    @Test
    void theFolderIsTheAttachedFilesElseTheDates() {
        // as in the recorded runs: a photo dated 2021-05 stays in 2019/03
        assertThat(folder("2019/03/photo.png", "2021-05-05T05:05:05")).isEqualTo(YearMonth.of(2019, 3));
        assertThat(folder(null, "2021-06-06T06:06:06")).isEqualTo(YearMonth.of(2021, 6));
        // only the start of the value is read
        assertThat(folder("2019/03/../../../deep.png", "2020-01-02T03:04:05")).isEqualTo(YearMonth.of(2019, 3));
        assertThat(folder("0000/05/yearzero.png", "2020-01-02T03:04:05")).isEqualTo(YearMonth.of(0, 5));
        assertThat(folder("2019/12", "2020-01-02T03:04:05")).isEqualTo(YearMonth.of(2019, 12));
        // anything else is the date's folder
        for (String other : List.of(
                "../../etc/up.png",
                "19/03/short.png",
                "/2019/03/slash.png",
                "2019-03/dash.png",
                "20a9/03/letter.png",
                "2019/3/one.png",
                "٢٠١٩/٠٣/arabic.png",
                "2019/0",
                "",
                "photo.png")) {
            assertThat(folder(other, "2020-01-02T03:04:05")).as(other).isEqualTo(YearMonth.of(2020, 1));
        }
        // a post without a date is filed under now
        assertThat(folder(null, null)).isEqualTo(YearMonth.of(2026, 12));
        assertThat(folder("x", null)).isEqualTo(YearMonth.of(2026, 12));
    }

    @Test
    void aMonthOutsideTheCalendarIsTheDatesFolder() {
        // WordPress makes the folders 2019/13 and 2019/00 as written
        assertThat(folder("2019/13/thirteen.png", "2020-01-02T03:04:05")).isEqualTo(YearMonth.of(2020, 1));
        assertThat(folder("2019/00/zero.png", "2020-01-02T03:04:05")).isEqualTo(YearMonth.of(2020, 1));
        assertThat(folder("2019/99/x.png", "2020-01-02T03:04:05")).isEqualTo(YearMonth.of(2020, 1));
    }

    @Test
    void onlyTheFirstAttachedFileRowIsRead() {
        List<WxrMeta> meta = List.of(
                new WxrMeta("_wp_attached_file", "nowhere.png"), new WxrMeta("_wp_attached_file", "2019/03/x.png"));
        assertThat(AttachmentStep.folder(
                        meta, Optional.of(LocalDateTime.parse("2020-01-02T03:04:05")), YearMonth.of(2026, 12)))
                .isEqualTo(YearMonth.of(2020, 1));
    }

    @Test
    void markupAndScriptsAreNeverStored() {
        for (String name : List.of("page.html", "page.htm", "PAGE.HTML", "a.b.Htm", "script.js", "x.JS", ".html")) {
            assertThat(AttachmentStep.neverStored(name)).as(name).isTrue();
        }
        for (String name :
                List.of("photo.png", "html", "page.html.png", "js.pdf", "page.xhtml", "notes.json", "a.jsx")) {
            assertThat(AttachmentStep.neverStored(name)).as(name).isFalse();
        }
    }

    @Test
    void aSizeIsWrittenAsWordPressWritesIt() {
        // each as WordPress's size_format answered in a recorded run
        assertThat(AttachmentFetcher.sizeFormat(0)).isEqualTo("0 B");
        assertThat(AttachmentFetcher.sizeFormat(1)).isEqualTo("1 B");
        assertThat(AttachmentFetcher.sizeFormat(1023)).isEqualTo("1,023 B");
        assertThat(AttachmentFetcher.sizeFormat(1024)).isEqualTo("1 KB");
        assertThat(AttachmentFetcher.sizeFormat(1536)).isEqualTo("2 KB");
        assertThat(AttachmentFetcher.sizeFormat(65_536)).isEqualTo("64 KB");
        assertThat(AttachmentFetcher.sizeFormat(1_048_576)).isEqualTo("1 MB");
        assertThat(AttachmentFetcher.sizeFormat(1_572_864)).isEqualTo("2 MB");
        assertThat(AttachmentFetcher.sizeFormat(10_485_760)).isEqualTo("10 MB");
        assertThat(AttachmentFetcher.sizeFormat(10_484_736)).isEqualTo("10 MB");
        assertThat(AttachmentFetcher.sizeFormat(1_073_741_824L)).isEqualTo("1 GB");
        assertThat(AttachmentFetcher.sizeFormat(2_147_483_648L)).isEqualTo("2 GB");
        assertThat(AttachmentFetcher.sizeFormat(5_368_709_120L)).isEqualTo("5 GB");
        assertThat(AttachmentFetcher.sizeFormat(Long.MAX_VALUE)).isEqualTo("8 EB");
    }

    private static List<String> urls(JsonNode data) {
        List<String> urls = new ArrayList<>();
        data.path("urls").forEach(url -> urls.add(url.asText()));
        return urls;
    }

    @Test
    void theRowKeepsEachOldUrlOnce() {
        JsonNode same = AttachmentStep.data(BASE + "/old/a.png", BASE + "/old/a.png", BASE + "/old/a.png");
        assertThat(urls(same)).containsExactly(BASE + "/old/a.png");
        assertThat(same.has("redirect")).isFalse();
        assertThat(same.has("url")).isFalse();

        JsonNode redirected =
                AttachmentStep.data(BASE + "/old/redirect.png", BASE + "/old/?p=27", BASE + "/2017/01/target.png");
        assertThat(urls(redirected))
                .containsExactly(BASE + "/old/redirect.png", BASE + "/old/?p=27", BASE + "/2017/01/target.png");
        assertThat(redirected.path("redirect").asText()).isEqualTo(BASE + "/2017/01/target.png");

        // what is no web URL is not kept: such a text names the attachment nowhere
        JsonNode odd = AttachmentStep.data("ftp://files.example.test/x.png", "urn:uuid:1234", null);
        assertThat(urls(odd)).isEmpty();
        assertThat(urls(AttachmentStep.data("", null, null))).isEmpty();
        assertThat(urls(AttachmentStep.data("HTTPS://files.example.test/x.png", "", null)))
                .containsExactly("HTTPS://files.example.test/x.png");
        // nor is a URL longer than one that is fetched
        String longUrl = BASE + "/" + "a".repeat(AttachmentFetcher.MAX_URL);
        assertThat(urls(AttachmentStep.data(BASE + "/a.png", longUrl, longUrl))).containsExactly(BASE + "/a.png");
    }
}
