package org.quarkword.coreblocks.deployment;

import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.coreblocks.PlaylistTemplates;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.coreblocks.runtime.ClasspathCoreAssetData;
import org.quarkword.coreblocks.runtime.CoreBlockTypes;
import org.quarkword.coreblocks.runtime.CoreBlocksConfig;
import org.quarkword.coreblocks.runtime.CorePatternCategories;
import org.quarkword.coreblocks.runtime.CorePatternSource;
import org.quarkword.coreblocks.runtime.CoreStyleRegistry;
import org.quarkword.coreblocks.runtime.blocks.AccordionItemRenderer;
import org.quarkword.coreblocks.runtime.blocks.AccordionRenderer;
import org.quarkword.coreblocks.runtime.blocks.ArchivesRenderer;
import org.quarkword.coreblocks.runtime.blocks.AvatarMarkup;
import org.quarkword.coreblocks.runtime.blocks.AvatarRenderer;
import org.quarkword.coreblocks.runtime.blocks.BlockQueries;
import org.quarkword.coreblocks.runtime.blocks.BreadcrumbItems;
import org.quarkword.coreblocks.runtime.blocks.BreadcrumbsRenderer;
import org.quarkword.coreblocks.runtime.blocks.ButtonRenderer;
import org.quarkword.coreblocks.runtime.blocks.CalendarRenderer;
import org.quarkword.coreblocks.runtime.blocks.CategoriesRenderer;
import org.quarkword.coreblocks.runtime.blocks.CommentBlocksRenderer;
import org.quarkword.coreblocks.runtime.blocks.CommentsPaginationRenderer;
import org.quarkword.coreblocks.runtime.blocks.CoverEmbed;
import org.quarkword.coreblocks.runtime.blocks.CoverRenderer;
import org.quarkword.coreblocks.runtime.blocks.DetailsFilter;
import org.quarkword.coreblocks.runtime.blocks.FileRenderer;
import org.quarkword.coreblocks.runtime.blocks.FootnotesRenderer;
import org.quarkword.coreblocks.runtime.blocks.GalleryContextFilter;
import org.quarkword.coreblocks.runtime.blocks.GalleryDataFilter;
import org.quarkword.coreblocks.runtime.blocks.GalleryRenderer;
import org.quarkword.coreblocks.runtime.blocks.HeadingRenderer;
import org.quarkword.coreblocks.runtime.blocks.HomeLinkRenderer;
import org.quarkword.coreblocks.runtime.blocks.IconRenderer;
import org.quarkword.coreblocks.runtime.blocks.ImageLightboxFilter;
import org.quarkword.coreblocks.runtime.blocks.ImageRenderer;
import org.quarkword.coreblocks.runtime.blocks.LatestCommentsRenderer;
import org.quarkword.coreblocks.runtime.blocks.LatestPostsCategoriesFilter;
import org.quarkword.coreblocks.runtime.blocks.LatestPostsRenderer;
import org.quarkword.coreblocks.runtime.blocks.ListRenderer;
import org.quarkword.coreblocks.runtime.blocks.LoginoutRenderer;
import org.quarkword.coreblocks.runtime.blocks.MediaTextRenderer;
import org.quarkword.coreblocks.runtime.blocks.NavigationContainerFilter;
import org.quarkword.coreblocks.runtime.blocks.NavigationLinkRenderer;
import org.quarkword.coreblocks.runtime.blocks.NavigationOverlayCloseRenderer;
import org.quarkword.coreblocks.runtime.blocks.NavigationRenderer;
import org.quarkword.coreblocks.runtime.blocks.NavigationSubmenuRenderer;
import org.quarkword.coreblocks.runtime.blocks.NavigationTypographyFilter;
import org.quarkword.coreblocks.runtime.blocks.PageListRenderer;
import org.quarkword.coreblocks.runtime.blocks.PatternOverridesBinding;
import org.quarkword.coreblocks.runtime.blocks.PatternRenderer;
import org.quarkword.coreblocks.runtime.blocks.PlaylistRenderer;
import org.quarkword.coreblocks.runtime.blocks.PlaylistShortcode;
import org.quarkword.coreblocks.runtime.blocks.PlaylistTrackRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostAuthorBiographyRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostAuthorNameRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostAuthorRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostAuthors;
import org.quarkword.coreblocks.runtime.blocks.PostCommentsCountRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostCommentsFilter;
import org.quarkword.coreblocks.runtime.blocks.PostContentRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostDataBinding;
import org.quarkword.coreblocks.runtime.blocks.PostDateRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostExcerptRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostFeaturedImageRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostMetaBinding;
import org.quarkword.coreblocks.runtime.blocks.PostNavigationLinkRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostTemplateRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostTermsRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostTimeToReadRenderer;
import org.quarkword.coreblocks.runtime.blocks.PostTitleRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueriedProperties;
import org.quarkword.coreblocks.runtime.blocks.QueryEnhancedPagination;
import org.quarkword.coreblocks.runtime.blocks.QueryNoResultsRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryPaginationNextRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryPaginationNumbersRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryPaginationPreviousRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryPaginationRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryStyleFilter;
import org.quarkword.coreblocks.runtime.blocks.QueryTitleRenderer;
import org.quarkword.coreblocks.runtime.blocks.QueryTotalRenderer;
import org.quarkword.coreblocks.runtime.blocks.ReadMoreRenderer;
import org.quarkword.coreblocks.runtime.blocks.RssRenderer;
import org.quarkword.coreblocks.runtime.blocks.SearchRenderer;
import org.quarkword.coreblocks.runtime.blocks.ShortcodeBlockRenderer;
import org.quarkword.coreblocks.runtime.blocks.SiteLogoRenderer;
import org.quarkword.coreblocks.runtime.blocks.SiteTaglineRenderer;
import org.quarkword.coreblocks.runtime.blocks.SiteTitleRenderer;
import org.quarkword.coreblocks.runtime.blocks.SocialLinkRenderer;
import org.quarkword.coreblocks.runtime.blocks.SyncedPatternRenderer;
import org.quarkword.coreblocks.runtime.blocks.TabListRenderer;
import org.quarkword.coreblocks.runtime.blocks.TabPanelRenderer;
import org.quarkword.coreblocks.runtime.blocks.TabsContextFilter;
import org.quarkword.coreblocks.runtime.blocks.TabsRenderer;
import org.quarkword.coreblocks.runtime.blocks.TagCloudRenderer;
import org.quarkword.coreblocks.runtime.blocks.TemplatePartRenderer;
import org.quarkword.coreblocks.runtime.blocks.TermCountRenderer;
import org.quarkword.coreblocks.runtime.blocks.TermDataBinding;
import org.quarkword.coreblocks.runtime.blocks.TermDescriptionRenderer;
import org.quarkword.coreblocks.runtime.blocks.TermNameRenderer;
import org.quarkword.coreblocks.runtime.blocks.TermTemplateRenderer;
import org.quarkword.coreblocks.runtime.blocks.VideoRenderer;

