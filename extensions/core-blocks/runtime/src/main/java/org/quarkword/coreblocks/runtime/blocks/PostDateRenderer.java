package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.HumanTimeDiff;
import org.quarkword.lib.phpdate.StrToTime;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-date}, as WordPress's render callback writes it: {@code <div wrapper><time datetime="D">text</time>
 * </div>}.
 *
 * <ul>
 *   <li>The date {@code D} is the {@code datetime} attribute. When that is not set and the block has no
 *       {@code metadata.bindings.datetime} binding with both a {@code source} and {@code args}, the block reads the
 *       {@code core/post-data} source itself ({@link PostDataBinding}): the field {@code modified} when
 *       {@code displayType} is exactly {@code modified}, which also adds the class
 *       {@code wp-block-post-date__modified-date}, else {@code date}. A binding to {@code core/post-data} replaces the
 *       attribute with the source's value whenever the source gives one, {@code ""} included; a binding to any other
 *       source is not processed. Nothing is written when the date is empty as PHP reads it.
 *   <li>The text: for the {@code format} {@code human-diff}, {@code human_time_diff} of the date and now with
 *       {@code ago}, or {@code from now} for a later date; otherwise {@code wp_date} in the site's zone with the
 *       {@code format}, or the {@code date_format} option when the format is empty as PHP reads it. The date is read
 *       as {@code strtotime} reads ISO 8601 and MySQL date-times ({@link StrToTime}); a date it cannot read has no
 *       text, and reads as the Unix epoch under {@code human-diff}.
 *   <li>With a truthy {@code isLink} and a context {@code postId}, the time is wrapped in {@code <a href="P">}, with
 *       {@code P} the escaped permalink of the context post, or empty when the id names no post the viewer may read.
 *   <li>The wrapper's extra classes are the modified-date class, {@code has-text-align-<textAlign>} for the legacy
 *       attribute that the type no longer declares, and {@code has-link-color} when
 *       {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class PostDateRenderer implements BlockRenderer {

    static final String NAME = "core/post-date";

    /** The format that asks for the distance to now. */
    static final String HUMAN_DIFF = "human-diff";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final PostDataBinding postData;
    private final SiteContext site;
    private final QuarkWordClock clock;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostDateRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            LinkBuilder links,
            PostDataBinding postData,
            SiteContext site,
            QuarkWordClock clock) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.postData = Objects.requireNonNull(postData, "postData");
        this.site = Objects.requireNonNull(site, "site");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        JsonNode literal = attributes.get("datetime");
        JsonNode binding = path(attributes, "metadata", "bindings", "datetime");
        boolean bound = isSet(binding, "source") && isSet(binding, "args");
        boolean modifiedClass = false;
        String datetime;
        if (!isSet(literal) && !bound) {
            JsonNode displayType = attributes.get("displayType");
            modifiedClass = displayType != null
                    && displayType.isTextual()
                    && displayType.textValue().equals("modified");
            datetime =
                    postData.value(modifiedClass ? "modified" : "date", context).orElse("");
        } else {
            datetime = isSet(literal) ? PhpValues.phpString(literal) : "";
            JsonNode source = bound ? binding.get("source") : null;
            if (source != null && source.isTextual() && source.textValue().equals(PostDataBinding.SOURCE)) {
                Optional<String> value = postData.value(binding.get("args"), context);
                if (value.isPresent()) {
                    datetime = value.get();
                }
            }
        }
        if (datetime.isEmpty() || datetime.equals("0")) {
            return "";
        }

        String time = "<time datetime=\"" + Kses.escAttr(datetime) + "\">" + Kses.escAttr(text(attributes, datetime))
                + "</time>";
        if (PhpValues.truthy(attributes.get("isLink")) && PostReads.hasContextPostId(context)) {
            Optional<PostSnapshot> post = PostReads.contextPost(context, renders.scope());
            String href = post.map(p -> kses.escUrl(links.post(p))).orElse("");
            time = "<a href=\"" + href + "\">" + time + "</a>";
        }

        StringBuilder classes = new StringBuilder();
        if (modifiedClass) {
            classes.append("wp-block-post-date__modified-date");
        }
        JsonNode textAlign = attributes.get("textAlign");
        if (isSet(textAlign)) {
            separate(classes).append("has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            separate(classes).append("has-link-color");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        return "<div " + wrapper.attributes(extra) + ">" + time + "</div>";
    }

    /** The time's text for the date {@code datetime}. */
    private String text(ObjectNode attributes, String datetime) {
        OptionalLong timestamp = StrToTime.parse(datetime);
        JsonNode format = attributes.get("format");
        if (format != null && format.isTextual() && format.textValue().equals(HUMAN_DIFF)) {
            // PHP passes strtotime's false on, which reads as 0
            long when = timestamp.orElse(0);
            long now = clock.now().getEpochSecond();
            return HumanTimeDiff.between(when, now) + (when > now ? " from now" : " ago");
        }
        if (timestamp.isEmpty()) {
            return "";
        }
        String pattern = PhpValues.truthy(format)
                ? PhpValues.phpString(format)
                : site.options().string("date_format", "");
        return WpDates.wpDate(pattern, timestamp.getAsLong(), postData.zone(), DateLocale.enUs());
    }

    private static StringBuilder separate(StringBuilder classes) {
        return classes.isEmpty() ? classes : classes.append(' ');
    }

    /** PHP's {@code isset}: present and not null. */
    private static boolean isSet(JsonNode value) {
        return value != null && !value.isNull();
    }

    /** PHP's {@code isset($value[$key])} on a decoded JSON object (false on anything else). */
    private static boolean isSet(JsonNode value, String key) {
        return value != null && value.isObject() && isSet(value.get(key));
    }

    /** The value at {@code keys} through nested objects; null when one is missing or not an object. */
    private static JsonNode path(JsonNode value, String... keys) {
        JsonNode node = value;
        for (String key : keys) {
            if (node == null || !node.isObject()) {
                return null;
            }
            node = node.get(key);
        }
        return node;
    }
}
