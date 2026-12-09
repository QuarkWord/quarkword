package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wxr.WxrAuthor;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.RequiredAction;

/** The user made of an export's author, and the names authors go by in the map, outcomes and problems. */
class AuthorNamesTest {

    private static final String HASH = "$P$BQbwYReOXihWWJAdvqcXgGXK.RFhzU1";

    @Test
    void storedEntitiesAreDecodedBeforeTheIdentityProvidersNamesBecomePlainText() {
        NewUser user = AuthorNames.newUser(
                new WxrAuthor(
                        2L,
                        "alice",
                        "alice@example.test",
                        "Alice &amp; Co <b>bold</b>",
                        "Al\\ice &quot;A&quot;",
                        "O&#039;Hara &lt;i&gt;x&lt;/i&gt;"),
                Optional.empty());

        assertThat(user.username()).isEqualTo("alice");
        assertThat(user.email()).contains("alice@example.test");
        // the display name as the export has it: the profile stores it through WordPress's save filters
        assertThat(user.displayName()).isEqualTo("Alice &amp; Co <b>bold</b>");
        // a backslash is kept, and quotes come back
        assertThat(user.firstName()).contains("Al\\ice \"A\"");
        // an escaped tag is a tag once decoded, and goes
        assertThat(user.lastName()).contains("O'Hara x");
    }

    @Test
    void entitiesAreDecodedOnce() {
        NewUser user = AuthorNames.newUser(
                new WxrAuthor(1L, "a&amp;amp;b", "", "Tom &amp;amp; Jerry &amp;lt;3", "", ""), Optional.empty());

        assertThat(user.username()).isEqualTo("a&amp;b");
        assertThat(user.displayName()).isEqualTo("Tom &amp;amp; Jerry &amp;lt;3");
    }

    @Test
    void theLoginIsDecodedAndOtherwiseSentAsItIs() {
        NewUser user = AuthorNames.newUser(
                new WxrAuthor(9L, "a&amp;b <i>", "amp@example.test", "", "First", "Last"), Optional.empty());

        assertThat(user.username()).isEqualTo("a&b <i>");
        assertThat(user.displayName()).isEmpty();
        assertThat(user.firstName()).contains("First");
        assertThat(user.lastName()).contains("Last");

        assertThat(AuthorNames.newUser(new WxrAuthor(6L, "José Ñ", "", "José", "", ""), Optional.empty())
                        .username())
                .isEqualTo("José Ñ");
    }

    @Test
    void withoutAHashTheUserMustChooseAPassword() {
        WxrAuthor author = new WxrAuthor(2L, "alice", "alice@example.test", "Alice", "", "");

        NewUser without = AuthorNames.newUser(author, Optional.empty());
        assertThat(without.password()).isEmpty();
        assertThat(without.requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);

        NewUser with = AuthorNames.newUser(author, Optional.of(PasswordHash.wordpress(HASH)));
        assertThat(with.password()).map(PasswordHash::value).contains(HASH);
        assertThat(with.requiredActions()).isEmpty();
    }

    @Test
    void anAddressThatIsNotOneIsLeftOut() {
        for (String email : new String[] {"not an address", "a@b", "x".repeat(200) + "@example.test", " "}) {
            NewUser user = AuthorNames.newUser(new WxrAuthor(2L, "alice", email, "Alice", "", ""), Optional.empty());

            assertThat(user.email()).as(email).isEmpty();
            assertThat(user.username()).isEqualTo("alice");
            assertThat(user.requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        }
        // absent fields are empty ones
        NewUser bare = AuthorNames.newUser(new WxrAuthor(null, "alice", null, null, null, null), Optional.empty());
        assertThat(bare.email()).isEmpty();
        assertThat(bare.displayName()).isEmpty();
        assertThat(bare.firstName()).isEmpty();
    }

    @Test
    void aLoginThatCannotBeAUsersIsRefusedWithoutQuotingIt() {
        for (String login : new String[] {"", "0", " alice", "alice ", "x".repeat(61), "   "}) {
            assertThatThrownBy(() -> AuthorNames.newUser(
                            new WxrAuthor(8L, login, "secret@example.test", "Long", "", ""), Optional.empty()))
                    .as(login)
                    .isInstanceOfSatisfying(
                            IllegalArgumentException.class,
                            refused -> assertThat(refused.getMessage())
                                    .doesNotContain("secret@example.test")
                                    .doesNotContain("xxxx"));
        }
        assertThatThrownBy(() -> AuthorNames.newUser(null, Optional.empty())).isInstanceOf(NullPointerException.class);
    }

    @Test
    void keysTellLoginsApartThatTheKeyColumnWouldNot() {
        assertThat(AuthorNames.key("alice")).isEqualTo("alice");
        assertThat(AuthorNames.key("")).isEmpty();
        assertThat(AuthorNames.key("x".repeat(255))).hasSize(255);

        // longer than the column, ending in a space (which MySQL's comparison ignores), or looking like a hashed key
        String padded = AuthorNames.key("alice ");
        String longer = AuthorNames.key("x".repeat(256));
        String lookalike = AuthorNames.key(longer);
        assertThat(Set.of("alice", padded, AuthorNames.key("alice  "), longer, lookalike))
                .hasSize(5);
        assertThat(padded).startsWith("sha256:").hasSize(71).doesNotEndWith(" ");
        assertThat(longer).startsWith("sha256:").hasSize(71);
        assertThat(lookalike).startsWith("sha256:").isNotEqualTo(longer);
        assertThat(AuthorNames.key("x".repeat(256))).isEqualTo(longer);
    }

    @Test
    void labelsAndShownNamesAreBounded() {
        assertThat(AuthorNames.label("alice")).isEqualTo("alice");
        assertThat(AuthorNames.label("x".repeat(255))).hasSize(255);
        String label = AuthorNames.label("x".repeat(5_000_000));
        assertThat(label).startsWith("x".repeat(80) + "\u2026 (sha256:").hasSizeLessThan(120);
        assertThat(AuthorNames.label("x".repeat(256))).isNotEqualTo(AuthorNames.label("x".repeat(257)));

        assertThat(AuthorNames.shortened("Other Admin")).isEqualTo("Other Admin");
        // a surrogate pair is not cut in half
        String astral = "a".repeat(79) + "\ud83d\ude00" + "b".repeat(100);
        assertThat(AuthorNames.shortened(astral)).isEqualTo("a".repeat(79) + "\u2026");
        assertThat(AuthorNames.shortened("a".repeat(78) + "\ud83d\ude00" + "b".repeat(100)))
                .isEqualTo("a".repeat(78) + "\ud83d\ude00\u2026");
    }
}
