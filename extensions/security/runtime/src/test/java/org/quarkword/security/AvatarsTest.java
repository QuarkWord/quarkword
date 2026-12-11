package org.quarkword.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.UserId;

class AvatarsTest {

    @Test
    void gravatarSha256OfTheTrimmedLowerCasedEmail() {
        ObjectNode urls = Avatars.urls(Optional.of("  Carol@QuarkPress.test "), options(Map.of()))
                .orElseThrow();
        String hash = sha256Hex("carol@quarkpress.test");
        // the address is test data: the hash WordPress gave it (REST verification list item 24) pins the rule
        assertThat(hash).isEqualTo("b2b80e9a91cf0031a0929970d723ec1a622ab9f122eedb00a13c11a1caa42f9c");
        assertThat(urls.toString())
                .isEqualTo("{\"24\":\"https://secure.gravatar.com/avatar/" + hash + "?s=24&d=mm&r=g\","
                        + "\"48\":\"https://secure.gravatar.com/avatar/" + hash + "?s=48&d=mm&r=g\","
                        + "\"96\":\"https://secure.gravatar.com/avatar/" + hash + "?s=96&d=mm&r=g\"}");
        // no address (or PHP's false "0"): WordPress hashes nothing
        assertThat(Avatars.urls(Optional.empty(), options(Map.of()))
                        .orElseThrow()
                        .get("24")
                        .asText())
                .isEqualTo("https://secure.gravatar.com/avatar/?s=24&d=mm&r=g");
        assertThat(Avatars.urls(Optional.of(""), options(Map.of()))
                        .orElseThrow()
                        .get("96")
                        .asText())
                .isEqualTo("https://secure.gravatar.com/avatar/?s=96&d=mm&r=g");
        assertThat(Avatars.urls(Optional.of("0"), options(Map.of()))
                        .orElseThrow()
                        .get("48")
                        .asText())
                .isEqualTo("https://secure.gravatar.com/avatar/?s=48&d=mm&r=g");
        assertThat(Avatars.urls(Optional.of("a@b.c"), options(Map.of("show_avatars", ""))))
                .isEmpty();
        assertThat(Avatars.urls(Optional.of("a@b.c"), options(Map.of("show_avatars", "0"))))
                .isEmpty();
        assertThat(Avatars.urls(Optional.of("a@b.c"), options(Map.of("show_avatars", "1"))))
                .isPresent();
        assertThat(Avatars.urls(
                                Optional.of("a@b.c"),
                                options(Map.of("avatar_default", "identicon", "avatar_rating", "PG")))
                        .orElseThrow()
                        .get("24")
                        .asText())
                .endsWith("?s=24&d=identicon&r=pg");
        assertThat(Avatars.urls(Optional.of("a@b.c"), options(Map.of("avatar_default", "mystery")))
                        .orElseThrow()
                        .get("96")
                        .asText())
                .endsWith("?s=96&d=mm&r=g");
    }

    @Test
    void theDefaultImageAndRatingOptions() {
        assertThat(url(Map.of("avatar_default", "mysteryman"))).endsWith("?s=24&d=mm&r=g");
        assertThat(url(Map.of("avatar_default", "gravatar_default"))).endsWith("?s=24&r=g");
        assertThat(url(Map.of("avatar_default", ""))).endsWith("?s=24&r=g");
        assertThat(url(Map.of("avatar_rating", ""))).endsWith("?s=24&d=mm");
        assertThat(url(Map.of("avatar_default", "", "avatar_rating", "")))
                .endsWith("/avatar/" + sha256Hex("a@b.c") + "?s=24");
        assertThat(url(Map.of("avatar_default", "blank", "avatar_rating", "X"))).endsWith("?s=24&d=blank&r=x");
    }

