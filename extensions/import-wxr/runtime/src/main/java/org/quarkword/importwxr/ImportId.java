package org.quarkword.importwxr;

/** The id of an import job. */
public record ImportId(long value) {

    public ImportId {
        if (value <= 0) {
            throw new IllegalArgumentException("an import id is positive, not " + value);
        }
    }

    public static ImportId of(long value) {
        return new ImportId(value);
    }
}
