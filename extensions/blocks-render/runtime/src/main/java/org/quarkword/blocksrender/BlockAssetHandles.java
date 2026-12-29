package org.quarkword.blocksrender;

/**
 * WordPress's {@code generate_block_asset_handle} for a block type's first style: the handle WordPress adds a
 * registered block style's inline CSS to when that handle is registered (else the CSS goes to the shared block library
 * handle, {@code wp-block-library}).
 */
public final class BlockAssetHandles {

    private static final String CORE = "core/";

    private BlockAssetHandles() {}

    /**
     * The generated style handle of the block type {@code blockName}: {@code "core/x"} gives {@code "wp-block-x"}; any
     * other name gives the name with every {@code "/"} replaced by {@code "-"}, then {@code "-style"}
     * ({@code "qw/box"} gives {@code "qw-box-style"}). {@code null} is taken as the empty name.
     */
    public static String style(String blockName) {
        String name = blockName == null ? "" : blockName;
        if (name.startsWith(CORE)) {
            // WordPress replaces every "core/" of the name
            return name.replace(CORE, "wp-block-");
        }
        return name.replace('/', '-') + "-style";
    }
}
