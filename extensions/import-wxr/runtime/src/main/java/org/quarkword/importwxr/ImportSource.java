package org.quarkword.importwxr;

import java.nio.file.Path;
import java.util.Objects;

/** Where the export to import comes from. Either way the file is copied into the import spool before the job starts. */
public sealed interface ImportSource {

    /**
     * A file on the server, for exports larger than an upload may be. It must lie, once symbolic links are resolved,
     * under one of the directories {@code quarkword.import.allowed-directories} lists; with none listed, every server
     * path is refused. The file itself is left in place.
     */
    record ServerPath(Path path) implements ImportSource {
        public ServerPath {
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * A file the server received, such as an uploaded request part. It is trusted as it is (no directory check), so it
     * must never be a path a client named: a client's path goes through {@link ServerPath}. It is copied, so the caller
     * may delete it once {@link WxrImports#start} returns; {@code name} is the file name to show for the job.
     */
    record Upload(Path file, String name) implements ImportSource {
        public Upload {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(name, "name");
        }
    }
}
