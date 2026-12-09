package org.quarkword.coreblocks.runtime;

import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.smallrye.config.ConfigMapping;

/**
 * Settings of the core blocks, under {@code quarkword.core-blocks}. There are none yet: the core block renderers add
 * theirs here. The block queries' item limit is the blocks module's {@code quarkword.blocks.max-query-items}.
 */
@ConfigMapping(prefix = "quarkword.core-blocks")
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
public interface CoreBlocksConfig {}
