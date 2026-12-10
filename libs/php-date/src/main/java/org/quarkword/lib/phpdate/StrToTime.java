package org.quarkword.lib.phpdate;

import java.time.LocalDate;
import java.util.OptionalLong;

/**
 * PHP's {@code strtotime(text)} for the date-time texts WordPress's blocks write and read, in WordPress's default zone
 * UTC. A hand-written scanner that reads the text once.
 */
public final class StrToTime {

    /** Longer texts are not read. */
    public static final int MAX_LENGTH = 64;

    private static final long DAY = 86_400;
    private static final int FRACTION_DIGITS_AFTER_AT = 6;
    private static final int DIGITS_AFTER_AT = 24;

    private StrToTime() {}

    /**
     * PHP's {@code strtotime(text)} for the date-time forms WordPress's blocks write and read:
     * <ul>
     *   <li>ISO 8601 date-times {@code 2026-03-04T05:06:07}: {@code T}, {@code t} or spaces between date and time;
     *       seconds optional, and a fraction after them ignored;
     *   <li>the basic form {@code 20260304T050607} (seconds optional);
     *   <li>a date alone ({@code 2026-03-04}, midnight);
     *   <li>after any of these, a zone {@code Z} or {@code z}, or an offset {@code ±h}, {@code ±hh}, {@code ±hhmm},
     *       {@code ±h:mm} or {@code ±hh:mm} with hours 0–24 and minutes 0–59, with spaces before it allowed; without a zone the
     *       time is UTC, WordPress's default zone;
     *   <li>{@code @<seconds>}, with at most 24 digits, negative or with up to six fraction digits, rounded down as PHP
     *       rounds it.
     * </ul>
     * Months 0–12, days 0–31, hours 0–24, minutes 0–59 and seconds 0–60 are accepted, and roll over as PHP rolls them:
     * month 0 is December of the year before, day 0 the last day of the month before, days past the month's end run
     * into the next month, hour 24 is the next midnight and second 60 the next minute. White space around the text is
     * ignored. Empty for every other text, PHP's relative forms ({@code tomorrow}, {@code +1 day}) and zone
     * abbreviations among them, and for text longer than {@value #MAX_LENGTH} characters.
     */
    public static OptionalLong parse(String text) {
        if (text == null || text.length() > MAX_LENGTH) {
            return OptionalLong.empty();
        }
        int start = 0;
        int end = text.length();
        while (start < end && isSpace(text.charAt(start))) {
            start++;
        }
        while (end > start && isSpace(text.charAt(end - 1))) {
            end--;
        }
        if (start == end) {
            return OptionalLong.empty();
        }
        Scanner s = new Scanner(text, start, end);
        return text.charAt(start) == '@' ? s.unixTime() : s.dateTime();
    }

    /** PHP's white space around a date text: space, tab, line feed, carriage return, vertical tab and form feed. */
    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000b' || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** One pass over {@code text[pos, end)}. */
    private static final class Scanner {
        private final String text;
        private final int end;
        private int pos;

        Scanner(String text, int start, int end) {
            this.text = text;
            this.pos = start;
            this.end = end;
        }

        /** {@code @[-]digits[.d{1,6}]}, rounded down. */
        OptionalLong unixTime() {
            pos++; // '@'
            boolean negative = peek() == '-';
            if (negative) {
                pos++;
            }
            int digitsStart = pos;
            long value = 0;
            while (pos < end && isDigit(text.charAt(pos))) {
                int digit = text.charAt(pos) - '0';
                // accumulate negatively so that Long.MIN_VALUE fits
                if (value < (Long.MIN_VALUE + digit) / 10) {
                    return OptionalLong.empty();
                }
                value = value * 10 - digit;
                pos++;
            }
            if (pos == digitsStart || pos - digitsStart > DIGITS_AFTER_AT) {
                return OptionalLong.empty();
            }
            boolean fractionAboveZero = false;
            if (peek() == '.') {
                pos++;
                int fractionStart = pos;
                while (pos < end && isDigit(text.charAt(pos))) {
                    fractionAboveZero |= text.charAt(pos) != '0';
                    pos++;
                }
                int digits = pos - fractionStart;
                if (digits == 0 || digits > FRACTION_DIGITS_AFTER_AT) {
                    return OptionalLong.empty();
                }
            }
            if (pos != end) {
                return OptionalLong.empty();
            }
            if (!negative) {
                if (value == Long.MIN_VALUE) {
                    return OptionalLong.empty();
                }
                return OptionalLong.of(-value);
            }
            if (fractionAboveZero) {
                if (value == Long.MIN_VALUE) {
                    return OptionalLong.empty();
                }
                value--;
            }
            return OptionalLong.of(value);
        }

