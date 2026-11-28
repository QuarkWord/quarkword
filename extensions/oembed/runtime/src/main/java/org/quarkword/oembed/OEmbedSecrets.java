package org.quarkword.oembed;

import jakarta.enterprise.context.ApplicationScoped;
import java.security.SecureRandom;

/** The secrets the untrusted filter ties an embed's blockquote and iframe together with. */
@ApplicationScoped
public class OEmbedSecrets {

    private static final String CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    /** Created with the bean, not with the class: a generator in the image heap would repeat its seed. */
    private final SecureRandom random = new SecureRandom();

    /** A new secret: ten characters from {@code a-z}, {@code A-Z} and {@code 0-9}. */
    public String next() {
        StringBuilder secret = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            secret.append(CHARS.charAt(random.nextInt(CHARS.length())));
        }
        return secret.toString();
    }
}
