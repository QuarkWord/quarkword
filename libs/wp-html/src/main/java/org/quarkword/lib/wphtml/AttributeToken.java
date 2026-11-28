package org.quarkword.lib.wphtml;

/**
 * The first occurrence of an attribute on an opening tag, as the scanner found it. Offsets are char offsets into the
 * processor's current document.
 *
 * @param name the name as written
 * @param comparableName the name with NUL as U+FFFD, then ASCII-lowercased: the lookup key
 * @param valueStart where the value starts, without quotes (the end of the name for a boolean attribute)
 * @param valueLength the length of the value, without quotes (0 for a boolean attribute)
 * @param start where the attribute starts: its first name character
 * @param length the length of the whole attribute, through the end of the value or its closing quote
 * @param isBoolean whether the attribute has no value
 */
record AttributeToken(
        String name,
        String comparableName,
        int valueStart,
        int valueLength,
        int start,
        int length,
        boolean isBoolean) {}