        /** An ISO or basic date, an optional time, an optional zone. */
        OptionalLong dateTime() {
            int year;
            int month;
            int day;
            int hour = 0;
            int minute = 0;
            int second = 0;
            int digits = digitRun();
            if (digits == 4 && peekAt(4) == '-') {
                year = number(4);
                pos++;
                if (digitRun() != 2) {
                    return OptionalLong.empty();
                }
                month = number(2);
                if (peek() != '-') {
                    return OptionalLong.empty();
                }
                pos++;
                if (digitRun() != 2) {
                    return OptionalLong.empty();
                }
                day = number(2);
                int afterDate = pos;
                char c = peek();
                boolean timeFollows = false;
                if (c == 'T' || c == 't') {
                    pos++;
                    timeFollows = true;
                } else {
                    skipBlanks();
                    timeFollows = pos > afterDate && isDigit(peek());
                }
                if (timeFollows) {
                    if (digitRun() != 2) {
                        return OptionalLong.empty();
                    }
                    hour = number(2);
                    if (peek() != ':') {
                        return OptionalLong.empty();
                    }
                    pos++;
                    if (digitRun() != 2) {
                        return OptionalLong.empty();
                    }
                    minute = number(2);
                    if (peek() == ':') {
                        pos++;
                        if (digitRun() != 2) {
                            return OptionalLong.empty();
                        }
                        second = number(2);
                        if (peek() == '.') {
                            pos++;
                            while (pos < end && isDigit(text.charAt(pos))) {
                                pos++;
                            }
                        }
                    }
                }
            } else if (digits == 8 && (peekAt(8) == 'T' || peekAt(8) == 't')) {
                year = number(4);
                month = number(2);
                day = number(2);
                pos++;
                int time = digitRun();
                if (time != 4 && time != 6) {
                    return OptionalLong.empty();
                }
                hour = number(2);
                minute = number(2);
                if (time == 6) {
                    second = number(2);
                }
            } else {
                return OptionalLong.empty();
            }
            skipBlanks();
            int offset = 0;
            if (pos < end) {
                OptionalLong zone = zone();
                if (zone.isEmpty() || pos != end) {
                    return OptionalLong.empty();
                }
                offset = (int) zone.getAsLong();
            }
            if (month > 12 || day > 31 || hour > 24 || minute > 59 || second > 60) {
                return OptionalLong.empty();
            }
            long epochDay = LocalDate.of(year, 1, 1)
                    .plusMonths(month - 1L)
                    .plusDays(day - 1L)
                    .toEpochDay();
            return OptionalLong.of(epochDay * DAY + hour * 3_600L + minute * 60L + second - offset);
        }

        /** {@code Z}, {@code z}, or a signed offset in seconds east of UTC; empty when the text is no zone. */
        private OptionalLong zone() {
            char c = peek();
            if (c == 'Z' || c == 'z') {
                pos++;
                return OptionalLong.of(0);
            }
            if (c != '+' && c != '-') {
                return OptionalLong.empty();
            }
            pos++;
            int hours;
            int minutes = 0;
            int run = digitRun();
            if (run == 1 || run == 2) {
                hours = number(run);
                if (peek() == ':') {
                    pos++;
                    if (digitRun() != 2) {
                        return OptionalLong.empty();
                    }
                    minutes = number(2);
                }
            } else if (run == 4) {
                hours = number(2);
                minutes = number(2);
            } else {
                return OptionalLong.empty();
            }
            if (hours > 24 || minutes > 59) {
                return OptionalLong.empty();
            }
            int seconds = hours * 3_600 + minutes * 60;
            return OptionalLong.of(c == '-' ? -seconds : seconds);
        }

        private void skipBlanks() {
            while (pos < end && (text.charAt(pos) == ' ' || text.charAt(pos) == '\t')) {
                pos++;
            }
        }

        /** How many digits start at the position, without moving. */
        private int digitRun() {
            int i = pos;
            while (i < end && isDigit(text.charAt(i))) {
                i++;
            }
            return i - pos;
        }

        /** Reads {@code count} digits known to be there. */
        private int number(int count) {
            int value = 0;
            for (int i = 0; i < count; i++) {
                value = value * 10 + (text.charAt(pos++) - '0');
            }
            return value;
        }

        private char peek() {
            return pos < end ? text.charAt(pos) : '\0';
        }

        private char peekAt(int ahead) {
            return pos + ahead < end ? text.charAt(pos + ahead) : '\0';
        }
    }
}
