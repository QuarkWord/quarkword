package org.quarkword.restwp.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * Block templates for the template routes' tests: the lists, items and lookups each test registers (the template
 * objects WordPress builds for QuarkWord's own test themes and rows, php run of the routes), answered as registered,
 * and every call recorded, so a test sees what the routes asked the view for. {@link Installed} gives the test themes
 * their names.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeBlockTemplatesView implements BlockTemplatesView {

    /** The lists by {@link #key(String, TemplateQuery)}. */
    static final Map<String, List<TemplateView>> LISTS = new ConcurrentHashMap<>();

    /** The items by type, {@code file} when only files are asked for, and id. */
    static final Map<String, TemplateView> ITEMS = new ConcurrentHashMap<>();

    /** The lookups by slug, {@code is_custom} and prefix. */
    static final Map<String, TemplateView> LOOKUPS = new ConcurrentHashMap<>();

    /** The revision objects by {@link #revisionKey(String, PostId, long)}. */
    static final Map<String, TemplateView> REVISIONS = new ConcurrentHashMap<>();

    /** Every call, in order. */
    static final List<String> CALLS = Collections.synchronizedList(new ArrayList<>());

    /** Forgets every registration and call. */
    static void reset() {
        LISTS.clear();
        ITEMS.clear();
        LOOKUPS.clear();
        REVISIONS.clear();
        CALLS.clear();
    }

    static String key(String type, TemplateQuery query) {
        return type + " wp_id="
                + query.wpId().map(id -> Long.toString(id.value())).orElse(query.storedOnly() ? "stored" : "-")
                + " area="
                + query.area().orElse("-") + " post_type=" + query.postType().orElse("-");
    }

    static String itemKey(String type, String id, boolean fileOnly) {
        return type + (fileOnly ? " file " : " ") + id;
    }

    static String lookupKey(String slug, boolean isCustom, Optional<String> prefix) {
        return slug + " is_custom=" + isCustom + " prefix=" + prefix.orElse("-");
    }

    static String revisionKey(String type, PostId parent, long revision) {
        return type + " " + parent.value() + " " + revision;
    }

    /** Registers {@code template} as the item of its type and id. */
    static void item(TemplateView template) {
        ITEMS.put(itemKey(template.type(), template.id(), false), template);
    }

    @Override
    public List<TemplateView> templates(String type, TemplateQuery query) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(query, "query");
        CALLS.add("templates " + key(type, query));
        return LISTS.getOrDefault(key(type, query), List.of());
    }

    @Override
    public Optional<TemplateView> template(String id, String type, boolean fileOnly) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        CALLS.add("template " + itemKey(type, id, fileOnly));
        return Optional.ofNullable(ITEMS.get(itemKey(type, id, fileOnly)));
    }

    @Override
    public Optional<TemplateView> lookup(String slug, boolean isCustom, Optional<String> templatePrefix) {
        Objects.requireNonNull(slug, "slug");
        Objects.requireNonNull(templatePrefix, "templatePrefix");
        CALLS.add("lookup " + lookupKey(slug, isCustom, templatePrefix));
        return Optional.ofNullable(LOOKUPS.get(lookupKey(slug, isCustom, templatePrefix)));
    }

    @Override
    public Optional<TemplateView> fromPost(PostId post, String type) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(type, "type");
        return Optional.empty();
    }

    /**
     * The registered object of the revision, when its fields are the ones registered with it: the call records the
     * revision's title, excerpt, content, author and time as the routes handed them over.
     */
    @Override
    public Optional<TemplateView> fromRevision(PostId parent, String type, TemplateRevision revision) {
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(revision, "revision");
        CALLS.add("fromRevision " + revisionKey(type, parent, revision.id()) + " title=" + revision.title()
                + " excerpt=" + revision.excerpt() + " content=" + revision.content() + " author="
                + revision.author().map(user -> Long.toString(user.value())).orElse("-") + " time="
                + revision.time());
        return Optional.ofNullable(REVISIONS.get(revisionKey(type, parent, revision.id())));
    }

    /** A theme file's template of {@code theme}. */
    static TemplateView file(
            String type,
            String theme,
            String slug,
            String content,
            String title,
            String description,
            boolean isCustom,
            Optional<String> area) {
        return new TemplateView(
                theme + "//" + slug,
                theme,
                content,
                slug,
                "theme",
                Optional.empty(),
                type,
                description,
                title,
                "publish",
                Optional.empty(),
                true,
                isCustom,
                Optional.empty(),
                area,
                Optional.empty(),
                Optional.empty(),
                List.of());
    }

    /** A stored template: its row's id, author, dates and terms as WordPress builds the object. */
    static TemplateView row(
            String type,
            String theme,
            String slug,
            String content,
            Optional<String> origin,
            String title,
            String description,
            String status,
            PostId post,
            boolean hasThemeFile,
            boolean isCustom,
            Optional<UserId> author,
            Optional<String> area,
            String modified,
            String date) {
        return new TemplateView(
                theme + "//" + slug,
                theme,
                content,
                slug,
                "custom",
                origin,
                type,
                description,
                title,
                status,
                Optional.of(post),
                hasThemeFile,
                isCustom,
                author,
                area,
                Optional.of(LocalDateTime.parse(modified)),
                Optional.of(LocalDateTime.parse(date)),
                List.of());
    }

    /**
     * The test themes with the names WordPress reads from their {@code style.css}: QuarkWord's own block theme
     * {@code qwrest} ("QW Rest"), its child {@code qwrestkid} ("QW Rest Kid") and a classic theme {@code quarkword};
     * each site's active one is its {@code stylesheet} option ({@code quarkword} when the option names none of them).
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class Installed implements Themes {

        private static final Map<String, ActiveTheme> ACTIVE = actives();

        @Inject
        SiteContext site;

        @Override
        public List<ThemeInfo> installed() {
            return ACTIVE.values().stream().map(ActiveTheme::theme).toList();
        }

        @Override
        public Optional<ThemeInfo> find(String stylesheet) {
            return Optional.ofNullable(ACTIVE.get(stylesheet)).map(ActiveTheme::theme);
        }

        @Override
        public ActiveTheme active() {
            try {
                if (!site.isResolved()) {
                    return ACTIVE.get("quarkword");
                }
                Optional<JsonNode> option = site.options().get("stylesheet");
                ActiveTheme named = option.isPresent() && option.get().isTextual()
                        ? ACTIVE.get(option.get().textValue())
                        : null;
                return named == null ? ACTIVE.get("quarkword") : named;
            } catch (ContextNotActiveException outside) {
                return ACTIVE.get("quarkword");
            }
        }

        private static Map<String, ActiveTheme> actives() {
            Map<String, ActiveTheme> actives = new LinkedHashMap<>();
            ThemeInfo parent = theme("qwrest", "qwrest", "QW Rest", true);
            actives.put("qwrest", active(parent, Optional.empty(), true));
            actives.put(
                    "qwrestkid", active(theme("qwrestkid", "qwrest", "QW Rest Kid", true), Optional.of(parent), true));
            actives.put(
                    "quarkword", active(theme("quarkword", "quarkword", "QuarkWord", false), Optional.empty(), false));
            return Collections.unmodifiableMap(actives);
        }

        private static ActiveTheme active(ThemeInfo theme, Optional<ThemeInfo> parent, boolean block) {
            ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
            if (block) {
                supports.blockThemeDefaults(true);
            }
            return new ActiveTheme(theme, parent, supports.build(), OptionalInt.empty());
        }

        private static ThemeInfo theme(String stylesheet, String template, String name, boolean block) {
            return new ThemeInfo(
                    stylesheet,
                    template,
                    Map.of("Name", name),
                    Map.of("Name", name),
                    JsonNodeFactory.instance.arrayNode(),
                    block,
                    block,
                    Optional.empty(),
                    Optional.empty());
        }
    }
}
