package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.phpdate.WpTimezone;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's {@code core/post-data} block bindings source: one field of a post, for any bound block and for
 * {@code core/post-date}'s own fallback.
 *
 * <ul>
 *   <li>The field is the argument {@code field} when it is not empty as PHP reads it, else the legacy argument
 *       {@code key}. Arguments that are not a map, and a field that is not a text, name no field.
 *   <li>The post is the one {@link BindingPosts} resolves: the block's {@code id} attribute for
 *       {@code core/navigation-link} and {@code core/navigation-submenu}, else the context's {@code postId}. There is
 *       no value (WordPress's null) without an id, for a post the source may not read, and for any field but these:
 *   <li>{@code date} is the post date in PHP's {@code c} form ({@code 2026-03-04T05:06:07+01:00}): the stored GMT
 *       time shown in the zone the site has now, then read back as a local time of that zone as
 *       {@code get_the_date('c')} reads {@code post_date}. After a change of the site's zone QuarkWord keeps the
 *       time, where WordPress keeps the stored local wall time (the posts module's D3).
 *   <li>{@code modified} is the modification date in that form when its time is later than the date's, else
 *       {@code ""}; also {@code ""} when either date has no local form PHP reads (a local year beyond 9999).
 *   <li>{@code link} is the permalink through {@code esc_url}.
 * </ul>
 *
 * The dates are attribute-escaped. For an id that names no post, once the global post passed the checks,
 * {@code date} and {@code modified} are {@code ""} and {@code link} has no value.
 */
@ApplicationScoped
public class PostDataBinding implements BlockBindingSource {

    /** The source's name in {@code metadata.bindings}. */
    static final String SOURCE = "core/post-data";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final LinkBuilder links;
    private final SiteContext site;
    private final PostLookups lookups;
    private final PostPermissions permissions;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostDataBinding(
            BlockRenders renders,
            RenderChains chains,
            LinkBuilder links,
            SiteContext site,
            PostLookups lookups,
            PostPermissions permissions) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
        this.lookups = Objects.requireNonNull(lookups, "lookups");
        this.permissions = Objects.requireNonNull(permissions, "permissions");
    }

    @Override
    public String name() {
        return SOURCE;
    }

    @Override
    public String label() {
        return "Post Data";
    }

    @Override
    public List<String> usesContext() {
        return List.of("postId", "postType");
    }

    @Override
    public BindingValue value(BindingCall call) {
        Optional<String> field = field(call.args());
        if (field.isEmpty()) {
            return BindingValue.NONE;
        }
        return BindingValue.text(
                value(field.get(), BindingPosts.id(call, SOURCE)).orElse(null));
    }

    /**
     * The value of {@code field} ({@code date}, {@code modified} or {@code link}) for the post {@code context}'s
     * {@code postId} names, as {@code core/post-date} asks the source without a binding; empty for WordPress's null.
     */
    Optional<String> value(String field, BlockRenderContext context) {
        return value(field, context.blockContext().get("postId"));
    }

    private Optional<String> value(String field, JsonNode id) {
        if (!field.equals("date") && !field.equals("modified") && !field.equals("link")) {
            return Optional.empty();
        }
        BindingPosts.Resolved resolved = BindingPosts.resolve(id, renders.scope(), chains, lookups, permissions);
        if (resolved instanceof BindingPosts.Missing) {
            // get_the_date of a post that does not exist is false, and its permalink false
            return field.equals("link") ? Optional.empty() : Optional.of("");
        }
        if (!(resolved instanceof BindingPosts.Readable readable)) {
            return Optional.empty();
        }
        PostSnapshot post = readable.post();
        if (field.equals("link")) {
            return Optional.of(kses.escUrl(links.post(post)));
        }
        SiteZone zone = zone();
        String date = mysqlDate(post.localDate(zone.zone()));
        if (field.equals("date")) {
            return Optional.of(Kses.escAttr(iso(date, zone)));
        }
        String modified = mysqlDate(post.localModified(zone.zone()));
        OptionalLong modifiedAt = unix(modified, zone);
        OptionalLong dateAt = unix(date, zone);
        boolean later = modifiedAt.isPresent() && dateAt.isPresent() && modifiedAt.getAsLong() > dateAt.getAsLong();
        return Optional.of(later ? Kses.escAttr(iso(modified, zone)) : "");
    }

    /** The site's zone, from its {@code timezone_string} and {@code gmt_offset} as {@code wp_timezone()} reads them. */
    SiteZone zone() {
        return WpTimezone.resolve(
                site.options().string("timezone_string", ""), site.options().string("gmt_offset", ""));
    }

    /**
     * The field the arguments name: {@code field}, else the legacy {@code key}, each when not empty as PHP reads it.
     */
    private static Optional<String> field(ObjectNode args) {
        JsonNode field = args.get("field");
        if (!PhpValues.truthy(field)) {
            field = args.get("key");
            if (!PhpValues.truthy(field)) {
                return Optional.empty();
            }
        }
        return field.isTextual() ? Optional.of(field.textValue()) : Optional.empty();
    }

    /** WordPress's stored form of a local date-time: {@code Y-m-d H:i:s}. */
    static String mysqlDate(LocalDateTime local) {
        return String.format(
                "%04d-%02d-%02d %02d:%02d:%02d",
                local.getYear(),
                local.getMonthValue(),
                local.getDayOfMonth(),
                local.getHour(),
                local.getMinute(),
                local.getSecond());
    }

    private static String iso(String mysqlDate, SiteZone zone) {
        return WpDates.mysql2date("c", mysqlDate, true, zone, DateLocale.enUs()).orElse("");
    }

    /** {@code mysql2date('U')}: empty where PHP reads no date (a five-digit local year). */
    private static OptionalLong unix(String mysqlDate, SiteZone zone) {
        Optional<String> unix = WpDates.mysql2date("U", mysqlDate, true, zone, DateLocale.enUs());
        return unix.isPresent() ? OptionalLong.of(Long.parseLong(unix.get())) : OptionalLong.empty();
    }
}
