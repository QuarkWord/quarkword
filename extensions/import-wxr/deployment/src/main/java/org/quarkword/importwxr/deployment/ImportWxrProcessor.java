package org.quarkword.importwxr.deployment;

import io.quarkus.arc.deployment.ExcludedTypeBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.Capabilities;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import java.util.List;
import org.quarkword.core.deployment.spi.MigrationLocationBuildItem;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;
import org.quarkword.core.deployment.spi.SiteScopedTableBuildItem;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportJobs;
import org.quarkword.importwxr.runtime.ImportMap;
import org.quarkword.importwxr.runtime.ImportRun;
import org.quarkword.importwxr.runtime.ImportSpool;
import org.quarkword.importwxr.runtime.ImportSteps;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.importwxr.runtime.JpaWxrImports;

class ImportWxrProcessor {

    static final String FEATURE = "quarkword-import-wxr";

    /** The capabilities of the optional neighbours. */
    static final String MEDIA = "org.quarkword.media";

    static final String REST = "org.quarkword.rest-wp-v2";

    static final String FRONT = "org.quarkword.front";

    /**
     * The beans typed on the media module, named as texts so that this processor loads without that module: without
     * media, attachments are skipped and counted.
     */
    static final List<String> MEDIA_BEANS = List.of(
            "org.quarkword.importwxr.runtime.AttachmentStep", "org.quarkword.importwxr.runtime.AttachmentFetcher");

    /** The beans typed on the REST module: without it, there are no import routes. */
    static final List<String> REST_BEANS = List.of("org.quarkword.importwxr.runtime.rest.ImportRoutes");

    /** The beans typed on the front module: without it, the site URL comes from the site option. */
    static final List<String> FRONT_BEANS = List.of();

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                WxrImports.class,
                JpaWxrImports.class,
                ImportJobs.class,
                ImportMap.class,
                ImportRun.class,
                ImportSteps.class,
                ImportSpool.class,
                ImportWorker.class);
    }

    /** The beans of the optional neighbours are looked up at run time, where their module is present. */
    @BuildStep
    void unremovableWithOptionalModules(
            Capabilities capabilities, BuildProducer<UnremovableBeanBuildItem> unremovable) {
        if (capabilities.isPresent(MEDIA)) {
            unremovable.produce(UnremovableBeanBuildItem.beanClassNames(MEDIA_BEANS.toArray(String[]::new)));
        }
    }

    @BuildStep
    MigrationLocationBuildItem migrations() {
        return new MigrationLocationBuildItem("import", 8);
    }

    @BuildStep
    void siteScopedTables(BuildProducer<SiteScopedTableBuildItem> tables) {
        tables.produce(new SiteScopedTableBuildItem("qw_import_job"));
        tables.produce(new SiteScopedTableBuildItem("qw_import_map"));
    }

    @BuildStep
    QuarkWordConfigKeysBuildItem configKeys() {
        return QuarkWordConfigKeysBuildItem.of("import-wxr", "quarkword.import", ImportConfig.class);
    }

    @BuildStep
    void withoutOptionalModules(Capabilities capabilities, BuildProducer<ExcludedTypeBuildItem> excluded) {
        exclude(capabilities, MEDIA, MEDIA_BEANS, excluded);
        exclude(capabilities, REST, REST_BEANS, excluded);
        exclude(capabilities, FRONT, FRONT_BEANS, excluded);
    }

    private static void exclude(
            Capabilities capabilities,
            String capability,
            List<String> beans,
            BuildProducer<ExcludedTypeBuildItem> excluded) {
        if (!capabilities.isPresent(capability)) {
            beans.forEach(type -> excluded.produce(new ExcludedTypeBuildItem(type)));
        }
    }
}
