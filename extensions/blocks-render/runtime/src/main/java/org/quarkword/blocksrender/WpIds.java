package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import org.jboss.logging.Logger;

/**
 * WordPress's content-derived ids. The counter-based ids ({@code wp_unique_id}, {@code wp_unique_prefixed_id}) live
 * on the {@link RenderScope}; this is {@code wp_unique_id_from_values}, which is a hash and needs no scope.
 */
public final class WpIds {

    private static final Logger LOG = Logger.getLogger(WpIds.class);
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final int HASH_LENGTH = 8;

    private WpIds() {}

    /**
     * {@code prefix} followed by the first 8 hex digits of the MD5 of {@link PhpJsonEncode#encode wp_json_encode(data)},
     * so that equal data gives the same id in every request. Empty data is a misuse WordPress reports (logged at
     * debug here) and still hashes {@code []}; data PHP cannot encode hashes the empty string, as WordPress does with
     * {@code false}.
     *
     * @param data an array or an object, as WordPress accepts only an array
     * @throws IllegalArgumentException when {@code data} is not a container
     */
    public static String fromValues(JsonNode data, String prefix) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(prefix, "prefix");
        if (!data.isContainerNode()) {
            throw new IllegalArgumentException("wp_unique_id_from_values takes an array, not " + data.getNodeType());
        }
        if (data.isEmpty()) {
            LOG.debugf("wp_unique_id_from_values: the data should not be empty (prefix \"%s\")", prefix);
        }
        String json = PhpJsonEncode.tryEncode(data).orElse("");
        return prefix + md5Prefix(json);
    }

    private static String md5Prefix(String text) {
        MessageDigest md5;
        try {
            md5 = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 is not available", e);
        }
        byte[] digest = md5.digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(HASH_LENGTH);
        for (int i = 0; out.length() < HASH_LENGTH; i++) {
            out.append(HEX[(digest[i] >> 4) & 0xF]).append(HEX[digest[i] & 0xF]);
        }
        return out.toString();
    }
}