    @Test
    void theInitialsDefaultAddsTheNamesInitialsLast() {
        Map<String, String> initials = Map.of("avatar_default", "initials");
        assertThat(named("a@b.c", "Jane Doe", initials))
                .isEqualTo("https://secure.gravatar.com/avatar/" + sha256Hex("a@b.c")
                        + "?s=24&d=initials&r=g&initials=JD");
        // the first character and the one after the last space; the case is kept
        assertThat(named("a@b.c", "jane mary doe", initials)).endsWith("&initials=jd");
        // one word: its first two characters
        assertThat(named("a@b.c", "Cher", initials)).endsWith("&initials=Ch");
        assertThat(named("a@b.c", "X", initials)).endsWith("&initials=X");
        // a Han, Hiragana, Katakana or Hangul character: the first two characters, rawurlencoded
        String han = new String(new int[] {0x5C71, 0x7530, 0x0020, 0x592A, 0x90CE}, 0, 5);
        assertThat(named("a@b.c", han, initials)).endsWith("&initials=%E5%B1%B1%E7%94%B0");
        // WordPress takes the last space's byte offset as a character offset: "Zo" + e-diaeresis + " Smith" gives "Zm"
        assertThat(named("a@b.c", "Zo\u00EB Smith", initials)).endsWith("&initials=Zm");
        // a trailing space: only the first character
        assertThat(named("a@b.c", "Jane ", initials)).endsWith("&initials=J");
        // no address: no hash, the initials still added
        assertThat(named("", "Jane Doe", initials))
                .isEqualTo("https://secure.gravatar.com/avatar/?s=24&d=initials&r=g&initials=JD");
        // no name: no initials parameter; another default: none either
        assertThat(named("a@b.c", "", initials)).endsWith("?s=24&d=initials&r=g");
        assertThat(named("a@b.c", "Jane Doe", Map.of())).endsWith("?s=24&d=mm&r=g");
        assertThat(named("a@b.c", "Jane Doe", Map.of("avatar_default", "initials", "avatar_rating", "")))
                .endsWith("?s=24&d=initials&initials=JD");
    }

    @Test
    void oneUrlOfAnySizeIsBuiltAsTheSetIs() {
        String hash = sha256Hex("a@b.c");
        assertThat(Avatars.url("A@b.c ", 64, options(Map.of())))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=64&d=mm&r=g");
        assertThat(Avatars.url("a@b.c", 128, options(Map.of("avatar_default", "identicon", "avatar_rating", "PG"))))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=128&d=identicon&r=pg");
        assertThat(Avatars.url(Optional.of("a@b.c"), "Jane Doe", 128, options(Map.of("avatar_default", "initials"))))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=128&d=initials&r=g&initials=JD");
        // the two-argument form has no name, so no initials; no address, no hash
        assertThat(Avatars.url("a@b.c", 64, options(Map.of("avatar_default", "initials"))))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=64&d=initials&r=g");
        assertThat(Avatars.url(Optional.empty(), "", 64, options(Map.of())))
                .contains("https://secure.gravatar.com/avatar/?s=64&d=mm&r=g");
        // the same honouring of show_avatars as the set
        assertThat(Avatars.url("a@b.c", 64, options(Map.of("show_avatars", "0"))))
                .isEmpty();
        assertThat(Avatars.url(Optional.of("a@b.c"), "Jane Doe", 128, options(Map.of("show_avatars", ""))))
                .isEmpty();
        // a size of 0 is WordPress's default 96, a negative size its absolute value (absint)
        assertThat(Avatars.url("a@b.c", 0, options(Map.of())))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=96&d=mm&r=g");
        assertThat(Avatars.url("a@b.c", -64, options(Map.of())))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=64&d=mm&r=g");
        assertThat(Avatars.url("a@b.c", Integer.MIN_VALUE, options(Map.of())))
                .contains("https://secure.gravatar.com/avatar/" + hash + "?s=2147483648&d=mm&r=g");
        assertThat(Avatars.forcedDefault(0, options(Map.of()))).startsWith("https://secure.gravatar.com/avatar/?s=96&");
    }

