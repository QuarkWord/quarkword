package org.quarkword.theme;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.QueriedObject;
import org.quarkword.posts.PageTemplates;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * WordPress's template ladder for a front-end request: the getters its template loader consults, in order, each with
 * the template names it looks for. It reads the request and the current site's options only; which theme answers is
 * resolution's concern.
 *
 * <p>One rung per true conditional, in WordPress's order: {@code 404}, {@code search}, {@code frontpage},
 * {@code home}, {@code privacypolicy}, the post type archive ({@code archive}, only for a type with an archive),
 * {@code taxonomy}, {@code attachment}, {@code single}, {@code page}, {@code singular}, {@code category}, {@code tag},
 * {@code author}, {@code date} and {@code archive}; then {@code index}. A post type archive therefore lists
 * {@code archive} twice. Embeds have no rung: the front module answers them before any template.
 *
 * <p>The lists are WordPress's:
 * <ul>
 *   <li>{@code home.php, index.php} for the home page (the posts page included, whose page template is never read);
 *       {@code front-page.php}, {@code privacy-policy.php}, {@code search.php}, {@code 404.php}, {@code singular.php},
 *       {@code date.php} and {@code index.php} alone for theirs;
 *   <li>a page: its page template, then {@code page-{decoded name}.php} when URL-decoding the name changes it and the
 *       decoded form passes {@code validate_file}, {@code page-{name}.php}, {@code page-{id}.php} and
 *       {@code page.php}. The name is the main query's {@code pagename} (a child page's last segment), else the
 *       page's slug; a name that PHP reads as false ({@code ""}, {@code "0"}) adds no name entries;
 *   <li>a single post of any type: its page template, then {@code single-{type}-{decoded slug}.php} when decoding
 *       changes the slug (no file check), {@code single-{type}-{slug}.php} (an empty slug included),
 *       {@code single-{type}.php} and {@code single.php};
 *   <li>an attachment: its MIME type split at each {@code /}, then {@code {type}-{subtype}.php} and
 *       {@code {subtype}.php} when the second part is not empty as PHP reads it, {@code {type}.php} and
 *       {@code attachment.php};
 *   <li>a category, tag or taxonomy term: {@code {prefix}-{decoded slug}.php} when decoding changes the slug,
 *       {@code {prefix}-{slug}.php} and {@code {prefix}-{term id}.php} (none of these when the slug reads as false),
 *       then {@code category.php} or {@code tag.php}; a taxonomy term then lists {@code taxonomy-{taxonomy}.php}
 *       (also not when the slug reads as false) and {@code taxonomy.php};
 *   <li>an author: {@code author-{nicename}.php}, {@code author-{id}.php}, {@code author.php};
 *   <li>an archive: {@code archive-{post type}.php} when the main query names one post type, then
 *       {@code archive.php}.
 * </ul>
 *
 * <p>The page template is {@code _wp_page_template} as WordPress reads it: none when it is absent, {@code ""},
 * {@code default} or {@code "0"}, or when {@code validate_file} refuses it; else it is listed as stored. Decoding is
 * PHP's {@code urldecode} ({@code +} is a space, a broken escape stays); a decoded byte that is not UTF-8 is kept as an
 * unpaired surrogate ({@code U+DC80} to {@code U+DCFF}), so the entry names no file; the stored-template lookup
 * strips the byte as WordPress does.
 *
 * <p>Nothing is kept between calls, and no request makes it throw.
 */
@ApplicationScoped
public class TemplateHierarchy {

    @Inject
    SiteContext site;

    @Inject
    PostTypes postTypes;

    @Inject
    RenderMedia media;

    @Inject
    Taxonomies taxonomies;

