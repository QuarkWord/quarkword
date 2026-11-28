package org.quarkword.blocksrender.deployment;

import io.quarkus.arc.deployment.ExcludedTypeBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.Capabilities;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import java.util.List;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.GetExcerptFilter;
import org.quarkword.core.TitleFilter;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;

class BlocksRenderProcessor {

    static final String FEATURE = "quarkword-blocks-render";

    static final String MEDIA = "org.quarkword.media";

    /**
     * The beans typed on the media module, named here as texts so that this processor loads without that module;
     * the list grows with the media-backed render beans.
     */
    static final List<String> MEDIA_BEANS = List.of();

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    QuarkWordConfigKeysBuildItem configKeys() {
        return QuarkWordConfigKeysBuildItem.of("blocks-render", "quarkword.blocks-render", BlocksRenderConfig.class);
    }

    /** The classic theme's global settings and styles, read from the class path. */
    @BuildStep
    NativeImageResourceBuildItem classicGlobalSettings() {
        return new NativeImageResourceBuildItem("org/quarkword/blocksrender/classic-global-settings.json");
    }

    /**
     * The chain beans are looked up as {@code @All} lists and the render scope through the container, so none of
     * them may be removed as unused.
     */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                ContentFilter.class, TitleFilter.class, ExcerptFilter.class, GetExcerptFilter.class, RenderScope.class);
    }

    /** Without the media module, the beans typed on it are left out of the application. */
    @BuildStep
    void withoutMedia(Capabilities capabilities, BuildProducer<ExcludedTypeBuildItem> excluded) {
        if (!capabilities.isPresent(MEDIA)) {
            MEDIA_BEANS.forEach(type -> excluded.produce(new ExcludedTypeBuildItem(type)));
        }
    }
}
