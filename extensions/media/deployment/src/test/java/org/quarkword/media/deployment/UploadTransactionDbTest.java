package org.quarkword.media.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.narayana.jta.QuarkusTransactionException;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.SystemException;
import jakarta.transaction.Transaction;
import jakarta.transaction.TransactionManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.UserId;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.media.UploadCheck;
import org.quarkword.media.UploadFilter;
import org.quarkword.posts.PostDraft;
import org.quarkword.posts.PostException;
import org.quarkword.posts.PostWriteContext;
import org.quarkword.posts.PostWriteFilter;
import org.quarkword.testing.wprestparity.MediaFixtures;

/**
 * An upload reads, checks and stores its file before it opens the transaction that writes the attachment's rows, so
 * that no database connection is held while a large file is copied; the stored file still goes when those rows fail.
 */
class UploadTransactionDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = MediaApp.withoutStorage(
            UploadTransactionDbTest.class,
            TestStorage.class,
            TestProcessor.class,
            StatusFilter.class,
            RefusingWrites.class);

    static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Media media;

    @Inject
    TestStorage storage;

    @Inject
    TestProcessor processor;

    @Inject
    TestClock clock;

    @Inject
    TransactionManager transactions;

    UserId carol;

    private static int status(TransactionManager transactions) {
        try {
            return transactions.getStatus();
        } catch (SystemException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** Records the transaction status each upload check runs in (static: the test sees the bean through a proxy). */
    @ApplicationScoped
    public static class StatusFilter implements UploadFilter {
        static final List<Integer> statuses = new CopyOnWriteArrayList<>();

        @Inject
        TransactionManager transactions;

        @Override
        public Optional<String> refuse(UploadCheck upload) {
            statuses.add(status(transactions));
            return Optional.empty();
        }
    }

    /** Records the transaction status attachments are written in, and refuses those titled {@code refused}. */
    @ApplicationScoped
    public static class RefusingWrites implements PostWriteFilter {
        static final List<Integer> statuses = new CopyOnWriteArrayList<>();

        @Inject
        TransactionManager transactions;

        @Override
        public PostDraft apply(PostDraft draft, PostWriteContext context) {
            if (draft.type().equals("attachment")) {
                statuses.add(status(transactions));
                if (draft.title().equals("refused")) {
                    throw new PostException("refused", "The test filter refused the attachment.");
                }
            }
            return draft;
        }
    }

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        storage.clear();
        processor.reset();
        StatusFilter.statuses.clear();
        RefusingWrites.statuses.clear();
        TestData.siteOption(dataSource, TestData.MAIN, "timezone_string", "\"UTC\"");
        carol = TestData.memberOfMain(dataSource, "author");
    }

    private static Path file(byte[] bytes) {
        try {
            Path dir = Files.createDirectories(Path.of("target", "upload-transaction"));
            return Files.write(dir.resolve(UUID.randomUUID().toString()), bytes);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Stores {@code upload} as carol, outside any transaction of the caller's; a failure is thrown as it is. */
    private MediaSnapshot store(Upload.Builder upload) throws Exception {
        return Identities.onSite(TestData.MAIN, Identities.user(carol), () -> {
            try {
                return QuarkusTransaction.suspendingExisting().call(() -> media.store(upload.build()));
            } catch (QuarkusTransactionException wrapped) {
                // suspending wraps whatever the work threw
                throw wrapped.getCause() instanceof Exception cause ? cause : wrapped;
            }
        });
    }

    private static Upload.Builder jpeg(String name) {
        return Upload.builder(name, file(MediaFixtures.jpeg(400, 300))).declaredType("image/jpeg");
    }

    @Test
    void theFileWorkHappensBeforeTheRowsTransaction() throws Exception {
        List<Integer> storing = new CopyOnWriteArrayList<>();
        storage.duringPuts(() -> storing.add(status(transactions)));
        MediaSnapshot stored = store(jpeg("outside.jpg"));
        assertThat(StatusFilter.statuses).containsExactly(Status.STATUS_NO_TRANSACTION);
        assertThat(storing).containsExactly(Status.STATUS_NO_TRANSACTION);
        // the rows themselves are written in a transaction
        assertThat(RefusingWrites.statuses).containsExactly(Status.STATUS_ACTIVE);
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where id = ? and type = 'attachment'",
                        stored.post().id().value()))
                .isEqualTo(1);
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_media where post_id = ?",
                        stored.post().id().value()))
                .isEqualTo(1);
        assertThat(storage.keys()).containsExactly("2026/11/outside.jpg");
    }

    @Test
    void aFailedInsertStillRemovesTheStoredFile() throws Exception {
        long before = Jdbc.count(dataSource, "select count(*) from qw_post where type = 'attachment'");
        assertThatThrownBy(() -> store(jpeg("refused.jpg").title("refused")))
                .isInstanceOfSatisfying(
                        PostException.class, e -> assertThat(e.code()).isEqualTo("refused"));
        // the file was stored, and removed again when the rows' transaction rolled back
        assertThat(storage.puts()).isEqualTo(1);
        assertThat(storage.keys()).isEmpty();
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_post where type = 'attachment'"))
                .isEqualTo(before);
    }

    @Test
    void aKeptFileStaysWhenTheRowsRollBack() throws Exception {
        long before = Jdbc.count(dataSource, "select count(*) from qw_post where type = 'attachment'");
        List<String> told = new CopyOnWriteArrayList<>();
        assertThatThrownBy(() -> store(jpeg("refused.jpg")
                        .title("refused")
                        .beforeWrite(told::add)
                        .keepFileOnRollback()))
                .isInstanceOfSatisfying(
                        PostException.class, e -> assertThat(e.code()).isEqualTo("refused"));
        // the rows are gone with their transaction; the file stays, for the caller that was told its key
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_post where type = 'attachment'"))
                .isEqualTo(before);
        assertThat(told).containsExactly("2026/11/refused.jpg");
        assertThat(storage.keys()).containsExactly("2026/11/refused.jpg");
        assertThat(storage.deletes()).isEmpty();
        // sizes are made by whoever stores here: the library does not make them in the background
        assertThat(Identities.onSite(TestData.MAIN, Identities.user(carol), () -> media.backgroundProcessing()))
                .isFalse();
    }

    /** The SHA-256 of {@code bytes}, in hex. */
    private static String sha256(byte[] bytes) throws Exception {
        return java.util.HexFormat.of()
                .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private boolean removeUnreferenced(UserId user, String key, byte[] expected) throws Exception {
        return Identities.onSite(
                TestData.MAIN,
                Identities.user(user),
                () -> media.removeUnreferenced(key, expected.length, sha256(expected)));
    }

    @Test
    void anUnreferencedFileIsRemovedOnlyWhenItIsTheExpectedOne() throws Exception {
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        byte[] bytes = MediaFixtures.jpeg(400, 300);
        byte[] other = MediaFixtures.jpeg(300, 400);
        // a file no row names, left by an upload whose rows rolled back
        assertThatThrownBy(() -> store(Upload.builder("refused.jpg", file(bytes))
                        .title("refused")
                        .keepFileOnRollback()))
                .isInstanceOf(PostException.class);
        String key = "2026/11/refused.jpg";
        assertThat(storage.keys()).containsExactly(key);

        // another size, other bytes of the same size, another hash: left alone
        assertThat(Identities.onSite(
                        TestData.MAIN,
                        Identities.user(admin),
                        () -> media.removeUnreferenced(key, bytes.length + 1, sha256(bytes))))
                .isFalse();
        byte[] flipped = bytes.clone();
        flipped[flipped.length - 1] ^= 1;
        assertThat(removeUnreferenced(admin, key, flipped)).isFalse();
        assertThat(removeUnreferenced(admin, key, other)).isFalse();
        assertThat(storage.keys()).containsExactly(key);
        // a user who may not import: refused, and nothing removed
        assertThatThrownBy(() -> removeUnreferenced(carol, key, bytes))
                .isInstanceOf(io.quarkus.security.ForbiddenException.class);
        assertThat(storage.keys()).containsExactly(key);
        // a key outside the site's uploads, and one that is no key
        assertThatThrownBy(() -> removeUnreferenced(admin, "sites/9/2026/11/refused.jpg", bytes))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> removeUnreferenced(admin, "2026/11/../refused.jpg", bytes))
                .isInstanceOf(IllegalArgumentException.class);
        // no file under the key
        assertThat(removeUnreferenced(admin, "2026/11/absent.jpg", bytes)).isFalse();

        // the expected file, named by no row: removed; the hash in upper case is the same hash
        assertThat(Identities.onSite(
                        TestData.MAIN,
                        Identities.user(admin),
                        () -> media.removeUnreferenced(
                                key, bytes.length, sha256(bytes).toUpperCase(java.util.Locale.ROOT))))
                .isTrue();
        assertThat(storage.keys()).isEmpty();
        assertThat(removeUnreferenced(admin, key, bytes)).isFalse();
    }

    @Test
    void aFileARowNamesIsNeverRemoved() throws Exception {
        UserId admin = TestData.memberOfMain(dataSource, "administrator");
        byte[] bytes = MediaFixtures.jpeg(400, 300);
        MediaSnapshot stored = store(Upload.builder("named.jpg", file(bytes)));
        String key = stored.storageKey();
        assertThat(key).isEqualTo("2026/11/named.jpg");

        // its main file, although it is the expected file
        assertThat(removeUnreferenced(admin, key, bytes)).isFalse();
        // a file its row names as the untouched original, and files its metadata lists, in its folder
        for (String name : List.of("named-original.jpg", "named-150x150.jpg", "Named-Poster.JPG")) {
            storage.put("2026/11/" + name, file(bytes), "image/jpeg", org.quarkword.media.WriteMode.CREATE_NEW);
        }
        Jdbc.update(
                dataSource,
                "update qw_media set original_key = ?, sizes = " + TestDb.json() + ", extra = " + TestDb.json()
                        + " where post_id = ?",
                "2026/11/named-original.jpg",
                "{\"thumbnail\":{\"file\":\"named-150x150.jpg\",\"width\":150,\"height\":150}}",
                "{\"animated_video_poster\":\"named-poster.jpg\"}",
                stored.post().id().value());
        assertThat(removeUnreferenced(admin, "2026/11/named-original.jpg", bytes))
                .isFalse();
        assertThat(removeUnreferenced(admin, "2026/11/named-150x150.jpg", bytes))
                .isFalse();
        // names are compared without their letter case, as the files of a deleted attachment are
        assertThat(removeUnreferenced(admin, "2026/11/Named-Poster.JPG", bytes)).isFalse();
        assertThat(storage.keys())
                .containsExactlyInAnyOrder(
                        key, "2026/11/named-original.jpg", "2026/11/named-150x150.jpg", "2026/11/Named-Poster.JPG");

        // the same name in another folder is another file: no row names it
        storage.put("2026/10/named-150x150.jpg", file(bytes), "image/jpeg", org.quarkword.media.WriteMode.CREATE_NEW);
        assertThat(removeUnreferenced(admin, "2026/10/named-150x150.jpg", bytes))
                .isTrue();
        // and a name that only holds a listed name is another file too
        storage.put("2026/11/d-150x150.jpg", file(bytes), "image/jpeg", org.quarkword.media.WriteMode.CREATE_NEW);
        assertThat(removeUnreferenced(admin, "2026/11/d-150x150.jpg", bytes)).isTrue();
    }

    @Test
    void anErrorInTheChecksReachesTheCallerAsItself() throws Exception {
        StackOverflowError error = new StackOverflowError("a check overflowed");
        processor.errorOnSupports(error);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Identities.onSite(TestData.MAIN, Identities.user(carol), () -> {
            // the caller's transaction is suspended by hand, so that nothing on the way wraps what the upload throws
            Transaction outer = transactions.suspend();
            try {
                media.store(jpeg("overflow.jpg").build());
            } catch (Throwable failure) {
                thrown.set(failure);
            } finally {
                transactions.resume(outer);
            }
            return null;
        });
        assertThat(thrown.get()).isSameAs(error);
        assertThat(storage.puts()).isZero();
    }
}
