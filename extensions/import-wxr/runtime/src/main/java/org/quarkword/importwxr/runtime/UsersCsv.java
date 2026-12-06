package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.dataformat.csv.CsvFactory;
import com.fasterxml.jackson.dataformat.csv.CsvParser;
import java.io.CharConversionException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.security.PasswordHash;

/**
 * Reads the password hashes of a users CSV: a header row naming the columns, of which {@code user_login} and
 * {@code user_pass} are read (WordPress's {@code ID,user_login,user_email,user_pass} and any other columns, in any
 * order), then one row per user. Only rows of the logins asked for are looked at; a login is compared exactly.
 *
 * <p>A file is read whole or not at all: one that is too large, has too many rows, has no usable header or is not
 * well-formed CSV gives no hash and one problem. A row whose hash WordPress's login could not check, and a login
 * listed with two different hashes, give no hash for that login and a problem each.
 *
 * <p>Nothing this class reports or throws carries a cell, a line of the file or the file's name: a problem names the
 * row's number and the login, which the caller asked for. The parser's own exceptions quote the input, so they are
 * never passed on, nor kept as a cause.
 */
final class UsersCsv {

    /** The largest file read unless the caller says otherwise. */
    static final long DEFAULT_MAX_BYTES = 10L * 1024 * 1024;

    /** The most rows read, the header included, unless the caller says otherwise. */
    static final int DEFAULT_MAX_ROWS = 100_000;

    /** The problem of a file that gave no hash at all. */
    static final String UNREADABLE = "users_csv_unreadable";

    /** The problem of a row that gave no hash for its login. */
    static final String ROW = "users_csv_row";

    private static final String LOGIN = "user_login";

    private static final String PASS = "user_pass";

    /** No header name that is read is longer; longer cells of the header row are other columns. */
    private static final int MAX_HEADER_NAME = 64;

    private static final CsvFactory CSV = new CsvFactory();

    private UsersCsv() {}

    /** {@link #read(Path, Set, Problems, long, int)} with the default limits. */
    static Map<String, PasswordHash> read(Path csv, Set<String> logins, Problems problems) {
        return read(csv, logins, problems, DEFAULT_MAX_BYTES, DEFAULT_MAX_ROWS);
    }

    /**
     * The hash of each of {@code logins} the file gives one for; what it could not use is added to {@code problems}.
     *
     * @throws UncheckedIOException when the file cannot be opened or read; its message names neither the file nor
     *     anything in it, and it has no cause
     */
    static Map<String, PasswordHash> read(Path csv, Set<String> logins, Problems problems, long maxBytes, int maxRows) {
        try {
            if (Files.size(csv) > maxBytes) {
                problems.add(refused(tooLarge(maxBytes)));
                return Map.of();
            }
            try (InputStream in = Files.newInputStream(csv)) {
                return read(in, logins, problems, maxBytes, maxRows);
            }
        } catch (IOException failure) {
            // the exception names the file, so only its kind is passed on
            throw new UncheckedIOException(new IOException(
                    "the users CSV could not be read (" + failure.getClass().getSimpleName() + ")"));
        }
    }

    /**
     * As {@link #read(Path, Set, Problems, long, int)}, from a stream, which is read to at most {@code maxBytes}.
     *
     * @throws IOException when the stream fails
     */
    static Map<String, PasswordHash> read(
            InputStream in, Set<String> logins, Problems problems, long maxBytes, int maxRows) throws IOException {
        Limited limited = new Limited(in, maxBytes);
        Reading reading = new Reading(logins, maxRows);
        try (CsvParser parser = CSV.createParser(limited)) {
            reading.read(parser);
        } catch (Refused refused) {
            problems.add(refused(refused.getMessage()));
            return Map.of();
        } catch (JacksonException | CharConversionException | RuntimeException malformed) {
            if (limited.exceeded) {
                problems.add(refused(tooLarge(maxBytes)));
            } else {
                problems.add(refused("The users CSV is not well-formed near row " + reading.row
                        + "; no password was imported from it."));
            }
            return Map.of();
        } catch (IOException failure) {
            if (limited.exceeded) {
                problems.add(refused(tooLarge(maxBytes)));
                return Map.of();
            }
            throw failure;
        }
        reading.problems.forEach(problems::add);
        return Collections.unmodifiableMap(reading.hashes);
    }

    private static String tooLarge(long maxBytes) {
        return "The users CSV is larger than " + maxBytes + " bytes; no password was imported from it.";
    }

    private static ImportProblem refused(String message) {
        return ImportProblem.of(UNREADABLE, message);
    }

