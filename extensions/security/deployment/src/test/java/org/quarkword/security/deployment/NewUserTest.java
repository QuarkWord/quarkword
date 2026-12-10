package org.quarkword.security.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.security.NewUser;
import org.quarkword.security.PasswordHash;
import org.quarkword.security.RequiredAction;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;

/**
 * The bounds of a user to import. WordPress 7.1.3's {@code wp_insert_user} refuses an empty login, {@code 0} and a
 * login of more than 60 characters (checked with the real function); QuarkWord also refuses a padded login, which
 * WordPress would trim.
 */
class NewUserTest {

    private static NewUser user(String username) {
        return NewUser.of(username, "Name");
    }

    private static String repeat(String unit, int times) {
        return unit.repeat(times);
    }

    @Test
    void aUsernameHasOneToSixtyCharacters() {
        assertThat(user("a").username()).isEqualTo("a");
        assertThat(user(repeat("a", 60)).username()).hasSize(60);
        assertThatThrownBy(() -> user(repeat("a", 61)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a username has at most 60 characters: 61");
    }

    @Test
    void usernameLengthCountsCodePoints() {
        String clef = "𝄞";
        assertThat(user(repeat(clef, 60)).username()).hasSize(120);
        assertThatThrownBy(() -> user(repeat(clef, 61)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a username has at most 60 characters: 61");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", " ", "   ", "\t"})
    void anEmptyUsernameIsRefused(String username) {
        assertThatThrownBy(() -> user(username))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a username must not be empty");
    }

    @ParameterizedTest
    @ValueSource(strings = {" jdoe", "jdoe ", "\tjdoe", "jdoe\n", "jdoe\u0000", " jdoe", "jdoe ", "\u000Bjdoe"})
    void aPaddedUsernameIsRefused(String username) {
        assertThatThrownBy(() -> user(username))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a username must not start or end with whitespace");
    }

    @Test
    void innerSpacesAndOtherCharactersAreKeptForTheIdentityProviderToJudge() {
        assertThat(user("John Doe").username()).isEqualTo("John Doe");
        assertThat(user("O'Brien").username()).isEqualTo("O'Brien");
        assertThat(user("00").username()).isEqualTo("00");
    }

    @Test
    void aDisplayNameHasAtMost250Characters() {
        assertThat(NewUser.of("jdoe", repeat("d", 250)).displayName()).hasSize(250);
        assertThat(NewUser.of("jdoe", "").displayName()).isEmpty();
        assertThatThrownBy(() -> NewUser.of("jdoe", repeat("d", 251)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a display name has at most 250 characters: 251");
        assertThat(NewUser.of("jdoe", repeat("𝄞", 250)).displayName()).hasSize(500);
    }

    @Test
    void anEmailHasAtMost100Characters() {
        String hundred = repeat("e", 88) + "@example.com";
        assertThat(new NewUser("jdoe", Optional.of(hundred), "", Optional.empty(), Optional.empty(), Optional.empty())
                        .email())
                .contains(hundred);
        assertThatThrownBy(() -> new NewUser(
                        "jdoe", Optional.of("e" + hundred), "", Optional.empty(), Optional.empty(), Optional.empty()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("an e-mail has at most 100 characters: 101");
    }

    @Test
    void nothingIsNull() {
        assertThatThrownBy(() -> NewUser.of(null, "x")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> NewUser.of("x", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NewUser("x", null, "", Optional.empty(), Optional.empty(), Optional.empty()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NewUser("x", Optional.empty(), "", Optional.empty(), Optional.empty(), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void firstAndLastNamesArePlainTextWithTagsLineBreaksAndPaddingRemovedAsWordPressRemovesThem() {
        NewUser named = new NewUser(
                "jdoe",
                Optional.empty(),
                "",
                Optional.of("<i>Jane</i>\n"),
                Optional.of("<style>x</style> "),
                Optional.empty());
        assertThat(named.firstName()).contains("Jane");
        assertThat(named.lastName()).isEmpty();
        // plain text: entities are not decoded or encoded, percent octets kept
        assertThat(new NewUser(
                                "jdoe",
                                Optional.empty(),
                                "",
                                Optional.of("Tom & Jerry"),
                                Optional.of("%41"),
                                Optional.empty())
                        .firstName())
                .contains("Tom & Jerry");
    }

    @Test
    void theDisplayNameIsKeptAsGivenForTheProfileToFilter() {
        // the profile store applies WordPress's display-name save filters; a new user carries the given text
        assertThat(NewUser.of("jdoe", "<b>Jo</b>hn").displayName()).isEqualTo("<b>Jo</b>hn");
        assertThat(NewUser.of("jdoe", "a\nb").displayName()).isEqualTo("a\nb");
    }

    @Test
    void theDisplayNameBoundCountsTheGivenText() {
        assertThat(NewUser.of("jdoe", repeat("d", 250)).displayName()).hasSize(250);
        assertThatThrownBy(() -> NewUser.of("jdoe", "<b>" + repeat("d", 250) + "</b>"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a display name has at most 250 characters: 257");
    }

    private static NewUser withEmail(String email) {
        return new NewUser("jdoe", Optional.of(email), "", Optional.empty(), Optional.empty(), Optional.empty());
    }

    @Test
    void anEmailIsTrimmedAndABlankOneIsAbsent() {
        assertThat(withEmail(" jdoe@example.com \t").email()).contains("jdoe@example.com");
        assertThat(withEmail("").email()).isEmpty();
        assertThat(withEmail(" \n ").email()).isEmpty();
        assertThat(withEmail("A.B+c@Example.COM").email()).contains("A.B+c@Example.COM");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "x@y.com\r\nBcc: evil@z.com",
                "a\"<script>@example.com",
                "a b@example.com",
                "a@b@example.com",
                "not-an-email",
                "a@b",
                "\u00fcser@example.com",
                "a@\u4f8b\u3048.jp",
                "a@b..co",
                "a@b_c.co",
                "a\u0000@example.com"
            })
    void anEmailWordPressWouldChangeOrEmptyIsRefusedWithoutBeingNamed(String email) {
        assertThatThrownBy(() -> withEmail(email))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("an e-mail must be a valid address");
    }

    @Test
    void aNewUserAsksForNoActionUnlessGivenOne() {
        assertThat(NewUser.of("jdoe", "John").requiredActions()).isEmpty();
        assertThat(new NewUser("jdoe", Optional.empty(), "", Optional.empty(), Optional.empty(), Optional.empty())
                        .requiredActions())
                .isEmpty();
    }

    @Test
    void requiredActionsAreCopiedAndTheOtherFieldsKept() {
        NewUser user = new NewUser(
                "jdoe",
                Optional.of("jdoe@example.com"),
                "John Doe",
                Optional.of("John"),
                Optional.of("Doe"),
                Optional.of(PasswordHash.wordpress("$P$BQbwYReOXihWWJAdvqcXgGXK.RFhzU1")));
        Set<RequiredAction> asked = new HashSet<>(Set.of(RequiredAction.UPDATE_PASSWORD));
        NewUser updating = user.withRequiredActions(asked);
        asked.clear();

        assertThat(updating.requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        assertThat(updating.username()).isEqualTo("jdoe");
        assertThat(updating.email()).isEqualTo(user.email());
        assertThat(updating.displayName()).isEqualTo("John Doe");
        assertThat(updating.firstName()).contains("John");
        assertThat(updating.lastName()).contains("Doe");
        assertThat(updating.password()).isEqualTo(user.password());
        assertThat(user.requiredActions()).isEmpty();
        assertThat(updating.withRequiredActions(Set.of()).requiredActions()).isEmpty();
        assertThatThrownBy(() -> updating.requiredActions().add(RequiredAction.UPDATE_PASSWORD))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void requiredActionsAreNeverNull() {
        assertThatThrownBy(() -> NewUser.of("jdoe", "John").withRequiredActions(null))
                .isInstanceOf(NullPointerException.class);
        Set<RequiredAction> withNull = new HashSet<>();
        withNull.add(null);
        assertThatThrownBy(() -> NewUser.of("jdoe", "John").withRequiredActions(withNull))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void copiesKeepTheNamesAsTheyWereMadePlainText() {
        Gen<String> names = Gens.strings("<>/ab !-?&;\n\t'\"=", 0, 30);
        Properties.check("names kept by withRequiredActions", 2_000, names, raw -> {
            NewUser user =
                    new NewUser("jdoe", Optional.empty(), raw, Optional.of(raw), Optional.of(raw), Optional.empty());
            NewUser updating = user.withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD));
            assertThat(updating.displayName()).isEqualTo(user.displayName());
            assertThat(updating.firstName()).isEqualTo(user.firstName());
            assertThat(updating.lastName()).isEqualTo(user.lastName());
            NewUser withoutEmail = user.withoutEmail();
            assertThat(withoutEmail.displayName()).isEqualTo(user.displayName());
            assertThat(withoutEmail.firstName()).isEqualTo(user.firstName());
            assertThat(withoutEmail.lastName()).isEqualTo(user.lastName());
        });
    }

    @Test
    void withoutEmailDropsOnlyTheAddress() {
        NewUser user = new NewUser(
                        "jdoe",
                        Optional.of("jdoe@example.com"),
                        "John Doe",
                        Optional.of("John"),
                        Optional.of("Doe"),
                        Optional.empty())
                .withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD));
        NewUser without = user.withoutEmail();
        assertThat(without.email()).isEmpty();
        assertThat(without.requiredActions()).containsExactly(RequiredAction.UPDATE_PASSWORD);
        assertThat(without.displayName()).isEqualTo("John Doe");
        assertThat(without.firstName()).contains("John");
        assertThat(without.lastName()).contains("Doe");
        assertThat(without.username()).isEqualTo("jdoe");
    }

    @Test
    void theDescriptionIsKeptAsGivenAndHandedOn() {
        NewUser user = new NewUser(
                "jdoe",
                Optional.of("jdoe@example.com"),
                "John Doe",
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                "Bio <script>x</script>");
        // the profile filters it when it stores it, as it does the display name
        assertThat(user.description()).isEqualTo("Bio <script>x</script>");
        assertThat(user.withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD))
                        .description())
                .isEqualTo("Bio <script>x</script>");
        assertThat(user.withoutEmail().description()).isEqualTo("Bio <script>x</script>");
        assertThat(NewUser.of("jdoe", "John").description()).isEmpty();
        assertThat(new NewUser(
                                "jdoe",
                                Optional.empty(),
                                "John",
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty(),
                                Set.of())
                        .description())
                .isEmpty();
        assertThatThrownBy(() -> new NewUser(
                        "jdoe",
                        Optional.empty(),
                        "John",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Set.of(),
                        null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("description");
    }
}