    /**
     * The rungs WordPress's template loader consults for {@code request}, in order, ending with {@code index}. A rung's
     * names may match nothing; resolution decides.
     */
    public List<TemplateRung> ladder(FrontRequest request) {
        List<TemplateRung> ladder = new ArrayList<>();
        if (request == null) {
            ladder.add(rung("index", "index.php"));
            return ladder;
        }
        FrontFlags flags = request.flags();
        Optional<QueriedObject> queried = request.queriedObject();
        SiteOptions options = site.options();
        if (flags.is404()) {
            ladder.add(rung("404", "404.php"));
        }
        if (flags.search()) {
            ladder.add(rung("search", "search.php"));
        }
        if (flags.isFrontPage(options, queried)) {
            ladder.add(rung("frontpage", "front-page.php"));
        }
        if (flags.home()) {
            ladder.add(rung("home", "home.php", "index.php"));
        }
        if (flags.isPrivacyPolicy(options, queried)) {
            ladder.add(rung("privacypolicy", "privacy-policy.php"));
        }
        if (flags.postTypeArchive() && hasArchive(request)) {
            ladder.add(archive(request));
        }
        if (flags.tax()) {
            ladder.add(taxonomy(queried));
        }
        if (flags.attachment()) {
            ladder.add(attachment(queried));
        }
        if (flags.single()) {
            ladder.add(single(queried));
        }
        if (flags.page()) {
            ladder.add(page(request, queried));
        }
        if (flags.singular()) {
            ladder.add(rung("singular", "singular.php"));
        }
        if (flags.category()) {
            ladder.add(term("category", queried));
        }
        if (flags.tag()) {
            ladder.add(term("tag", queried));
        }
        if (flags.author()) {
            ladder.add(author(queried));
        }
        if (flags.date()) {
            ladder.add(rung("date", "date.php"));
        }
        if (flags.archive()) {
            ladder.add(archive(request));
        }
        ladder.add(rung("index", "index.php"));
        return ladder;
    }

    /**
     * WordPress's {@code get_template_hierarchy(slug, isCustom, templatePrefix)}: the template slugs a lookup of
     * {@code slug} resolves, most specific first, ending with {@code index}, with the registered post types and
     * taxonomies in their registration order. See {@link #forSlug(String, boolean, Optional, List, List)}.
     */
    public List<String> forSlug(String slug, boolean isCustom, Optional<String> templatePrefix) {
        List<String> types = new ArrayList<>();
        for (PostTypeDefinition type : postTypes.all()) {
            types.add(type.key());
        }
        List<String> names = new ArrayList<>();
        for (TaxonomyDefinition taxonomy : taxonomies.all()) {
            names.add(taxonomy.key());
        }
        return forSlug(slug, isCustom, templatePrefix, types, names);
    }

    /**
     * WordPress's {@code get_template_hierarchy} over the given post types and taxonomies, in their order:
     * <ul>
     *   <li>{@code index} alone for {@code index}; {@code page, singular, index} for a custom template whatever the
     *       slug; {@code front-page, home, index} for {@code front-page};
     *   <li>otherwise the slug, then, with a prefix that PHP reads as true (neither empty nor {@code 0}), the prefix
     *       unless it is the slug or its own first segment (the text before its first {@code -}), and that segment
     *       unless it is the slug;
     *   <li>without such a prefix: for {@code author-}, {@code category-}, {@code archive-}, {@code tag-} and
     *       {@code page-} slugs with more after the hyphen, that word; for {@code single-} and {@code taxonomy-} slugs
     *       with more after the hyphen, the first post type (taxonomy) the rest starts with: the word alone when the
     *       rest is that name, else {@code single-{type}} and {@code single} when the rest is longer than the name
     *       and a hyphen (a rest of the name and one more character tries the next name);
     *   <li>then {@code archive} for slugs starting with {@code author}, {@code taxonomy}, {@code category} or
     *       {@code tag} and for {@code date}; {@code single} for {@code attachment}; {@code singular} for slugs
     *       starting with {@code single} or {@code page} and for {@code attachment}; and {@code index}.
     * </ul>
     * Names repeat as WordPress repeats them ({@code x} with the prefix {@code index} gives
     * {@code x, index, index}). Case counts. A null slug or prefix reads as absent.
     */
    public static List<String> forSlug(
            String slug,
            boolean isCustom,
            Optional<String> templatePrefix,
            List<String> postTypes,
            List<String> taxonomies) {
        String name = slug == null ? "" : slug;
        if (name.equals("index")) {
            return List.of("index");
        }
        if (isCustom) {
            return List.of("page", "singular", "index");
        }
        if (name.equals("front-page")) {
            return List.of("front-page", "home", "index");
        }
        List<String> hierarchy = new ArrayList<>();
        hierarchy.add(name);
        String prefix = templatePrefix == null ? "" : templatePrefix.orElse("");
        if (truthy(prefix)) {
            int hyphen = prefix.indexOf('-');
            String type = hyphen < 0 ? prefix : prefix.substring(0, hyphen);
            if (!prefix.equals(name) && !prefix.equals(type)) {
                hierarchy.add(prefix);
            }
            if (!name.equals(type)) {
                hierarchy.add(type);
            }
        } else {
            Optional<String[]> match = wordMatch(name, List.of("author", "category", "archive", "tag", "page"));
            if (match.isPresent()) {
                hierarchy.add(match.get()[0]);
            } else {
                wordMatch(name, List.of("taxonomy", "single")).ifPresent(found -> {
                    String type = found[0];
                    String rest = found[1];
                    for (String item : type.equals("single") ? postTypes : taxonomies) {
                        if (!rest.startsWith(item)) {
                            continue;
                        }
                        if (rest.equals(item)) {
                            hierarchy.add(type);
                            break;
                        }
                        if (rest.length() > item.length() + 1) {
                            hierarchy.add(type + "-" + item);
                            hierarchy.add(type);
                            break;
                        }
                    }
                });
            }
        }
        if (name.startsWith("author")
                || name.startsWith("taxonomy")
                || name.startsWith("category")
                || name.startsWith("tag")
                || name.equals("date")) {
            hierarchy.add("archive");
        }
        if (name.equals("attachment")) {
            hierarchy.add("single");
        }
        if (name.startsWith("single") || name.startsWith("page") || name.equals("attachment")) {
            hierarchy.add("singular");
        }
        hierarchy.add("index");
        return hierarchy;
    }