    /** One pass over a file's rows. */
    private static final class Reading {

        private final Set<String> logins;

        private final int maxRows;

        final Map<String, PasswordHash> hashes = new LinkedHashMap<>();

        final List<ImportProblem> problems = new ArrayList<>();

        /** The logins listed with different hashes: none of their rows counts. */
        private final Set<String> ambiguous = new HashSet<>();

        /** The number of the row being read, the first row of the file being 1; blank lines count. */
        int row;

        private boolean header;

        private int loginAt = -1;

        private int passAt = -1;

        Reading(Set<String> logins, int maxRows) {
            this.logins = logins;
            this.maxRows = maxRows;
        }

        void read(CsvParser parser) throws IOException {
            JsonToken token;
            while ((token = parser.nextToken()) != null) {
                if (token != JsonToken.START_ARRAY) {
                    continue;
                }
                row++;
                if (row > maxRows) {
                    throw new Refused(
                            "The users CSV has more than " + maxRows + " rows; no password was imported from it.");
                }
                row(parser);
            }
            if (!header) {
                throw noHeader();
            }
        }

        private void row(CsvParser parser) throws IOException {
            int cell = 0;
            boolean blank = false;
            boolean twice = false;
            String login = null;
            String pass = null;
            JsonToken token;
            while ((token = parser.nextToken()) != JsonToken.END_ARRAY) {
                if (token == null) {
                    throw new Refused(
                            "The users CSV is not well-formed near row " + row + "; no password was imported from it.");
                }
                if (cell == 0) {
                    blank = parser.getTextLength() == 0 || parser.getText().isBlank();
                }
                if (!header) {
                    String name = parser.getTextLength() > MAX_HEADER_NAME ? "" : headerName(parser.getText());
                    if (name.equals(LOGIN)) {
                        twice |= loginAt >= 0;
                        loginAt = cell;
                    } else if (name.equals(PASS)) {
                        twice |= passAt >= 0;
                        passAt = cell;
                    }
                } else if (cell == loginAt) {
                    login = parser.getText();
                } else if (cell == passAt) {
                    pass = parser.getText();
                }
                cell++;
            }
            if (cell <= 1 && (cell == 0 || blank)) {
                // an empty line
                return;
            }
            if (!header) {
                if (twice || loginAt < 0 || passAt < 0) {
                    throw noHeader();
                }
                header = true;
                return;
            }
            if (login != null && logins.contains(login)) {
                hash(login, pass);
            }
        }

        private void hash(String login, String pass) {
            if (ambiguous.contains(login)) {
                return;
            }
            PasswordHash hash = null;
            if (pass != null && !pass.isEmpty() && pass.length() <= PasswordHash.MAX_BYTES) {
                try {
                    hash = PasswordHash.wordpress(pass);
                } catch (IllegalArgumentException unsupported) {
                    // reported below, without the value
                }
            }
            if (hash == null) {
                problems.add(about(login, "unsupported password hash"));
                return;
            }
            PasswordHash known = hashes.putIfAbsent(login, hash);
            if (known != null && !known.value().equals(hash.value())) {
                hashes.remove(login);
                ambiguous.add(login);
                problems.add(about(
                        login, "the login is listed with different password hashes; no password was imported for it"));
            }
        }

        private ImportProblem about(String login, String what) {
            String label = AuthorNames.label(login);
            return new ImportProblem(ROW, -1, -1, Optional.of(label), "row " + row + " (" + label + "): " + what);
        }

        private static Refused noHeader() {
            return new Refused("The users CSV has no header row with one user_login and one user_pass column;"
                    + " no password was imported from it.");
        }

        /** A header cell as it is compared: without a byte order mark and padding, in lower case. */
        private static String headerName(String cell) {
            String name = cell.startsWith("\uFEFF") ? cell.substring(1) : cell;
            return name.strip().toLowerCase(Locale.ROOT);
        }
    }

    /** A file that is not read, and why, in words for the user. */
    private static final class Refused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Refused(String message) {
            super(message, null, false, false);
        }
    }

    /** Passes at most a number of bytes on, then fails: a file that grew, or a stream without end, stops there. */
    private static final class Limited extends FilterInputStream {

        private long left;

        boolean exceeded;

        Limited(InputStream in, long max) {
            super(in);
            this.left = max;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value >= 0) {
                count(1);
            }
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) {
                count(read);
            }
            return read;
        }

        private void count(int read) throws IOException {
            left -= read;
            if (left < 0) {
                exceeded = true;
                throw new IOException("the users CSV is larger than its limit");
            }
        }
    }
}
