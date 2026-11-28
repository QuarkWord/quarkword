package org.quarkword.oembed.deployment;

import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;
import org.quarkword.oembed.OEmbedConfig;
import org.quarkword.oembed.OEmbedProviders;

class OEmbedProcessor {

    static final String FEATURE = "quarkword-oembed";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    QuarkWordConfigKeysBuildItem configKeys() {
        return QuarkWordConfigKeysBuildItem.of("oembed", "quarkword.oembed", OEmbedConfig.class);
    }

    /** The bundled snapshot of the oembed.com provider registry, read from the class path, and its licence. */
    @BuildStep
    void resources(BuildProducer<NativeImageResourceBuildItem> resources) {
        resources.produce(new NativeImageResourceBuildItem("org/quarkword/oembed/providers.json"));
        resources.produce(new NativeImageResourceBuildItem("org/quarkword/oembed/providers.LICENSE"));
    }

    /** The registry is built at start-up, so that a misconfiguration refuses the start, whoever injects it. */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(OEmbedProviders.class);
    }
}
