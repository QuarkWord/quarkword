package org.quarkword.media.markup;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.media.MediaSize;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Processing;
import org.quarkword.posts.PostSnapshot;

/**
 * An attachment as its markup needs it: the srcset, the sizes, the dimensions read from a file name and the markup
 * WordPress puts in front of its description.
 *
 * @param id the attachment post's id
 * @param mimeType the attachment's type
 * @param fileUrl the main file's URL, {@code null} or empty when the attachment has none
 * @param title the raw title
 * @param fileName the stored file's name without its folder, used when the title is empty
 * @param alt the stored alternative text, raw
 * @param width the main file's width as the metadata stores it, empty when it stores none
 * @param height the main file's height as the metadata stores it, empty when it stores none
 * @param sizes the stored sizes in stored order, each with its URL
 * @param file the metadata's {@code file}: the main file's path below the uploads folder ({@code 2026/11/a.jpg}),
 *     empty when the metadata has none
 * @param uploadBaseUrl the URL of the uploads folder, without a trailing slash; empty when the file URLs are not
 *     under one (a storage that signs each URL)
 * @param originalImage the file name of the untouched upload, when the main file is a copy of it
 * @param poster the file URL of a video's cover image, empty when it has none
 */
public record AttachmentData(
        long id,
        String mimeType,
        String fileUrl,
        String title,
        String fileName,
        String alt,
        OptionalInt width,
        OptionalInt height,
        List<Size> sizes,
        String file,
        String uploadBaseUrl,
        Optional<String> originalImage,
        String poster) {

    public AttachmentData {
        Objects.requireNonNull(mimeType, "mimeType");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(fileName, "fileName");
        Objects.requireNonNull(alt, "alt");
        Objects.requireNonNull(width, "width");
        Objects.requireNonNull(height, "height");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(uploadBaseUrl, "uploadBaseUrl");
        Objects.requireNonNull(originalImage, "originalImage");
        Objects.requireNonNull(poster, "poster");
        sizes = List.copyOf(sizes);
    }

    /**
     * A stored size: its name, its file name (no folder), its dimensions, its type and its URL as the storage gives
     * it.
     */
    public record Size(String name, String file, int width, int height, String mimeType, String url) {

        public Size {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(mimeType, "mimeType");
            Objects.requireNonNull(url, "url");
        }
    }

    /**
     * The attachment {@code snapshot} with {@code fileUrl} as its file URL. Without metadata (still being made, failed,
     * or no stored file) it has no dimensions and no sizes. The sizes keep the stored order; their URLs, and the
     * uploads folder's, use {@code https} for a {@code secure} request. It has no poster ({@link #withPoster}).
     */
    public static AttachmentData of(MediaSnapshot snapshot, String fileUrl, boolean secure) {
        PostSnapshot post = snapshot.post();
        String attached = snapshot.attachedFile();
        boolean metadata = snapshot.processing() != Processing.PENDING
                && snapshot.processing() != Processing.FAILED
                && !attached.isEmpty();
        OptionalInt width = OptionalInt.empty();
        OptionalInt height = OptionalInt.empty();
        String file = "";
        List<Size> sizes = new ArrayList<>();
        if (metadata) {
            ObjectNode stored = snapshot.wordPressMetadata();
            width = dimension(stored.get("width"));
            height = dimension(stored.get("height"));
            JsonNode storedFile = stored.get("file");
            file = storedFile != null && storedFile.isTextual() ? storedFile.textValue() : "";
            for (Map.Entry<String, MediaSize> size : snapshot.sizes().entrySet()) {
                MediaSize value = size.getValue();
                sizes.add(new Size(
                        size.getKey(),
                        value.file(),
                        value.width(),
                        value.height(),
                        value.mimeType(),
                        scheme(snapshot.url(size.getKey()), secure)));
            }
        }
        String name = attached.substring(attached.lastIndexOf('/') + 1);
        String suffix = "/" + attached;
        String base = !attached.isEmpty() && fileUrl != null && fileUrl.endsWith(suffix)
                ? fileUrl.substring(0, fileUrl.length() - suffix.length())
                : "";
        return new AttachmentData(
                post.id().value(),
                snapshot.mimeType(),
                fileUrl,
                post.title(),
                name,
                snapshot.altText(),
                width,
                height,
                sizes,
                file,
                base,
                snapshot.originalImage(),
                "");
    }

    /** This attachment with {@code poster} as the file URL of its cover image. */
    public AttachmentData withPoster(String poster) {
        return new AttachmentData(
                id,
                mimeType,
                fileUrl,
                title,
                fileName,
                alt,
                width,
                height,
                sizes,
                file,
                uploadBaseUrl,
                originalImage,
                poster);
    }

    /**
     * This attachment as a secure request shows it: its file URL, its sizes' URLs and the poster with {@code https} in
     * place of {@code http}, as WordPress's attachment URL is; the uploads folder's URL, which a srcset is written
     * from, only when its host is exactly {@code requestHost} (the request's {@code Host} header, port included), as
     * WordPress's srcset checks it.
     */
    public AttachmentData withHttps(Optional<String> requestHost) {
        Objects.requireNonNull(requestHost, "requestHost");
        boolean sameHost = requestHost.isPresent()
                && !requestHost.get().isEmpty()
                && requestHost.get().equals(host(uploadBaseUrl));
        List<Size> secureSizes = new ArrayList<>(sizes.size());
        for (Size size : sizes) {
            secureSizes.add(new Size(
                    size.name(), size.file(), size.width(), size.height(), size.mimeType(), scheme(size.url(), true)));
        }
        return new AttachmentData(
                id,
                mimeType,
                fileUrl == null ? null : scheme(fileUrl, true),
                title,
                fileName,
                alt,
                width,
                height,
                secureSizes,
                file,
                sameHost ? scheme(uploadBaseUrl, true) : uploadBaseUrl,
                originalImage,
                scheme(poster, true));
    }

    /** The host of an {@code http://} or {@code https://} URL as PHP's {@code parse_url} reads it; "" otherwise. */
    static String host(String url) {
        int start = url.startsWith("https://") ? 8 : url.startsWith("http://") ? 7 : -1;
        if (start < 0) {
            return "";
        }
        int end = start;
        while (end < url.length() && "/?#".indexOf(url.charAt(end)) < 0) {
            end++;
        }
        String authority = url.substring(start, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        int colon = authority.lastIndexOf(':');
        return colon >= 0 && authority.indexOf(']') < colon ? authority.substring(0, colon) : authority;
    }

    /** Whether the attachment has a file URL. */
    public boolean hasUrl() {
        return fileUrl != null && !fileUrl.isEmpty();
    }

    /** The stored size named {@code name}. */
    public Optional<Size> size(String name) {
        for (Size size : sizes) {
            if (size.name().equals(name)) {
                return Optional.of(size);
            }
        }
        return Optional.empty();
    }

    /** {@code url} with {@code https} in place of {@code http} for a secure request. */
    static String scheme(String url, boolean secure) {
        return secure && url.startsWith("http://") ? "https://" + url.substring("http://".length()) : url;
    }

    private static OptionalInt dimension(JsonNode value) {
        return value != null && value.canConvertToInt() && value.isIntegralNumber()
                ? OptionalInt.of(value.intValue())
                : OptionalInt.empty();
    }
}
