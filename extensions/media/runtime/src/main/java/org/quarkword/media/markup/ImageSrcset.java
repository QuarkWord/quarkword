package org.quarkword.media.markup;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.media.markup.AttachmentData.Size;

/**
 * WordPress's responsive-image arithmetic: the {@code srcset} of an image shown from an attachment, its
 * {@code sizes} value, the aspect-ratio match between two sizes and the fit of a size into a box.
 */
public final class ImageSrcset {

    /** Sizes wider than this are left out of a srcset, unless they are the displayed file. */
    public static final int MAX_SRCSET_WIDTH = 2048;

    /** The length of the timestamp in an edited image's name marker ({@code -e} and the digits). */
    private static final int EDIT_DIGITS = 13;

    private ImageSrcset() {}

    /** One file that may join a srcset. */
    private record Candidate(String file, int width, int height, String url) {}

    /**
     * The srcset of the image {@code src} shown at {@code width}x{@code height}: the stored sizes in stored order,
     * then the main file, each kept when its aspect ratio matches the shown one, is at most {@value
     * #MAX_SRCSET_WIDTH} pixels wide (the displayed file at any width) and, for an edited image's src, carries the
     * same edit marker; one entry per width, a later file replacing an earlier one's URL in its place; the displayed
     * file, found as the first file whose folder and name occur in {@code src}, is put first. Empty without stored
     * sizes, with a {@code file} shorter than four bytes, for a width below one, when no file is the displayed one,
     * with fewer than two entries, and for an animated GIF's main file (its thumbnail stored as a GIF), which is never
     * a candidate. Every space in a URL is written {@code %20}.
     *
     * <p>The URLs are the uploads folder's URL, the main file's folder and the file name, when every stored URL has
     * that form; otherwise each file's own stored URL, and a file whose URL is {@code src} itself is the displayed
     * one too.
     */
    public static Optional<String> srcset(AttachmentData a, String src, long width, long height) {
        String metaFile = a.file();
        if (a.sizes().isEmpty() || metaFile.getBytes(StandardCharsets.UTF_8).length < 4 || width < 1) {
            return Optional.empty();
        }
        List<Candidate> candidates = new ArrayList<>(a.sizes().size() + 1);
        for (Size size : a.sizes()) {
            candidates.add(new Candidate(size.file(), size.width(), size.height(), size.url()));
        }
        boolean gifThumbnail =
                a.size("thumbnail").map(t -> t.mimeType().equals("image/gif")).orElse(false);
        if (gifThumbnail) {
            if (src.contains(metaFile)) {
                return Optional.empty();
            }
        } else if (a.width().isPresent() && a.height().isPresent()) {
            candidates.add(new Candidate(
                    baseName(metaFile),
                    a.width().getAsInt(),
                    a.height().getAsInt(),
                    a.fileUrl() == null ? "" : a.fileUrl()));
        }
        String dirname = relativeFolder(metaFile);
        String base = trimTrailingSlashes(a.uploadBaseUrl()) + "/" + dirname;
        boolean baseForm = !a.uploadBaseUrl().isEmpty();
        for (Candidate candidate : candidates) {
            // a secure request may have switched the file URLs to https and kept the folder's scheme
            if (baseForm && !sameButScheme(candidate.url(), base + candidate.file())) {
                baseForm = false;
            }
        }
        String marker = editMarker(baseName(src));
        Map<Integer, String> sources = new LinkedHashMap<>();
        boolean srcMatched = false;
        for (Candidate candidate : candidates) {
            String url = baseForm ? base + candidate.file() : candidate.url();
            boolean isSrc = false;
            if (!srcMatched
                    && (src.contains(dirname + candidate.file()) || (!baseForm && src.equals(candidate.url())))) {
                srcMatched = true;
                isSrc = true;
            }
            if (marker != null && candidate.file().indexOf(marker) <= 0) {
                continue;
            }
            if (candidate.width() > MAX_SRCSET_WIDTH && !isSrc) {
                continue;
            }
            if (!matchesRatio(width, height, candidate.width(), candidate.height())) {
                continue;
            }
            if (isSrc) {
                Map<Integer, String> first = new LinkedHashMap<>();
                first.put(candidate.width(), url);
                sources.forEach(first::putIfAbsent);
                sources = first;
            } else {
                sources.put(candidate.width(), url);
            }
        }
        if (!srcMatched || sources.size() < 2) {
            return Optional.empty();
        }
        StringBuilder out = new StringBuilder();
        for (Map.Entry<Integer, String> source : sources.entrySet()) {
            if (!out.isEmpty()) {
                out.append(", ");
            }
            out.append(source.getValue().replace(" ", "%20"))
                    .append(' ')
                    .append(source.getKey())
                    .append('w');
        }
        return Optional.of(out.toString());
    }

    /**
     * The {@code sizes} value of an image shown {@code width} pixels wide (its absolute value, as WordPress reads it);
     * empty for a width of 0.
     */
    public static Optional<String> sizes(long width) {
        long pixels = width == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(width);
        if (pixels == 0) {
            return Optional.empty();
        }
        return Optional.of("(max-width: " + pixels + "px) 100vw, " + pixels + "px");
    }