    @Test
    void optionsStoredAsZeroAreDroppedAsWordPressDropsThem() {
        assertThat(url(Map.of("avatar_default", "0"))).endsWith("/avatar/" + sha256Hex("a@b.c") + "?s=24&r=g");
        assertThat(url(Map.of("avatar_rating", "0"))).endsWith("/avatar/" + sha256Hex("a@b.c") + "?s=24&d=mm");
        assertThat(url(Map.of("avatar_default", "0", "avatar_rating", "0")))
                .endsWith("/avatar/" + sha256Hex("a@b.c") + "?s=24");
        // only the exact text "0" is false in PHP
        assertThat(url(Map.of("avatar_default", "00", "avatar_rating", "00"))).endsWith("?s=24&d=00&r=00");
        assertThat(Avatars.forcedDefault(24, options(Map.of("avatar_default", "0", "avatar_rating", "0"))))
                .isEqualTo("https://secure.gravatar.com/avatar/?s=24&f=y");
    }

    @Test
    void foundFlagFollowsTheHash() {
        Optional<Avatars.AvatarData> bob =
                Avatars.data(Optional.of(" Bob.Writer@Example.COM "), "", 48, options(Map.of()));
        // the hash and URL WordPress gave this address
        assertThat(bob)
                .contains(new Avatars.AvatarData(
                        "https://secure.gravatar.com/avatar/"
                                + "a76c76ed8af8f08d093fa95f70b7f350a18cb919d4c4b3d486840aa374008f3a?s=48&d=mm&r=g",
                        true));
        // no address, an empty one or PHP's false "0": no hash, so no avatar found
        Avatars.AvatarData none = new Avatars.AvatarData("https://secure.gravatar.com/avatar/?s=24&d=mm&r=g", false);
        assertThat(Avatars.data(Optional.empty(), "", 24, options(Map.of()))).contains(none);
        assertThat(Avatars.data(Optional.of(""), "", 24, options(Map.of()))).contains(none);
        assertThat(Avatars.data(Optional.of("0"), "", 24, options(Map.of()))).contains(none);
        // a size of 0 is 96, a negative size its absolute value, as url() takes them
        assertThat(Avatars.data(Optional.of("a@b.c"), "", 0, options(Map.of()))
                        .orElseThrow()
                        .url())
                .endsWith("?s=96&d=mm&r=g");
        assertThat(Avatars.data(Optional.of("a@b.c"), "", -5, options(Map.of()))
                        .orElseThrow()
                        .url())
                .endsWith("?s=5&d=mm&r=g");
        // the name gives the initials with that default image, as url() gives them
        assertThat(Avatars.data(Optional.of("a@b.c"), "Jane Doe", 24, options(Map.of("avatar_default", "initials")))
                        .orElseThrow()
                        .url())
                .isEqualTo(
                        Avatars.url(Optional.of("a@b.c"), "Jane Doe", 24, options(Map.of("avatar_default", "initials")))
                                .orElseThrow());
        assertThat(Avatars.data(Optional.of("a@b.c"), "", 24, options(Map.of("show_avatars", "0"))))
                .isEmpty();
    }

    @Test
    void sizesAreReadAsPhpsAbsoluteValueOfAnInteger() {
        // the sizes WordPress's get_avatar_data wrote for these integers
        assertThat(sizeParameter(Long.MAX_VALUE)).isEqualTo("9223372036854775807");
        assertThat(sizeParameter(-4611686018427387905L)).isEqualTo("4611686018427387905");
        assertThat(sizeParameter(-5)).isEqualTo("5");
        assertThat(sizeParameter(0)).isEqualTo("96");
        // PHP holds the absolute value of the smallest integer as a float, written with 14 digits and encoded
        assertThat(sizeParameter(Long.MIN_VALUE)).isEqualTo("9.2233720368548E%2B18");
    }