    /**
     * The first of {@code words} the slug starts with, followed by a hyphen and at least one more character on the
     * line (a final line feed is not part of the rest): the word and the rest.
     */
    private static Optional<String[]> wordMatch(String slug, List<String> words) {
        for (String word : words) {
            if (!slug.startsWith(word + "-")) {
                continue;
            }
            String rest = slug.substring(word.length() + 1);
            if (rest.endsWith("\n")) {
                rest = rest.substring(0, rest.length() - 1);
            }
            if (!rest.isEmpty() && rest.indexOf('\n') < 0) {
                return Optional.of(new String[] {word, rest});
            }
        }
        return Optional.empty();
    }

    private static TemplateRung rung(String type, String... names) {
        return new TemplateRung(type, List.of(names));
    }

    /** Whether the main query's post type is registered with an archive. */
    private boolean hasArchive(FrontRequest request) {
        String type = request.queryVars().get("post_type").orElse("");
        return !type.isEmpty()
                && postTypes.find(type).map(PostTypeDefinition::hasArchive).orElse(false);
    }

    private static TemplateRung archive(FrontRequest request) {
        List<String> names = new ArrayList<>();
        String type = request.queryVars().get("post_type").orElse("");
        if (!type.isEmpty()) {
            names.add("archive-" + type + ".php");
        }
        names.add("archive.php");
        return new TemplateRung("archive", names);
    }

    private static TemplateRung taxonomy(Optional<QueriedObject> queried) {
        List<String> names = new ArrayList<>();
        if (queried.orElse(null) instanceof QueriedObject.Term found) {
            TermSnapshot term = found.term();
            String prefix = "taxonomy-" + term.taxonomy();
            names.addAll(termNames(prefix, term));
            if (truthy(term.slug())) {
                names.add(prefix + ".php");
            }
        }
        names.add("taxonomy.php");
        return new TemplateRung("taxonomy", names);
    }

    private static TemplateRung term(String prefix, Optional<QueriedObject> queried) {
        List<String> names = new ArrayList<>();
        if (queried.orElse(null) instanceof QueriedObject.Term found) {
            names.addAll(termNames(prefix, found.term()));
        }
        names.add(prefix + ".php");
        return new TemplateRung(prefix, names);
    }

    /** The decoded slug, the slug and the id entries of a term; none when its slug reads as false. */
    private static List<String> termNames(String prefix, TermSnapshot term) {
        List<String> names = new ArrayList<>();
        String slug = term.slug();
        if (!truthy(slug)) {
            return names;
        }
        String decoded = urlDecode(slug);
        if (!decoded.equals(slug)) {
            names.add(prefix + "-" + decoded + ".php");
        }
        names.add(prefix + "-" + slug + ".php");
        names.add(prefix + "-" + term.id().value() + ".php");
        return names;
    }

    private TemplateRung attachment(Optional<QueriedObject> queried) {
        List<String> names = new ArrayList<>();
        if (queried.orElse(null) instanceof QueriedObject.Post found) {
            String mime = media.attachment(found.post().id().value())
                    .map(AttachmentView::mimeType)
                    .orElse("");
            String[] parts = mime.split("/", -1);
            String type = parts[0];
            String subtype = parts.length > 1 ? parts[1] : "";
            if (truthy(subtype)) {
                names.add(type + "-" + subtype + ".php");
                names.add(subtype + ".php");
            }
            names.add(type + ".php");
        }
        names.add("attachment.php");
        return new TemplateRung("attachment", names);
    }

