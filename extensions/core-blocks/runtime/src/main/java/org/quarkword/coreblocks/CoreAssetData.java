package org.quarkword.coreblocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;

/**
 * WordPress's core block data, read from the class path: the WordPress core data jar
 * ({@code org.quarkword:quarkword-wp-core-assets}) in an application, the same data extracted from the pinned
 * WordPress release in tests. Without it the data is absent: {@link #present()} is false and every list is empty.
 */
public interface CoreAssetData {

    /** Whether the data is on the class path. */
    boolean present();

    /** The WordPress release the data comes from, such as {@code 7.1.3}. */
    String wordPressVersion();

    /** The names of the core block types ({@code core/paragraph}, ...) whose {@code block.json} the data holds. */
    List<String> blockNames();

    /** The {@code block.json} of the core block type {@code blockName}, as the release ships it; empty if unknown. */
    Optional<JsonNode> blockJson(String blockName);
}