    /**
     * Whether two sizes have the same aspect ratio: the wider, fitted to the other one's width, is within one pixel of
     * it each way.
     */
    public static boolean matchesRatio(long width1, long height1, long width2, long height2) {
        boolean firstLarger = width1 > width2;
        long[] fitted = firstLarger ? fit(width1, height1, width2, 0) : fit(width2, height2, width1, 0);
        long expectedWidth = firstLarger ? width2 : width1;
        long expectedHeight = firstLarger ? height2 : height1;
        return Math.abs(fitted[0] - expectedWidth) <= 1 && Math.abs(fitted[1] - expectedHeight) <= 1;
    }

    /**
     * WordPress's fit arithmetic: {@code w0}x{@code h0} fitted into {@code maxWidth}x{@code maxHeight} (0 = no limit)
     * without enlarging, rounded half away from zero, at least one pixel each way, a result one pixel short of a
     * limit it was scaled to bumped to the limit.
     */
    public static int[] constrain(int w0, int h0, int maxWidth, int maxHeight) {
        long[] fitted = fit(w0, h0, maxWidth, maxHeight);
        return new int[] {(int) fitted[0], (int) fitted[1]};
    }

    /** {@link #constrain} in PHP's 64-bit integers, as WordPress reads dimensions written in a tag. */
    public static long[] fit(long w0, long h0, long maxWidth, long maxHeight) {
        if (maxWidth == 0 && maxHeight == 0) {
            return new long[] {w0, h0};
        }
        double widthRatio = 1.0;
        double heightRatio = 1.0;
        boolean didWidth = false;
        boolean didHeight = false;
        if (maxWidth > 0 && w0 > maxWidth) {
            widthRatio = maxWidth / (double) w0;
            didWidth = true;
        }
        if (maxHeight > 0 && h0 > maxHeight) {
            heightRatio = maxHeight / (double) h0;
            didHeight = true;
        }
        double smaller = Math.min(widthRatio, heightRatio);
        double larger = Math.max(widthRatio, heightRatio);
        double ratio = round(w0 * larger) <= maxWidth && round(h0 * larger) <= maxHeight ? larger : smaller;
        long width = Math.max(1, round(w0 * ratio));
        long height = Math.max(1, round(h0 * ratio));
        if (didWidth && width == maxWidth - 1L) {
            width = maxWidth;
        }
        if (didHeight && height == maxHeight - 1L) {
            height = maxHeight;
        }
        return new long[] {width, height};
    }

    /** PHP's round to an integer: half away from zero on the value's shortest decimal form. */
    private static long round(double value) {
        return BigDecimal.valueOf(value).setScale(0, RoundingMode.HALF_UP).longValue();
    }

    /**
     * The folder of the metadata's file with a trailing slash, empty for a file without one; a legacy absolute
     * folder keeps only what follows {@code wp-content/uploads} (README D24 on a folder named {@code 0}).
     */
    static String relativeFolder(String file) {
        int slash = file.lastIndexOf('/');
        if (slash < 0) {
            return "";
        }
        String folder = file.substring(0, slash);
        while (folder.length() > 1 && folder.endsWith("/")) {
            folder = folder.substring(0, folder.length() - 1);
        }
        if (folder.isEmpty()) {
            folder = "/";
        }
        int legacy = folder.indexOf("wp-content/uploads");
        if (legacy >= 0) {
            folder = folder.substring(legacy + "wp-content/uploads".length());
            while (folder.startsWith("/")) {
                folder = folder.substring(1);
            }
            if (folder.isEmpty()) {
                return "";
            }
        }
        return trimTrailingSlashes(folder) + "/";
    }

    /**
     * WordPress's {@code wp_basename}: the last segment of {@code path}, where both {@code /} and {@code \} separate
     * segments and trailing separators are ignored; empty for a path of separators only.
     */
    public static String baseName(String path) {
        int end = path.length();
        while (end > 0 && (path.charAt(end - 1) == '/' || path.charAt(end - 1) == '\\')) {
            end--;
        }
        int start = end;
        while (start > 0 && path.charAt(start - 1) != '/' && path.charAt(start - 1) != '\\') {
            start--;
        }
        return path.substring(start, end);
    }

    /**
     * Whether {@code src} shows an image from before a later edit: the metadata's {@code file} carries an edit marker
     * ({@code -e} and thirteen digits) that {@code src}'s file name lacks.
     */
    public static boolean srcLacksEditMarker(AttachmentData a, String src) {
        String marker = editMarker(a.file());
        return marker != null && !baseName(src).contains(marker);
    }

    /** The first {@code -e} followed by thirteen digits in {@code name}, or null. */
    private static String editMarker(String name) {
        for (int i = name.indexOf("-e"); i >= 0; i = name.indexOf("-e", i + 1)) {
            int end = i + 2 + EDIT_DIGITS;
            if (end > name.length()) {
                return null;
            }
            boolean digits = true;
            for (int j = i + 2; j < end && digits; j++) {
                char c = name.charAt(j);
                digits = c >= '0' && c <= '9';
            }
            if (digits) {
                return name.substring(i, end);
            }
        }
        return null;
    }

    private static String trimTrailingSlashes(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '/' || text.charAt(end - 1) == '\\')) {
            end--;
        }
        return text.substring(0, end);
    }

    /** Whether two URLs are equal once an {@code https://} start is read as {@code http://}. */
    private static boolean sameButScheme(String a, String b) {
        return withoutHttps(a).equals(withoutHttps(b));
    }

    private static String withoutHttps(String url) {
        return url.startsWith("https://") ? "http://" + url.substring("https://".length()) : url;
    }
}
