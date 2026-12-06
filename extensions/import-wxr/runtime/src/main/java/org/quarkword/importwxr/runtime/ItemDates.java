package org.quarkword.importwxr.runtime;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * The dates of an item as an export writes them: {@code 2020-01-02 03:04:05}, which is what WordPress exports, and
 * the other forms WordPress's importer takes for a date: the day alone ({@code 2020-01-02}, midnight), a {@code T}
 * between day and time, and a fraction of a second, which is cut off.
 *
 * <p>An empty text and {@code 0} give no date. The zero date {@code 0000-00-00 00:00:00} gives none either, but is
 * told apart: to WordPress it is a date no post has. Anything else is no date at all: text around the date, a year of
 * other than four digits, the year 0, a day the calendar does not have, an hour beyond 23.
 */
final class ItemDates {

    /** What a date text holds. */
    enum Kind {
        /** Nothing: the text is absent, empty or {@code 0}. */
        NOT_GIVEN,
        /** The zero date. */
        ZERO,
        /** Text that is no date. */
        INVALID,
        /** A date. */
        GIVEN
    }

    /**
     * A date text as read.
     *
     * @param at the date when {@code kind} is {@link Kind#GIVEN}, else null
     */
    record Parsed(Kind kind, LocalDateTime at) {

        boolean given() {
            return kind == Kind.GIVEN;
        }
    }

    private static final Parsed NOT_GIVEN = new Parsed(Kind.NOT_GIVEN, null);

    private static final Parsed ZERO = new Parsed(Kind.ZERO, null);

    private static final Parsed INVALID = new Parsed(Kind.INVALID, null);

    private static final String ZERO_DATE = "0000-00-00 00:00:00";

    /** The longest text read: a date, a time and more digits of a fraction than anyone writes. */
    private static final int MAX_LENGTH = 64;

    private ItemDates() {}

    /** Reads an item's local date, {@code wp:post_date}. */
    static Parsed parse(String text) {
        if (text == null || text.isEmpty() || text.equals("0")) {
            return NOT_GIVEN;
        }
        if (text.equals(ZERO_DATE)) {
            return ZERO;
        }
        if (text.length() < 10 || text.length() > MAX_LENGTH) {
            return INVALID;
        }
        int year = number(text, 0, 4);
        int month = number(text, 5, 2);
        int day = number(text, 8, 2);
        if (year < 1 || month < 0 || day < 0 || text.charAt(4) != '-' || text.charAt(7) != '-') {
            return INVALID;
        }
        int hour = 0;
        int minute = 0;
        int second = 0;
        if (text.length() > 10) {
            if (text.length() < 19 || (text.charAt(10) != ' ' && text.charAt(10) != 'T')) {
                return INVALID;
            }
            hour = number(text, 11, 2);
            minute = number(text, 14, 2);
            second = number(text, 17, 2);
            if (hour < 0 || minute < 0 || second < 0 || text.charAt(13) != ':' || text.charAt(16) != ':') {
                return INVALID;
            }
            if (text.length() > 19 && !fraction(text, 19)) {
                return INVALID;
            }
        }
        try {
            return new Parsed(Kind.GIVEN, LocalDateTime.of(year, month, day, hour, minute, second));
        } catch (DateTimeException noSuchDate) {
            return INVALID;
        }
    }

    /**
     * Reads an item's GMT date, {@code wp:post_date_gmt}: the instant, or empty for anything that is not a date, the
     * zero date included.
     */
    static Optional<Instant> gmt(String text) {
        Parsed parsed = parse(text);
        return parsed.given() ? Optional.of(parsed.at().toInstant(ZoneOffset.UTC)) : Optional.empty();
    }

    /** The {@code length} digits at {@code from} as a number; -1 when one of them is no digit. */
    private static int number(String text, int from, int length) {
        int value = 0;
        for (int i = from; i < from + length; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }

    /** Whether the text from {@code from} on is a dot and at least one digit, and nothing else. */
    private static boolean fraction(String text, int from) {
        if (text.charAt(from) != '.' || from + 1 == text.length()) {
            return false;
        }
        for (int i = from + 1; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }
}
