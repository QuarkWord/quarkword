package org.quarkword.theme.deployment;

import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;

/** The build steps of the theme module. */
class ThemeQuteProcessor {

    static final String FEATURE = "quarkword-theme-qute";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }
}
