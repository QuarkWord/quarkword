package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.security.PasswordHash;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;

/**
 * The users CSV: which rows give a hash, what refuses a file, and that nothing the reader reports carries a cell. The
 * hostile cases finish within 10 seconds and allocate at most {@code 200 * size + 10 MB}.
 */
class UsersCsvTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    private static final String HEADER = "ID,user_login,user_email,user_pass\n";

    /** Two phpass hashes of the form WordPress stores. */
    private static final String HASH = "$P$BQbwYReOXihWWJAdvqcXgGXK.RFhzU1";

    private static final String OTHER_HASH = "$P$B3ErBeOHJwPVmhOOm6nYNFam34YTbM.";

    private static final Set<String> LOGINS = Set.of("alice", "bob", "carol");

    @TempDir
    Path directory;

    @Test
    void listedLoginsGetTheirHashes() {
        Problems problems = Problems.empty(100);
        Map<String, PasswordHash> hashes = UsersCsv.read(
                file(HEADER + "1,alice,alice@example.test," + HASH + "\n2,stranger,s@example.test," + OTHER_HASH + "\n"
                        + "3,bob,bob@example.test," + OTHER_HASH + "\n"),
                LOGINS,
                problems);

        assertThat(hashes).containsOnlyKeys("alice", "bob");
        assertThat(hashes.get("alice").value()).isEqualTo(HASH);
        assertThat(hashes.get("alice").algorithm()).isEqualTo(PasswordHash.WORDPRESS);
        assertThat(hashes.get("bob").value()).isEqualTo(OTHER_HASH);
        assertThat(problems.list()).isEmpty();
    }

    @Test
    void quotedFields() {
        Problems problems = Problems.empty(100);
        String csv =
                "\"ID\",\"user_login\",\"user_email\",\"user_pass\"\n" + "\"1\",\"o\"\"neil, jr\",\"o@example.test\",\""
                        + HASH + "\"\n" + "2,\"alice\",,\"" + OTHER_HASH + "\"\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), Set.of("o\"neil, jr", "alice"), problems);

        assertThat(hashes).containsOnlyKeys("o\"neil, jr", "alice");
        assertThat(hashes.get("o\"neil, jr").value()).isEqualTo(HASH);
        assertThat(problems.list()).isEmpty();
    }

    @Test
    void missingHeaderIsOneProblemAndNoHash() {
        for (String csv : List.of(
                // rows without a header row
                "1,alice,alice@example.test," + HASH + "\n2,bob,bob@example.test," + OTHER_HASH + "\n",
                // nothing at all
                "",
                "\n\n",
                // a header without the hash column, and one without the login column
                "ID,user_login,user_email\n1,alice,alice@example.test\n",
                "ID,user_email,user_pass\n1,alice@example.test," + HASH + "\n",
                // a header that names a column twice
                "ID,user_login,user_pass,user_pass\n1,alice," + HASH + "," + OTHER_HASH + "\n",
                "user_login,user_login,user_pass\nalice,bob," + HASH + "\n")) {
            Problems problems = Problems.empty(100);
            Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

            assertThat(hashes).as(csv).isEmpty();
            assertThat(problems.list()).as(csv).singleElement().satisfies(problem -> {
                assertThat(problem.code()).isEqualTo("users_csv_unreadable");
                assertThat(problem.item()).isEmpty();
                assertThat(problem.message())
                        .isEqualTo("The users CSV has no header row with one user_login and one user_pass column;"
                                + " no password was imported from it.");
            });
        }
    }

    @Test
    void headerNamesIgnoreCaseAndPaddingAndColumnsMayComeInAnyOrder() {
        Problems problems = Problems.empty(100);
        String csv = " User_Pass , nickname,USER_LOGIN\n" + HASH + ",Al,alice\n";

        assertThat(UsersCsv.read(file(csv), LOGINS, problems)).containsOnlyKeys("alice");
        assertThat(problems.list()).isEmpty();
    }

    @Test
    void hugeCsvIsRefused() throws IOException {
        // 11 MB of well-formed rows: refused by its size, before anything is read
        int size = 11 * 1024 * 1024;
        String row = "1,alice,alice@example.test," + HASH + "\n";
        StringBuilder csv = new StringBuilder(size + 100).append(HEADER);
        while (csv.length() < size) {
            csv.append(row);
        }
        Path huge = file(csv.toString());
        Problems problems = Problems.empty(100);

        Map<String, PasswordHash> hashes = bounded("11 MB csv", size, () -> UsersCsv.read(huge, LOGINS, problems));

        assertThat(hashes).isEmpty();
        assertThat(problems.list()).singleElement().satisfies(problem -> {
            assertThat(problem.code()).isEqualTo("users_csv_unreadable");
            assertThat(problem.message())
                    .isEqualTo("The users CSV is larger than 10485760 bytes; no password was imported from it.");
        });

        // a file that grew after its size was read is cut at the limit too
        byte[] grown = (HEADER + row.repeat(100)).getBytes(StandardCharsets.UTF_8);
        Problems later = Problems.empty(100);
        assertThat(UsersCsv.read(new ByteArrayInputStream(grown), LOGINS, later, grown.length, 1_000))
                .containsOnlyKeys("alice");
        assertThat(later.list()).isEmpty();
        assertThat(UsersCsv.read(new ByteArrayInputStream(grown), LOGINS, later, grown.length - 1, 1_000))
                .isEmpty();
        assertThat(later.list())
                .extracting(ImportProblem::message)
                .containsExactly("The users CSV is larger than " + (grown.length - 1)
                        + " bytes; no password was imported from it.");

        // and a stream that never ends stops there
        long limit = 4L * 1024 * 1024;
        Problems endless = Problems.empty(100);
        InputStream forever = new InputStream() {
            private long at;

            @Override
            public int read() {
                return "alice,x\n".charAt((int) (at++ % 8));
            }
        };
        assertThat(bounded("endless csv", limit, () -> {
                    try {
                        return UsersCsv.read(forever, LOGINS, endless, limit, Integer.MAX_VALUE);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                }))
                .isEmpty();
        assertThat(endless.list()).hasSize(1);
    }

    @Test
    void crlfInput() {
        Problems problems = Problems.empty(100);
        String csv = "ID,user_login,user_email,user_pass\r\n1,alice,alice@example.test," + HASH
                + "\r\n2,carol,carol@example.test,$H$9abcdefghijklmnopqrstuvwxyz01234\r\n3,bob,bob@example.test,"
                + OTHER_HASH + "\r\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

        assertThat(hashes).containsOnlyKeys("alice", "bob");
        // the hash is the cell without its line end
        assertThat(hashes.get("bob").value()).isEqualTo(OTHER_HASH);
        assertThat(problems.list())
                .extracting(ImportProblem::message)
                .containsExactly("row 3 (carol): unsupported password hash");

        // a file with bare carriage returns as line ends reads the same
        Problems bare = Problems.empty(100);
        assertThat(UsersCsv.read(file(csv.replace("\r\n", "\r")), LOGINS, bare)).containsOnlyKeys("alice", "bob");
    }

    @Test
    void aByteOrderMarkIsNotPartOfTheHeader() {
        Problems problems = Problems.empty(100);
        // the header's first column is the login, right behind the mark
        String csv = "\uFEFFuser_login,user_pass\nalice," + HASH + "\n";

        assertThat(UsersCsv.read(file(csv), LOGINS, problems)).containsOnlyKeys("alice");
        assertThat(problems.list()).isEmpty();
    }

    @Test
    void embeddedNewlinesStayInsideTheirCell() {
        Problems problems = Problems.empty(100);
        // the second record's e-mail cell spans three lines and holds what looks like a row of its own
        String csv = HEADER + "1,alice,\"line one\n2,bob,bob@example.test," + OTHER_HASH + "\nline three\"," + HASH
                + "\n3,carol,carol@example.test,not-a-hash\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

        assertThat(hashes).containsOnlyKeys("alice");
        assertThat(hashes.get("alice").value()).isEqualTo(HASH);
        // rows count records, the header being row 1
        assertThat(problems.list())
                .extracting(ImportProblem::message)
                .containsExactly("row 3 (carol): unsupported password hash");
    }

    @Test
    void blankLinesAreCountedAndNotRead() {
        Problems problems = Problems.empty(100);
        String csv = "\n" + HEADER + "\n   \n1,carol,carol@example.test,*\n\n2,alice,a@example.test," + HASH + "\n\n";

        assertThat(UsersCsv.read(file(csv), LOGINS, problems)).containsOnlyKeys("alice");
        assertThat(problems.list())
                .extracting(ImportProblem::message)
                .containsExactly("row 5 (carol): unsupported password hash");
    }

    @Test
    void unbalancedQuotesRefuseTheFile() {
        for (String csv : List.of(
                // a quote that never closes swallows the rest of the file
                HEADER + "1,alice,alice@example.test," + HASH + "\n2,\"bob,bob@example.test," + OTHER_HASH + "\n",
                // text after a closing quote
                HEADER + "1,alice,\"alice@example.test\"x," + HASH + "\n",
                HEADER + "1,\"alice\"\"," + HASH + "\n")) {
            Problems problems = Problems.empty(100);
            Map<String, PasswordHash> hashes =
                    bounded("unbalanced quotes", csv.length(), () -> UsersCsv.read(file(csv), LOGINS, problems));

            // not even the rows before the damage are used: a file is read whole or not at all
            assertThat(hashes).as(csv).isEmpty();
            assertThat(problems.list()).as(csv).singleElement().satisfies(problem -> {
                assertThat(problem.code()).isEqualTo("users_csv_unreadable");
                assertThat(problem.message()).startsWith("The users CSV is not well-formed near row ");
                assertThat(problem.message()).endsWith("; no password was imported from it.");
            });
            assertNoCell(problems, HASH, OTHER_HASH, "example.test", "bob");
        }
    }

    @Test
    void hugeFields() {
        int size = 9 * 1024 * 1024;
        String big = "x".repeat(size);
        // a huge cell in a column that is not read, in an unlisted login, in a listed login's hash, and quoted
        for (String csv : List.of(
                HEADER + "1,alice," + big + "," + HASH + "\n",
                HEADER + "1," + big + ",s@example.test," + HASH + "\n2,alice,a@example.test," + HASH + "\n",
                HEADER + "1,carol,c@example.test," + big + "\n2,alice,a@example.test," + HASH + "\n",
                HEADER + "1,alice,\"" + big + "\"," + HASH + "\n",
                "user_login,user_pass," + big + "\nalice," + HASH + "\n")) {
            Problems problems = Problems.empty(100);
            Map<String, PasswordHash> hashes =
                    bounded("huge field", csv.length(), () -> UsersCsv.read(file(csv), LOGINS, problems));

            assertThat(hashes).containsOnlyKeys("alice");
            assertThat(hashes.get("alice").value()).isEqualTo(HASH);
            assertThat(problems.list())
                    .allSatisfy(problem ->
                            assertThat(problem.message()).isEqualTo("row 2 (carol): unsupported password hash"));
        }
    }

    @Test
    void formulaLookingCellsAreText() {
        // cells a spreadsheet would run are compared and stored as the text they are, and never echoed
        String formula = "=cmd|' /C calc'!A0";
        Problems problems = Problems.empty(100);
        String csv = HEADER + "1,\"" + formula + "\",f@example.test," + HASH + "\n"
                + "2,alice,\"=HYPERLINK(\"\"http://evil.example/\"\",\"\"x\"\")\",\"=1+1\"\n"
                + "3,bob,+1,@SUM(1)\n" + "4,carol,-1,-2+3\n" + "5,+stranger,=A1," + OTHER_HASH + "\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), Set.of(formula, "alice", "bob", "carol"), problems);

        assertThat(hashes).containsOnlyKeys(formula);
        assertThat(hashes.get(formula).value()).isEqualTo(HASH);
        assertThat(problems.list())
                .extracting(ImportProblem::message)
                .containsExactly(
                        "row 3 (alice): unsupported password hash",
                        "row 4 (bob): unsupported password hash",
                        "row 5 (carol): unsupported password hash");
        assertNoCell(problems, "=1+1", "@SUM", "-2+3", "HYPERLINK", "evil.example", OTHER_HASH);
    }

    @Test
    void duplicateLogins() {
        Problems problems = Problems.empty(100);
        String csv = HEADER
                // the same hash twice is one hash
                + "1,alice,a@example.test," + HASH + "\n" + "2,alice,a2@example.test," + HASH + "\n"
                // two different hashes: neither is used, also not a third row's
                + "3,bob,b@example.test," + HASH + "\n" + "4,bob,b2@example.test," + OTHER_HASH + "\n"
                + "5,bob,b3@example.test," + HASH + "\n"
                // a row without a usable hash does not spoil the login's good row
                + "6,carol,c@example.test," + OTHER_HASH + "\n" + "7,carol,c2@example.test,\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

        assertThat(hashes).containsOnlyKeys("alice", "carol");
        assertThat(hashes.get("carol").value()).isEqualTo(OTHER_HASH);
        assertThat(problems.list())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null), ImportProblem::message)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row",
                                "bob",
                                "row 5 (bob): the login is listed with different password hashes; no password was"
                                        + " imported for it"),
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row", "carol", "row 8 (carol): unsupported password hash"));
        assertNoCell(problems, HASH, OTHER_HASH, "example.test");
    }

    @Test
    void moreColumnsThanExpected() {
        // extra columns before, between and after the two that are read
        Problems problems = Problems.empty(100);
        String csv = "ID,user_login,user_email,user_pass,user_registered,display_name\n" + "1,alice,a@example.test,"
                + HASH + ",2020-01-01 00:00:00,Alice\n"
                // more cells than the header names
                + "2,bob,b@example.test," + OTHER_HASH + ",x,y,z,z,z,z\n"
                // fewer: the hash cell is missing
                + "3,carol\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

        assertThat(hashes).containsOnlyKeys("alice", "bob");
        assertThat(problems.list())
                .extracting(ImportProblem::message)
                .containsExactly("row 4 (carol): unsupported password hash");

        // a million columns in the header and in a row
        String wide =
                "user_login,user_pass" + ",c".repeat(1_000_000) + "\nalice," + HASH + ",".repeat(1_000_000) + "\n";
        Problems none = Problems.empty(100);
        assertThat(bounded("a million columns", wide.length(), () -> UsersCsv.read(file(wide), LOGINS, none)))
                .containsOnlyKeys("alice");
        assertThat(none.list()).isEmpty();
    }

    @Test
    void tooManyRowsRefuseTheFile() {
        // the header and 100,000 rows are one row too many
        StringBuilder csv = new StringBuilder(HEADER);
        csv.append("1,alice,a@example.test,").append(HASH).append('\n');
        csv.append("9,stranger,s@example.test,x\n".repeat(99_999));
        Problems problems = Problems.empty(100);
        assertThat(bounded("100,001 rows", csv.length(), () -> UsersCsv.read(file(csv.toString()), LOGINS, problems)))
                .isEmpty();
        assertThat(problems.list())
                .extracting(ImportProblem::code, ImportProblem::message)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(
                        "users_csv_unreadable",
                        "The users CSV has more than 100000 rows; no password was imported from it."));

        // one row fewer is read
        String fits = csv.substring(0, csv.length() - "9,stranger,s@example.test,x\n".length());
        Problems none = Problems.empty(100);
        assertThat(UsersCsv.read(file(fits), LOGINS, none)).containsOnlyKeys("alice");
        assertThat(none.list()).isEmpty();

        // blank lines count as rows, so a file of line ends is cut off too
        Problems blank = Problems.empty(100);
        String lines = HEADER + "\n".repeat(2_000_000);
        assertThat(bounded("blank lines", lines.length(), () -> UsersCsv.read(file(lines), LOGINS, blank)))
                .isEmpty();
        assertThat(blank.list()).hasSize(1);
    }

    @Test
    void unsupportedHashesAreReportedByRowAndLogin() {
        Problems problems = Problems.empty(100);
        String csv = HEADER + "2,alice,alice@example.test," + HASH + "\n" + "9,stranger,s@example.test,garbage\n"
                // phpBB's form of phpass, which WordPress never stores
                + "4,carol,carol@example.test,$H$9abcdefghijklmnopqrstuvwxyz01234\n"
                // an empty cell, a blocked account, padding, and a value longer than the column
                + "3,bob,bob@example.test,\n" + "3,bob,bob@example.test,*\n" + "3,bob,bob@example.test, " + HASH
                + "\n" + "3,bob,bob@example.test," + "a".repeat(300) + "\n";
        Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

        assertThat(hashes).containsOnlyKeys("alice");
        assertThat(problems.list())
                .extracting(ImportProblem::code, problem -> problem.item().orElse(null), ImportProblem::message)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row", "carol", "row 4 (carol): unsupported password hash"),
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row", "bob", "row 5 (bob): unsupported password hash"),
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row", "bob", "row 6 (bob): unsupported password hash"),
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row", "bob", "row 7 (bob): unsupported password hash"),
                        org.assertj.core.groups.Tuple.tuple(
                                "users_csv_row", "bob", "row 8 (bob): unsupported password hash"));
        assertThat(problems.list()).allSatisfy(problem -> {
            assertThat(problem.line()).isEqualTo(-1);
            assertThat(problem.column()).isEqualTo(-1);
        });
        assertNoCell(problems, "$H$", "garbage", "example.test", HASH, "aaaa");
    }

    @Test
    void aLoginIsComparedExactly() {
        Problems problems = Problems.empty(100);
        String csv = HEADER + "1,Alice,a@example.test," + HASH + "\n2, alice,a@example.test," + HASH
                + "\n3,alice ,a@example.test," + HASH + "\n4,\"alice\n\",a@example.test," + HASH + "\n";

        assertThat(UsersCsv.read(file(csv), LOGINS, problems)).isEmpty();
        assertThat(problems.list()).isEmpty();
    }

    @Test
    void invalidUtf8RefusesTheFile() throws IOException {
        byte[] head = (HEADER + "1,alice,a@example.test," + HASH + "\n2,bob,").getBytes(StandardCharsets.UTF_8);
        byte[] tail = (",x\n").getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[head.length + 2 + tail.length];
        System.arraycopy(head, 0, bytes, 0, head.length);
        bytes[head.length] = (byte) 0xff;
        bytes[head.length + 1] = (byte) 0xfe;
        System.arraycopy(tail, 0, bytes, head.length + 2, tail.length);
        Path csv = Files.write(directory.resolve("bad-utf8.csv"), bytes);
        Problems problems = Problems.empty(100);

        assertThat(UsersCsv.read(csv, LOGINS, problems)).isEmpty();
        assertThat(problems.list()).singleElement().satisfies(problem -> {
            assertThat(problem.code()).isEqualTo("users_csv_unreadable");
            assertThat(problem.message()).startsWith("The users CSV is not well-formed near row ");
        });
        assertNoCell(problems, HASH, "example.test");
    }

    @Test
    void aFileThatCannotBeOpenedThrowsWithoutItsPathOrContent() {
        Path missing = directory.resolve("no-such-" + HASH.substring(4, 12) + ".csv");

        assertThatThrownBy(() -> UsersCsv.read(missing, LOGINS, Problems.empty(100)))
                .isInstanceOfSatisfying(UncheckedIOException.class, failure -> {
                    // the job's log gets this exception whole: no path, no cause that could quote a cell
                    assertThat(failure.getMessage()).doesNotContain(missing.toString());
                    assertThat(failure.getMessage()).doesNotContain(directory.toString());
                    assertThat(failure.getCause().getMessage())
                            .isEqualTo("the users CSV could not be read (NoSuchFileException)");
                    assertThat(failure.getCause().getCause()).isNull();
                    assertThat(failure.getSuppressed()).isEmpty();
                });
    }

    @Test
    void theProblemLimitHolds() {
        // every row is a bad hash of a listed login: the job keeps what its limit allows and counts the rest
        String csv = HEADER + "1,alice,a@example.test,bad\n".repeat(50_000);
        Problems problems = Problems.empty(10);

        assertThat(bounded("50,000 bad rows", csv.length(), () -> UsersCsv.read(file(csv), LOGINS, problems)))
                .isEmpty();
        assertThat(problems.count()).isEqualTo(50_000);
        assertThat(problems.list()).hasSize(11);
    }

    @Test
    void randomFilesNeverThrowAndNeverLeakACell() {
        // pieces of CSV syntax around hashes and listed logins, in any order
        Gen<String> piece = Gens.elements(
                HEADER,
                "user_login,user_pass\n",
                "alice",
                "bob",
                "carol",
                HASH,
                OTHER_HASH,
                "SECRET-CELL",
                ",",
                ",",
                "\n",
                "\r\n",
                "\"",
                "\"\"",
                " ",
                "\uFEFF",
                "\u0000",
                "=1+1",
                "\\",
                ";",
                "\t");
        Gen<String> files = Gens.lists(piece, 0, 60).map(list -> String.join("", list));
        Properties.check("users CSV made of syntax pieces", 3_000, files, csv -> {
            Problems problems = Problems.empty(1_000);
            Map<String, PasswordHash> hashes = UsersCsv.read(file(csv), LOGINS, problems);

            assertThat(LOGINS).containsAll(hashes.keySet());
            assertThat(hashes.values())
                    .allSatisfy(hash -> assertThat(hash.value()).isIn(HASH, OTHER_HASH));
            assertNoCell(problems, HASH, OTHER_HASH, "SECRET-CELL", "=1+1", "$P$");
            if (problems.list().stream().anyMatch(problem -> problem.code().equals("users_csv_unreadable"))) {
                assertThat(hashes).isEmpty();
                assertThat(problems.list()).hasSize(1);
            }
        });
    }

    /** No problem's code, item or message holds any of {@code cells}. */
    private static void assertNoCell(Problems problems, String... cells) {
        for (ImportProblem problem : problems.list()) {
            String text = problem.code() + "\n" + problem.item().orElse("") + "\n" + problem.message();
            for (String cell : cells) {
                assertThat(text).doesNotContain(cell);
            }
        }
    }

    private Path file(String csv) {
        try {
            return Files.writeString(Files.createTempFile(directory, "users", ".csv"), csv, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }
}