    private static TemplateRung single(Optional<QueriedObject> queried) {
        List<String> names = new ArrayList<>();
        if (queried.orElse(null) instanceof QueriedObject.Post found
                && !found.post().type().isEmpty()) {
            PostSnapshot post = found.post();
            pageTemplate(post).ifPresent(names::add);
            String slug = post.slug();
            String decoded = urlDecode(slug);
            if (!decoded.equals(slug)) {
                names.add("single-" + post.type() + "-" + decoded + ".php");
            }
            names.add("single-" + post.type() + "-" + slug + ".php");
            names.add("single-" + post.type() + ".php");
        }
        names.add("single.php");
        return new TemplateRung("single", names);
    }

    private static TemplateRung page(FrontRequest request, Optional<QueriedObject> queried) {
        List<String> names = new ArrayList<>();
        Optional<PostSnapshot> post =
                queried.orElse(null) instanceof QueriedObject.Post found ? Optional.of(found.post()) : Optional.empty();
        long id = queried.map(QueriedObject::id).orElse(0L);
        String name = request.queryVars().get("pagename").orElse("");
        if (!truthy(name) && id != 0) {
            name = post.map(PostSnapshot::slug).orElse(name);
        }
        post.flatMap(TemplateHierarchy::pageTemplate).ifPresent(names::add);
        if (truthy(name)) {
            String decoded = urlDecode(name);
            if (!decoded.equals(name) && TemplateNames.validateFile(decoded) == 0) {
                names.add("page-" + decoded + ".php");
            }
            names.add("page-" + name + ".php");
        }
        if (id != 0) {
            names.add("page-" + id + ".php");
        }
        names.add("page.php");
        return new TemplateRung("page", names);
    }

    /** The post's page template as WordPress lists it, when it lists one. */
    private static Optional<String> pageTemplate(PostSnapshot post) {
        String template = PageTemplates.of(post);
        if (!truthy(template) || template.equals("default") || TemplateNames.validateFile(template) != 0) {
            return Optional.empty();
        }
        return Optional.of(template);
    }

    private static TemplateRung author(Optional<QueriedObject> queried) {
        List<String> names = new ArrayList<>();
        if (queried.orElse(null) instanceof QueriedObject.Author found) {
            names.add("author-" + found.user().nicename() + ".php");
            names.add("author-" + found.user().id().value() + ".php");
        }
        names.add("author.php");
        return new TemplateRung("author", names);
    }

    /** Whether PHP reads {@code text} as true: neither empty nor {@code "0"}. */
    private static boolean truthy(String text) {
        return !text.isEmpty() && !text.equals("0");
    }

    /**
     * PHP's {@code urldecode} over the UTF-8 bytes of {@code text}: {@code +} as a space, {@code %} and two hex digits
     * as that byte, anything else as it is. The bytes are read back as UTF-8, each byte of a sequence that is not UTF-8
     * as the unpaired surrogate {@code U+DC00} plus the byte.
     */
    static String urlDecode(String text) {
        if (text.indexOf('%') < 0 && text.indexOf('+') < 0) {
            return text;
        }
        byte[] in = text.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[in.length];
        int length = 0;
        for (int i = 0; i < in.length; i++) {
            byte b = in[i];
            if (b == '+') {
                out[length++] = ' ';
            } else if (b == '%' && i + 2 < in.length && hex(in[i + 1]) >= 0 && hex(in[i + 2]) >= 0) {
                out[length++] = (byte) (hex(in[i + 1]) * 16 + hex(in[i + 2]));
                i += 2;
            } else {
                out[length++] = b;
            }
        }
        return utf8KeepingBadBytes(out, length);
    }

    private static int hex(byte b) {
        if (b >= '0' && b <= '9') {
            return b - '0';
        }
        if (b >= 'a' && b <= 'f') {
            return b - 'a' + 10;
        }
        if (b >= 'A' && b <= 'F') {
            return b - 'A' + 10;
        }
        return -1;
    }

    private static String utf8KeepingBadBytes(byte[] bytes, int length) {
        CharsetDecoder decoder = StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer in = ByteBuffer.wrap(bytes, 0, length);
        // a UTF-8 byte sequence never gives more chars than it has bytes, and a kept byte gives one
        CharBuffer out = CharBuffer.allocate(length);
        while (true) {
            CoderResult result = decoder.decode(in, out, true);
            if (result.isError()) {
                for (int i = 0; i < result.length(); i++) {
                    out.put((char) (0xDC00 | (in.get() & 0xFF)));
                }
            } else {
                break;
            }
        }
        decoder.flush(out);
        out.flip();
        return out.toString();
    }
}
