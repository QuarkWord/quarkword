package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;

/**
 * The README "Usage" examples: each Java block of the README is a part of this file, line for line, and runs here
 * against a {@link WxrImports} that records its calls.
 */
class ReadmeExampleTest {

    static final Path README = Path.of("..", "README.md");

    static final Path SOURCE =
            Path.of("src", "test", "java", "org", "quarkword", "importwxr", "runtime", "ReadmeExampleTest.java");

    /** Records the calls the examples make; answers like a site without jobs. */
    static final class Recording implements WxrImports {

        final List<Object> calls = new ArrayList<>();

        @Override
        public ImportId start(SiteId site, ImportSource source, ImportOptions options) {
            calls.add(List.of(site, source, options));
            return ImportId.of(calls.size());
        }

        @Override
        public Optional<ImportStatus> status(ImportId id) {
            calls.add(id);
            return Optional.empty();
        }

        @Override
        public List<ImportStatus> list(SiteId site, int limit) {
            calls.add(limit);
            return List.of();
        }

        @Override
        public ImportStatus cancel(ImportId id) {
            calls.add(id);
            return null;
        }
    }

    static void startAndFollow(WxrImports imports, SiteId site, Path uploadedFile) {
        ImportId id =
                imports.start(site, new ImportSource.Upload(uploadedFile, "export.xml"), ImportOptions.defaults());
        Optional<ImportStatus> status = imports.status(id);
        List<ImportStatus> recent = imports.list(site, 10);
        ImportStatus stopping = imports.cancel(id);
        assertThat(status).isEmpty();
        assertThat(recent).isEmpty();
        assertThat(stopping).isNull();
    }

    static ImportId startWithOptions(WxrImports imports, SiteId site, Path uploadedCsv, UserId alice, UserId editor) {
        ImportOptions options = new ImportOptions(
                true, // fetchAttachments
                true, // rewriteUrls
                true, // preserveIds
                Map.of("alice", new AuthorChoice.Existing(alice), "bob", new AuthorChoice.Create()),
                Optional.of(uploadedCsv), // usersCsv
                Optional.of(editor)); // defaultAuthor
        ImportId id = imports.start(site, new ImportSource.ServerPath(Path.of("/srv/exports/site.xml")), options);
        return id;
    }

    @Test
    void theFirstExampleStartsFollowsAndCancelsOneImport() {
        Recording imports = new Recording();
        SiteId site = new SiteId(1);
        startAndFollow(imports, site, Path.of("upload.part"));

        ImportId id = ImportId.of(1);
        assertThat(imports.calls)
                .containsExactly(
                        List.of(
                                site,
                                new ImportSource.Upload(Path.of("upload.part"), "export.xml"),
                                ImportOptions.defaults()),
                        id,
                        10,
                        id);
    }

    @Test
    void theSecondExampleMapsAuthorsAndNamesTheCsvAndTheDefaultAuthor() {
        Recording imports = new Recording();
        SiteId site = new SiteId(2);
        UserId alice = new UserId(7);
        UserId editor = new UserId(8);
        startWithOptions(imports, site, Path.of("users.part"), alice, editor);

        assertThat(imports.calls).hasSize(1);
        ImportOptions options = (ImportOptions) ((List<?>) imports.calls.get(0)).get(2);
        assertThat(options.authorMapping())
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("alice", new AuthorChoice.Existing(alice), "bob", new AuthorChoice.Create()));
        assertThat(options.usersCsv()).contains(Path.of("users.part"));
        assertThat(options.defaultAuthor()).contains(editor);
        assertThat(options.fetchAttachments() && options.rewriteUrls() && options.preserveIds())
                .isTrue();
        assertThat(((List<?>) imports.calls.get(0)).get(1))
                .isEqualTo(new ImportSource.ServerPath(Path.of("/srv/exports/site.xml")));
    }

    @Test
    void everyJavaBlockOfTheReadmeIsInThisFile() throws IOException {
        String source = joined(Files.readAllLines(SOURCE, StandardCharsets.UTF_8));
        List<List<String>> blocks = javaBlocks(Files.readAllLines(README, StandardCharsets.UTF_8));

        assertThat(blocks).as("Java blocks of the README").hasSize(2);
        for (List<String> block : blocks) {
            // the formatter may break a line of this file where the README does not: compare the words
            assertThat(source).as("README block %s", block).contains(joined(block));
        }
    }

    static List<List<String>> javaBlocks(List<String> lines) {
        List<List<String>> blocks = new ArrayList<>();
        List<String> block = null;
        for (String line : lines) {
            if (block == null && line.equals("```java")) {
                block = new ArrayList<>();
            } else if (block != null && line.equals("```")) {
                blocks.add(block);
                block = null;
            } else if (block != null) {
                block.add(line);
            }
        }
        return blocks;
    }

    /** The lines' words joined by single spaces. */
    static String joined(List<String> lines) {
        return String.join(" ", String.join(" ", lines).strip().split("\\s+"));
    }
}
