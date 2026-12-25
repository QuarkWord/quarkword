package org.quarkword.lib.wpthemejson;

import java.util.Objects;

/** WordPress's four origins of theme.json data, in merge order. */
public enum Origin {
    DEFAULT("default"),
    BLOCKS("blocks"),
    THEME("theme"),
    CUSTOM("custom");

    private final String key;

    Origin(String key) {
        this.key = key;
    }

    /** The origin's name as WordPress writes it. */
    public String key() {
        return key;
    }

    /** A name as the constructor reads it: one of the four keys, anything else is {@link #THEME}. */
    public static Origin of(String name) {
        Objects.requireNonNull(name, "name");
        for (Origin origin : values()) {
            if (origin.key.equals(name)) {
                return origin;
            }
        }
        return THEME;
    }
}
