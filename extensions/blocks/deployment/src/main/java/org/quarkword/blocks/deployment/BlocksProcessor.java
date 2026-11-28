package org.quarkword.blocks.deployment;

import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import org.quarkword.blocks.BlockPatternCategoryProvider;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;

class BlocksProcessor {

    static final String FEATURE = "quarkword-blocks";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    /** The registries look their providers and renderers up at start-up, so none of them may be removed. */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                BlockTypeProvider.class,
                BlockRenderer.class,
                BlockPatternProvider.class,
                BlockPatternCategoryProvider.class);
    }

    /** The attributes block supports add, read by {@code BlockSupports} at run time. */
    @BuildStep
    NativeImageResourceBuildItem supportAttributes() {
        return new NativeImageResourceBuildItem("org/quarkword/blocks/block-support-attributes.json");
    }

    /**
     * The tables lib-wp-kses reads from its class path (WordPress's kses allow-lists and the HTML5 named character
     * references), registered here because this is the lowest extension that depends on the library.
     */
    @BuildStep
    void ksesTables(BuildProducer<NativeImageResourceBuildItem> resources) {
        resources.produce(new NativeImageResourceBuildItem("org/quarkword/lib/wpkses/wordpress-tables.txt"));
        resources.produce(new NativeImageResourceBuildItem("org/quarkword/lib/wpkses/html5-named-references.txt"));
    }

    @BuildStep
    QuarkWordConfigKeysBuildItem configKeys() {
        return QuarkWordConfigKeysBuildItem.of("blocks", "quarkword.blocks", BlocksConfig.class);
    }
}