class CoreBlocksProcessor {

    static final String FEATURE = "quarkword-core-blocks";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    /**
     * The block type registry and the render scope look the provider and the style registry up at start-up, the
     * pipeline looks the core renderers and block filters up, the renderers use the data beans, and the pattern
     * registries look the core pattern source and the core categories up, so none of them may be removed. The post
     * thumbnails moved to blocks-render, whose processor keeps them.
     */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                CoreBlockTypes.class,
                CoreStyleRegistry.class,
                ClasspathCoreAssetData.class,
                CorePatternSource.class,
                CorePatternCategories.class,
                CoreAssetData.class,
                CoreIcons.class,
                SocialServices.class,
                PlaylistTemplates.class,
                BlockQueries.class,
                HeadingRenderer.class,
                ListRenderer.class,
                DetailsFilter.class,
                ShortcodeBlockRenderer.class,
                ButtonRenderer.class,
                FileRenderer.class,
                VideoRenderer.class,
                IconRenderer.class,
                ImageRenderer.class,
                ImageLightboxFilter.class,
                GalleryRenderer.class,
                GalleryDataFilter.class,
                GalleryContextFilter.class,
                CoverRenderer.class,
                CoverEmbed.class,
                MediaTextRenderer.class,
                AccordionRenderer.class,
                AccordionItemRenderer.class,
                TabsContextFilter.class,
                TabsRenderer.class,
                TabListRenderer.class,
                TabPanelRenderer.class,
                FootnotesRenderer.class,
                PlaylistShortcode.class,
                PostTitleRenderer.class,
                ReadMoreRenderer.class,
                PostContentRenderer.class,
                PostExcerptRenderer.class,
                PostDateRenderer.class,
                PostDataBinding.class,
                PostMetaBinding.class,
                PatternOverridesBinding.class,
                AvatarRenderer.class,
                AvatarMarkup.class,
                PostAuthors.class,
                PostAuthorRenderer.class,
                PostAuthorNameRenderer.class,
                PostAuthorBiographyRenderer.class,
                PostFeaturedImageRenderer.class,
                PostTermsRenderer.class,
                PostNavigationLinkRenderer.class,
                PostTimeToReadRenderer.class,
                BreadcrumbsRenderer.class,
                BreadcrumbItems.class,
                PostTemplateRenderer.class,
                QueryRenderer.class,
                QueryStyleFilter.class,
                QueryEnhancedPagination.class,
                QueryEnhancedPagination.Closing.class,
                QueryPaginationRenderer.class,
                QueryPaginationNextRenderer.class,
                QueryPaginationPreviousRenderer.class,
                QueryPaginationNumbersRenderer.class,
                QueryNoResultsRenderer.class,
                QueryTotalRenderer.class,
                QueryTitleRenderer.class,
                TermTemplateRenderer.class,
                TermDataBinding.class,
                TermNameRenderer.class,
                TermCountRenderer.class,
                TermDescriptionRenderer.class,
                LatestPostsRenderer.class,
                LatestPostsCategoriesFilter.class,
                ArchivesRenderer.class,
                CategoriesRenderer.class,
                TagCloudRenderer.class,
                CalendarRenderer.class,
                SiteTitleRenderer.class,
                SiteTaglineRenderer.class,
                SiteLogoRenderer.class,
                LoginoutRenderer.class,
                SyncedPatternRenderer.class,
                PatternRenderer.class,
                TemplatePartRenderer.class,
                NavigationLinkRenderer.class,
                NavigationSubmenuRenderer.class,
                PageListRenderer.class,
                HomeLinkRenderer.class,
                NavigationOverlayCloseRenderer.class,
                NavigationRenderer.class,
                NavigationTypographyFilter.class,
                NavigationContainerFilter.class,
                SearchRenderer.class,
                SocialLinkRenderer.class,
                PlaylistRenderer.class,
                PlaylistTrackRenderer.class,
                CommentBlocksRenderer.Comments.class,
                CommentBlocksRenderer.CommentTemplate.class,
                CommentBlocksRenderer.CommentsTitle.class,
                CommentBlocksRenderer.CommentsPaginationPrevious.class,
                CommentBlocksRenderer.CommentsPaginationNext.class,
                CommentBlocksRenderer.CommentsPaginationNumbers.class,
                CommentBlocksRenderer.CommentAuthorName.class,
                CommentBlocksRenderer.CommentContent.class,
                CommentBlocksRenderer.CommentDate.class,
                CommentBlocksRenderer.CommentEditLink.class,
                CommentBlocksRenderer.CommentReplyLink.class,
                CommentBlocksRenderer.PostCommentsForm.class,
                CommentBlocksRenderer.PostCommentsLink.class,
                CommentsPaginationRenderer.class,
                PostCommentsCountRenderer.class,
                PostCommentsFilter.class,
                LatestCommentsRenderer.class,
                RssRenderer.class,
                QueriedProperties.class);
    }

    /**
     * Every file of the WordPress core data on the application's class path, and its index, read at run time: a
     * native image holds them. Without the data there is nothing to hold.
     */
    @BuildStep
    void nativeResources(BuildProducer<NativeImageResourceBuildItem> resources) {
        List<String> paths = dataResources(Thread.currentThread().getContextClassLoader());
        if (!paths.isEmpty()) {
            resources.produce(new NativeImageResourceBuildItem(paths));
        }
    }

    /** The class-path resources of the WordPress core data {@code loader} sees: the index, then every file it lists. */
    static List<String> dataResources(ClassLoader loader) {
        List<String> files = ClasspathCoreAssetData.indexedPaths(loader);
        if (files.isEmpty()) {
            return List.of();
        }
        List<String> resources = new ArrayList<>(files.size() + 1);
        resources.add(ClasspathCoreAssetData.ROOT + ClasspathCoreAssetData.INDEX);
        for (String file : files) {
            resources.add(ClasspathCoreAssetData.ROOT + file);
        }
        return List.copyOf(resources);
    }

    @BuildStep
    QuarkWordConfigKeysBuildItem configKeys() {
        return QuarkWordConfigKeysBuildItem.of("core-blocks", "quarkword.core-blocks", CoreBlocksConfig.class);
    }
}
