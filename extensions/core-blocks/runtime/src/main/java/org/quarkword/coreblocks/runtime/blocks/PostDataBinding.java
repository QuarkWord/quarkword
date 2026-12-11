package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.phpdate.WpTimezone;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's {@code core/post-data} block bindings source, as {@code core/post-date} reads it: one field of the post
 * the block context's {@code postId} names.
 *
 * <ul>
 *   <li>The field is the argument {@code field} when it is not empty as PHP reads it, else the legacy argument
 *       {@code key}. Arguments that are not an object name no field.
 *   <li>{@code date} is the post date in PHP's {@code c} form ({@code 2026-03-04T05:06:07+01:00}): the stored GMT
 *       time shown in the zone the site has now, then read back as a local time of that zone as
 *       {@code get_the_date('c')} reads {@code post_date}. After a change of the site's zone QuarkWord keeps the
 *       time, where WordPress keeps the stored local wall time (the posts module's D3).
 *   <li>{@code modified} is the modification date in that form when its time is later than the date's, else
 *       {@code ""}; also {@code ""} when either date has no local form PHP reads (a local year beyond 9999).
 *   <li>{@code link} is the permalink through {@code esc_url}.
 * </ul>
 *
 * The dates are attribute-escaped. There is no value (WordPress's null) without a context {@code postId}, for an id
 * that names no post the viewer may read (the source's own rule refuses a post that is not publicly viewable and that
 * the viewer may not read), for a post whose password the request has not given, and for any other field.
 */
@ApplicationScoped
public class PostDataBinding {

    /** The source's name in {@code metadata.bindings}. */
    static final String SOURCE = "core/post-data";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final LinkBuilder links;
    private final SiteContext site;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostDataBinding(BlockRenders renders, RenderChains chains, LinkBuilder links, SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
    }

    /** The value of the binding arguments {@code args} for {@code context}'s post; empty for WordPress's null. */
    public Optional<String> value(JsonNode args, BlockRenderContext context) {
        return field(args).flatMap(field -> value(field, context));
    }

    /** The value of {@code field} ({@code date}, {@code modified} or {@code link}) for {@code context}'s post. */
    Optional<String> value(String field, BlockRenderContext context) {
        if (!field.equals("date") && !field.equals("modified") && !field.equals("link")) {
            return Optional.empty();
        }
        Optional<PostSnapshot> read = PostReads.contextPost(context, renders.scope());
        if (read.isEmpty() || chains.passwordRequired(read.get())) {
            return Optional.empty();
        }
        PostSnapshot post = read.get();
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

    /** The field the arguments name: {@code field}, else the legacy {@code key}, each when not empty as PHP reads it. */
    private static Optional<String> field(JsonNode args) {
        if (args == null || !args.isObject()) {
            return Optional.empty();
        }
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
