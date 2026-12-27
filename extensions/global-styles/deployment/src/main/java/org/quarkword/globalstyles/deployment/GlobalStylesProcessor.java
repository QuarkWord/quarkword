package org.quarkword.globalstyles.deployment;

import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.runtime.CoreThemeJson;
import org.quarkword.globalstyles.runtime.DefaultThemeSourceFiles;
import org.quarkword.globalstyles.runtime.GlobalStylesConfig;
import org.quarkword.globalstyles.runtime.GlobalStylesPostFilter;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolvedGlobalSettings;
import org.quarkword.globalstyles.runtime.ResolvedGlobalStylesData;
import org.quarkword.globalstyles.runtime.SeededPostReplacement;
import org.quarkword.globalstyles.runtime.StylesCacheObserver;
import org.quarkword.globalstyles.runtime.UserPostSeed;
import org.quarkword.globalstyles.runtime.UserStylesPosts;

class GlobalStylesProcessor {

    static final String FEATURE = "quarkword-global-styles";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    QuarkWordConfigKeysBuildItem configKeys() {
        return QuarkWordConfigKeysBuildItem.of("global-styles", "quarkword.global-styles", GlobalStylesConfig.class);
    }

    /** The beans the resolver looks up, whether or not an application injects them. */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                ThemeSourceFiles.class,
                GlobalStyles.class,
                DefaultThemeSourceFiles.class,
                CoreThemeJson.class,
                UserStylesPosts.class,
                UserPostSeed.class,
                SeededPostReplacement.class,
                GlobalStylesResolver.class,
                ResolvedGlobalSettings.class,
                ResolvedGlobalStylesData.class,
                StylesCacheObserver.class,
                GlobalStylesPostFilter.class);
    }

    /** The core theme.json, read at run time: a native image holds it when the core data is on the class path. */
    @BuildStep
    void nativeResources(BuildProducer<NativeImageResourceBuildItem> resources) {
        if (Thread.currentThread().getContextClassLoader().getResource(CoreThemeJson.RESOURCE) != null) {
            resources.produce(new NativeImageResourceBuildItem(CoreThemeJson.RESOURCE));
        }
    }
}
