package org.quarkword.media.markup;

import jakarta.enterprise.context.RequestScoped;

/**
 * The per-request numbers of the audio and video players. Every player built during one request takes the next
 * number of its kind (the hidden ones built while generating a caption included), so every attachment of a response
 * shares them, as WordPress's counters live for one PHP request.
 */
@RequestScoped
public class PlayerCounters {

    private int audio;
    private int video;

    /** The next audio player's number, from 1. */
    public int nextAudio() {
        return ++audio;
    }

    /** The next video player's number, from 1. */
    public int nextVideo() {
        return ++video;
    }
}
