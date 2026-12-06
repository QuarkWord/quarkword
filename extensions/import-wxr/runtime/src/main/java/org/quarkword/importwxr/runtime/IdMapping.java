package org.quarkword.importwxr.runtime;

import java.util.OptionalLong;

/** The ids an import gave the posts and terms of its export: old id → new id. */
public interface IdMapping {

    /** The new id of the export's post {@code oldId}; empty when the import did not map it. */
    OptionalLong post(long oldId);

    /** The new id of the export's term {@code oldId}; empty when the import did not map it. */
    OptionalLong term(long oldId);
}
