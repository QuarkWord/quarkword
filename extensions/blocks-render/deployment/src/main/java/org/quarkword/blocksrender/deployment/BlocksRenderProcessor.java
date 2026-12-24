package org.quarkword.blocksrender.deployment;

import io.quarkus.arc.deployment.ExcludedTypeBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.Capabilities;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import java.util.List;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.CustomLogo;
import org.quarkword.blocksrender.HeaderImage;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.PostThumbnails;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.blocksrender.runtime.ScopePostThumbnails;
import org.quarkword.blocksrender.runtime.SiteCustomLogo;
import org.quarkword.blocksrender.runtime.SiteHeaderImage;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.GetExcerptFilter;
import org.quarkword.core.RenderedAssets;
import org.quarkword.core.TermDescriptionFilter;
import org.quarkword.core.TitleFilter;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;

class BlocksRenderProcessor {

    static final String FEATURE = "quarkword-blocks-render";

    static final String MEDIA = "org.quarkword.media";

    /**
     * The beans typed on the media module, named here as texts so that this processor loads without that module;
     * the list grows with the media-backed render beans.
     */
    static final List<String> MEDIA_BEANS = List.of(
            "org.quarkword.blocksrender.runtime.MediaRenderMedia",
            "org.quarkword.blocksrender.runtime.AudioShortcode",
            "org.quarkword.blocksrender.runtime.VideoShortcode",
            "org.quarkword.blocksrender.runtime.ScopeContentPlayers");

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
     * The chain beans, the block filter beans and the shortcode providers are looked up as {@code @All} lists, the
     * render scope through the container, the block rendering by the callers of the blocks SPI, the render API, chains,
     * main-query view and template part files by renderers in other modules, the block bindings sources as an
     * {@code @All} list too, and the template tags (post thumbnails, custom logo, header image) by the core renderers
     * and the theme module, so none of them may be removed as unused.
     */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                ContentFilter.class,
                TitleFilter.class,
                ExcerptFilter.class,
                GetExcerptFilter.class,
                TermDescriptionFilter.class,
                RenderScope.class,
                BlockPreRender.class,
                BlockDataFilter.class,
                BlockContextFilter.class,
                BlockOutputFilter.class,
                BlockBindingSource.class,
                BlockRendering.class,
                BlockRenders.class,
                RenderChains.class,
                MainQueryView.class,
                ShortcodeProvider.class,
                WrapperSupport.class,
                RenderedAssets.class,
                StyleRegistry.class,
                TemplatePartFiles.class,
                PostThumbnails.class,
                ScopePostThumbnails.class,
                CustomLogo.class,
                SiteCustomLogo.class,
                HeaderImage.class,
                SiteHeaderImage.class);
    }

    /** Without the media module, the beans typed on it are left out of the application. */
    @BuildStep
    void withoutMedia(Capabilities capabilities, BuildProducer<ExcludedTypeBuildItem> excluded) {
        if (!capabilities.isPresent(MEDIA)) {
            MEDIA_BEANS.forEach(type -> excluded.produce(new ExcludedTypeBuildItem(type)));
        }
    }
}
