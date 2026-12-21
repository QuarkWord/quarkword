package org.quarkword.theme.runtime;

/** A {@code quarkword-theme.json} that cannot be read: where in the file (a JSON pointer), and why. */
public final class DeclarationException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String pointer;
    private final String reason;

    public DeclarationException(String pointer, String reason) {
        super(pointer.isEmpty() ? reason : pointer + ": " + reason, null, false, false);
        this.pointer = pointer;
        this.reason = reason;
    }

    /** The JSON pointer of the value at fault ({@code /supports/3/1}); empty for the whole file. */
    public String pointer() {
        return pointer;
    }

    /** Why the value cannot be read. */
    public String reason() {
        return reason;
    }
}