    /** The {@code s} parameter of the URL {@link Avatars#data} gives for {@code size}. */
    private static String sizeParameter(long size) {
        String url = Avatars.data(Optional.of("a@b.c"), "", size, options(Map.of()))
                .orElseThrow()
                .url();
        return url.substring(url.indexOf("?s=") + 3, url.indexOf("&d="));
    }

    @Test
    void initialsOfAnEscapedDisplayName() {
        // the display name as WordPress stores it, escaped; the initials WordPress gave it
        assertThat(Avatars.data(
                                Optional.of("Bob.Writer@Example.COM"),
                                "Bob Writer &amp; \"Co\"",
                                32,
                                options(Map.of("avatar_default", "initials")))
                        .orElseThrow()
                        .url())
                .isEqualTo("https://secure.gravatar.com/avatar/"
                        + "a76c76ed8af8f08d093fa95f70b7f350a18cb919d4c4b3d486840aa374008f3a"
                        + "?s=32&d=initials&r=g&initials=B%22");
    }

    @Test
    void sharedMarksOfTheseScriptsCountAsTheyDoForPhp() {
        // PHP's script classes include characters these scripts share with others; the values WordPress gave
        Map<String, String> initials = Map.of("avatar_default", "initials");
        assertThat(named("a@b.c", "Gal\u00B7la Puig", initials)).endsWith("&initials=Ga");
        assertThat(named("a@b.c", "\u30FC a", initials)).endsWith("&initials=%E3%83%BC%20");
        assertThat(named("a@b.c", "Bob\u3001Writer x", initials)).endsWith("&initials=Bo");
    }

    @Test
    void initialsNameIsTheDisplayNameElseTheNicename() {
        assertThat(Avatars.initialsName(profile("Bob Writer", "bob"))).isEqualTo("Bob Writer");
        assertThat(Avatars.initialsName(profile("", "bob"))).isEqualTo("bob");
    }

    private static UserProfile profile(String displayName, String nicename) {
        return new UserProfile(
                UserId.of(7),
                "subject",
                displayName,
                nicename,
                Optional.empty(),
                Optional.empty(),
                Instant.EPOCH,
                Optional.empty(),
                Optional.empty());
    }

    private static String named(String email, String name, Map<String, String> values) {
        return Avatars.urls(Optional.of(email), name, options(values))
                .orElseThrow()
                .get("24")
                .asText();
    }

    private static String url(Map<String, String> values) {
        return Avatars.urls(Optional.of("a@b.c"), options(values))
                .orElseThrow()
                .get("24")
                .asText();
    }

    @Test
    void onlyAsciiLettersAreLowerCasedAndOnlyPhpWhitespaceTrimmed() {
        // PHP's strtolower leaves non-ASCII letters alone; trim strips tabs and line ends but not a no-break space
        String upper = "\u00C9@X.TEST";
        assertThat(Avatars.urls(Optional.of("\t" + upper + "\n"), options(Map.of()))
                        .orElseThrow()
                        .get("24")
                        .asText())
                .contains(sha256Hex("\u00C9@x.test"));
        assertThat(Avatars.urls(Optional.of("\u00A0a@b.c"), options(Map.of()))
                        .orElseThrow()
                        .get("24")
                        .asText())
                .contains(sha256Hex("\u00A0a@b.c"));
    }

    private static String sha256Hex(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Site options holding {@code values} as texts. */
    private static SiteOptions options(Map<String, String> values) {
        return new SiteOptions() {
            @Override
            public Optional<JsonNode> get(String name) {
                return Optional.ofNullable(values.get(name)).map(TextNode::valueOf);
            }

            @Override
            public String string(String name, String fallback) {
                return values.getOrDefault(name, fallback);
            }

            @Override
            public long number(String name, long fallback) {
                return Optional.ofNullable(values.get(name))
                        .map(Long::parseLong)
                        .orElse(fallback);
            }

            @Override
            public boolean flag(String name, boolean fallback) {
                String value = values.get(name);
                return value == null ? fallback : !(value.isEmpty() || value.equals("0"));
            }
        };
    }
}
