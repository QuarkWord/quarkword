# quarkword-lib-wp-html

WordPress's HTML tag processor (`WP_HTML_Tag_Processor`) for plain Java: a cursor that walks the tags and other
tokens of an HTML text, reads and changes their attributes and classes, bookmarks positions and seeks back to them,
and gives the text back with every change applied, with the output of WordPress 7.1.3, odd cases included. It covers
the part of the HTML API that WordPress's block supports and core blocks use, and the balanced-tag methods that
WordPress's interactivity directives processor adds to the tag processor. Of the full HTML processor (the tree
builder) it has only the part that block bindings need: `RichTextReplacement` finds a bound element and where it
ends, implied closers included. The processor is a mutable cursor owned by one caller; the query, span and token
types are immutable values. Every entry point runs without regular expressions, in time linear in its input (details
under [Performance and safety](#performance-and-safety)). URL escaping and character-reference decoding come from
`quarkword-lib-wp-kses` (`esc_url` and `WP_HTML_Decoder`).

## Coordinates

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.quarkword</groupId>
      <artifactId>quarkword-bom</artifactId>
      <version>${quarkword.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependency>
  <groupId>org.quarkword.lib</groupId>
  <artifactId>quarkword-lib-wp-html</artifactId>
</dependency>
```

Package `org.quarkword.lib.wphtml`, automatic module name `org.quarkword.lib.wphtml`. Java 21. The one compile
dependency is `quarkword-lib-wp-kses`.

## Usage

The processor works on a `String` and never changes it. Edits are queued and applied by `getUpdatedHtml()`, which
returns the new text and keeps the processor on the same token, now read from that text. Offsets, lengths and bookmark
spans count UTF-16 chars of the processor's current document (WordPress counts bytes; see D1). The three examples
below are compiled and run by `ReadmeExampleTest`, with these exact outputs.

### Block supports: class and style on the first tag

How the block renderer (`blocks-render`) applies a block support, as WordPress's layout, colour and spacing supports
do: find the block's first tag, add a class, set `style`. A new attribute is inserted right after the tag name, and
the class attribute is rewritten where it is.

```java
import org.quarkword.lib.wphtml.*;

static String blockSupport(String html) {
    var p = new HtmlTagProcessor(html);
    if (p.nextTag()) {
        p.addClass("wp-container-1");
        p.setAttribute("style", "gap:24px");
    }
    return p.getUpdatedHtml();
}

blockSupport("<div class=\"wp-block-group\"><p>x</p></div>");
// "<div style=\"gap:24px\" class=\"wp-block-group wp-container-1\"><p>x</p></div>"
blockSupport("no tags");   // "no tags": nothing to edit, the input comes back as it is
```

### Media-text: bookmark the last match and seek back

The media-text block sets the same bookmark on every matching tag, so the bookmark ends on the last one, then seeks
back to edit it. `seek` applies the queued edits first and reads the bookmarked token again; `nextTag` goes on after
it. Removing an attribute removes only its text, so the whitespace around it stays (`<figure ... class="m" >`).

```java
static String mediaText(String html) {
    var p = new HtmlTagProcessor(html);
    while (p.nextTag(TagQuery.tag("figure").withClassName("m"))) {
        p.setBookmark("last");
    }
    if (p.hasBookmark("last") && p.seek("last")) {
        p.setAttribute("style", "grid-column:2");
        p.removeAttribute("id");
    }
    return p.getUpdatedHtml();
}

mediaText("<figure class=\"m\" id=\"a\"><img src=\"a.png\"></figure>"
        + "<figure class=\"m\" id=\"b\"><img src=\"b.png\"></figure><figure class=\"n\"></figure>");
// "<figure class=\"m\" id=\"a\"><img src=\"a.png\"></figure>"
// + "<figure style=\"grid-column:2\" class=\"m\" ><img src=\"b.png\"></figure><figure class=\"n\"></figure>"
```

### Copying every attribute of one tag onto another

The post-featured-image and image blocks copy an `<img>`'s attributes onto another tag:
`getAttributeNamesWithPrefix("")` lists each name once, `getAttribute` gives a value or `null`, and `hasAttribute`
tells a boolean attribute (written back with `setAttribute(name, true)`) from a missing one. A URI attribute whose
value is refused by `esc_url` is not written, so the `javascript:` source is dropped here; the new attributes are
written in text order, whatever the order of the calls.

```java
static String copy(String source, String target) {
    var from = new HtmlTagProcessor(source);
    from.nextTag("img");
    var to = new HtmlTagProcessor(target);
    to.nextTag("img");
    for (String name : from.getAttributeNamesWithPrefix("")) {
        String value = from.getAttribute(name);
        if (value != null) {
            to.setAttribute(name, value);
        } else if (from.hasAttribute(name)) {
            to.setAttribute(name, true);
        }
    }
    return to.getUpdatedHtml();
}

copy("<img src=\"javascript:alert(1)\" alt=\"A &amp; B\" loading=lazy hidden SRC=\"x\" title='a\"b'>",
     "<figure><img></figure>");
// "<figure><img alt=\"A &amp; B\" hidden loading=\"lazy\" title=\"a&quot;b\"></figure>"
```

### Other caller patterns

- **Layout stack.** The layout support walks every tag with `TagQuery.any().visitingClosers()`, pushes the class of
  each opener that is not void (`HtmlElements.isVoid(p.getTag())`) and pops on each closer (`isTagCloser()`), to find
  the innermost open element with a class. `</br>` is not a closer there, and `BR` is void, so it is never pushed.
- **Raw spans.** The image block needs where an empty `<figcaption>` lies in the current text: bookmark the token,
  then read `bookmarkSpan(name)` (an `HtmlSpan` of `start` and `length` in chars, with `end()`). A span refers to the
  input until the first `getUpdatedHtml()` or `seek` that applies changes, then to that call's result; queued edits
  move it only once applied.
- **Tokens other than tags.** `nextToken()` visits text, comments, the doctype and the other token kinds too;
  `tokenType()` and `tokenName()` say which (`TokenType.TEXT` and `"#text"`, a tag's name for a tag, `"html"` for a
  doctype). The button block walks tokens this way to look at a tag's content.
- **Rich text of a bound attribute.** The block renderer replaces a bound rich-text attribute with
  `RichTextReplacement.replace(html, List.of("h1", "h2", "h3", "h4", "h5", "h6"), value, innerBlockStarts)`. The
  element is the first opening tag of the first name that has one, wherever it is nested. Its content up to its own
  end tag, or up to the first inner block inside it, becomes `value`. An element closed implicitly gets the value and
  then the element again, and markup WordPress's HTML processor stops on leaves the HTML as it is, all as in
  WordPress. A `</p>` with no open `p` is a `p` element to WordPress: bound as `p`, the HTML before it is replaced.
  The same holds for the `tbody`, `tr` or `colgroup` a table part implies. Tables, `select`, `template`, `svg` and
  `math` are read as WordPress's processor reads them.
- **Balanced tags.** The interactivity directives processor walks tags with `nextTag(TagQuery.any().visitingClosers())`
  and uses the balanced-tag methods: `hasAndVisitsItsCloserTag()` says whether a tag has a closer to wait for,
  `nextBalancedTagCloserTag()` moves to it, `skipToTagCloser(callback)` passes over an SVG or MathML element (the
  callback runs for each opener inside that has a `data-wp-` attribute), `contentBetweenBalancedTemplateTags()` reads a
  template's content, `setContentBetweenBalancedTags(text)` replaces an element's content with escaped text and moves
  back to its opener, and `appendContentAfterTemplateTagCloser(html)` inserts markup after a template's closer. The
  text they queue is applied when the walk moves on past the tag before it, so the walk reads the new text next.
  `attributeNamesIfOpener(prefix)` tells "not an opener" from "no such names", and `refusedSeeks()` counts the seeks
  the limit refused, for a caller that reports them.
- **A different URI attribute list or protocol list.** `new HtmlTagProcessor(html, kses)` takes a `Kses` built with
  `uriAttributes(...)` or `protocols(...)`; the default is `Kses.wordPress()`.

## WordPress mapping

| QuarkWord | WordPress |
|---|---|
| `new HtmlTagProcessor(html)` | `new WP_HTML_Tag_Processor($html)`, with WordPress's `wp_kses_uri_attributes` and `esc_url` protocols |
| `new HtmlTagProcessor(html, Kses)` | the same, with the URI attribute names and allowed protocols of that `Kses` (the `wp_kses_uri_attributes` and `kses_allowed_protocols` filters) |
| `nextToken()` | `next_token()` |
| `nextTag()`, `nextTag(String)`, `nextTag(TagQuery)` | `next_tag()`, `next_tag('img')`, `next_tag([...])` |
| `TagQuery.any()`, `tag(name)`, `ofClass(name)` | no query, `['tag_name' => ...]`, `['class_name' => ...]` |
| `TagQuery.withTagName`, `withClassName`, `withMatchOffset`, `visitingClosers()` | the `tag_name`, `class_name`, `match_offset` and `tag_closers => 'visit'` keys; a query record is immutable |
| `pausedAtIncompleteToken()` | `paused_at_incomplete_token()` |
| `tokenType()`, `TokenType.wordPressName()` | `get_token_type()`, as an enum; `wordPressName()` is the string, such as `#text` |
| `tokenName()` | `get_token_name()` |
| `getTag()` | `get_tag()` |
| `isTagCloser()` | `is_tag_closer()` |
| `hasSelfClosingFlag()` | `has_self_closing_flag()` |
| `getAttribute(name)` | `get_attribute($name)` for a string value; `null` where WordPress gives `null` or `true` |
| `hasAttribute(name)` | `get_attribute($name) !== null`: tells a boolean attribute from a missing one |
| `hasClass(className)` | `has_class($class_name)` |
| `classList()` | `class_list()`, collected into an unmodifiable list |
| `getAttributeNamesWithPrefix(prefix)` | `get_attribute_names_with_prefix($prefix)`, an unmodifiable list |
| `setAttribute(name, String)` | `set_attribute($name, $value)` with a string |
| `setAttribute(name, boolean)` | `set_attribute($name, true)` writes the bare name; `false` is `remove_attribute` |
| `setAttribute(name, long)`, `setAttribute(name, double)` | `set_attribute($name, $value)` with an int or a float, converted to text as PHP does |
| `removeAttribute(name)` | `remove_attribute($name)` |
| `addClass(name)`, `removeClass(name)` | `add_class($class_name)`, `remove_class($class_name)` |
| `getUpdatedHtml()`, `toString()` | `get_updated_html()`, `__toString()` (both apply the queued changes and move the bookmark spans; do not log a processor while spans are in use) |
| `setBookmark(name)`, `hasBookmark(name)`, `releaseBookmark(name)`, `seek(name)` | `set_bookmark`, `has_bookmark`, `release_bookmark`, `seek` |
| `bookmarkSpan(name)` | the protected `bookmarks[$name]` span (`start`, `length`), which the image block reads through a subclass; in chars |
| `attributeNamesIfOpener(prefix)` | `get_attribute_names_with_prefix($prefix)` with its `null` off an opening tag as an empty `Optional` |
| `hasAndVisitsItsCloserTag()` | `WP_Interactivity_API_Directives_Processor::has_and_visits_its_closer_tag()` |
| `nextBalancedTagCloserTag()` | `WP_Interactivity_API_Directives_Processor::next_balanced_tag_closer_tag()` |
| `skipToTagCloser(onDirectivesInside)` | `WP_Interactivity_API_Directives_Processor::skip_to_tag_closer()`; the callback runs where WordPress raises its doing-it-wrong notice |
| `contentBetweenBalancedTemplateTags()` | `WP_Interactivity_API_Directives_Processor::get_content_between_balanced_template_tags()`, empty where it gives `null` |
| `setContentBetweenBalancedTags(newContent)` | `WP_Interactivity_API_Directives_Processor::set_content_between_balanced_tags($new_content)` |
| `appendContentAfterTemplateTagCloser(newContent)` | `WP_Interactivity_API_Directives_Processor::append_content_after_template_tag_closer($new_content)` |
| `refusedSeeks()` | the count of `seek`'s "Too many calls to seek()" doing-it-wrong notices |
| `HtmlTagProcessor.MAX_BOOKMARKS`, `MAX_SEEK_OPS` | `MAX_BOOKMARKS` (10), `MAX_SEEK_OPS` (1000) |
| `HtmlSpan(start, length)`, `end()` | `WP_HTML_Span` (`start`, `length`), in chars |
| `TokenType` | the `#tag`, `#text`, `#comment`, `#doctype`, `#funky-comment`, `#presumptuous-tag`, `#processing-instruction` and `#cdata-section` token types |
| `HtmlElements.isVoid(tagName)` | `WP_HTML_Processor::is_void($tag_name)` |
| `RichTextReplacement.replace(html, tagNames, value, innerBlockStarts)` | `WP_Block`'s rich-text replacement of a bound attribute: `WP_HTML_Processor::create_fragment`, the selector search and the content replacement up to the element's closer or first inner block |
| `HtmlDecoder.decodeAttribute(text)`, `decodeText(text)` (lib-wp-kses) | `WP_HTML_Decoder::decode_attribute`, `decode_text_node`, as `get_attribute` and the text reads use them |
| `Kses.escUrl(url)` (lib-wp-kses) | `esc_url($url)`, as `set_attribute` applies it to URI attributes |
| `Kses.uriAttributes()` (lib-wp-kses) | `wp_kses_uri_attributes()` |

`null` arguments throw `NullPointerException` named after the parameter, with two exceptions: the `value` of
`setAttribute(String, String)`, where `null` returns `false` and queues nothing (as PHP refuses `null`), and the tag
and class name of a `TagQuery`, where `null` means no restriction. No input throws otherwise, except
`setBookmark` before the first token (see D2).

## Not included

- `set_modifiable_text` and `get_modifiable_text`: no block support or core block calls them (the text of a token is
  read in the tests only).
- `get_comment_type`, `get_full_comment_text`, `get_doctype_info`, `change_parsing_namespace`,
  `subdivide_text_appropriately`, the `get_qualified_*` methods, `serialize` and `normalize`.
- The full HTML processor (`WP_HTML_Processor`: `create_fragment`, `next_tag` over the tree, `get_breadcrumbs`,
  `get_current_depth`, serialization), apart from its static `is_void`, which the layout support uses, and the walk
  inside `RichTextReplacement`. That walk follows the tree-building rules of a `body` fragment as WordPress's
  processor does, tables, `select`, `template` and SVG and MathML content included. Like WordPress, it does not
  support, and leaves the HTML unchanged on:
  - `plaintext`;
  - a formatting element that would have to be reopened after it was closed implicitly;
  - the adoption agency's steps for misnested formatting around a special element (a "furthest block"), and the end
    tag of a formatting element that has no entry to adopt;
  - a `</form>` whose form is not the current node;
  - anything a table would move out of itself ("foster parenting"): text other than whitespace, or a tag a table
    cannot hold;
  - an `<a>` that takes the bound element itself, an earlier out-of-scope `a`, out of the middle of the stack;
  - an `<a>` that takes an earlier `a` out of the middle of the stack below the bound element, when the element that
    then ends WordPress's walk has another name (see "Tree-building details").

  As in WordPress, the "Noah's Ark" limit on identical formatting elements is not applied.

## Behavior worth knowing

All of it is WordPress's behavior, reproduced on purpose:

- **Incomplete input is left alone.** A token that runs past the end of the input (an unclosed tag, comment or
  script) is never visited: the processor stops before it, `pausedAtIncompleteToken()` is true, every later move
  returns false, and `getUpdatedHtml()` still applies the edits queued so far. With no edits at all it returns the
  input, odd markup included.
- **Special elements are one token.** SCRIPT, STYLE, TEXTAREA, TITLE, IFRAME, NOEMBED, NOFRAMES and XMP are read
  whole, opener through closer, as one tag; `getTag()` is the element's name and `nextTag()` steps over the content.
  Script content follows the HTML escape rules (`<!--` and `<script>` inside a script delay its closer).
- **`</br>`** is a `BR` tag for `getTag()` and `isTagCloser()` is false on it, as in browsers; for every read and write
  it counts as a closing tag, so `getAttribute` gives `null`, `classList()` is empty and `setAttribute` returns false.
- **Two escapers.** A URI attribute (`href`, `src`, `action`, `cite`, `data`, `poster` and the rest of
  `wp_kses_uri_attributes`, compared ASCII case-insensitively; `srcset` is not one) is written through `esc_url`:
  `&` becomes `&#038;`, `'` becomes `&#039;`, `"`, `<` and `>` are deleted, spaces become `%20`, and a URL without a
  scheme gains `http://`. Every other attribute, `class` and `style` included, gets exactly five replacements:
  `< > & " '` become `&lt; &gt; &amp; &quot; &apos;`. This is not `esc_attr`: an existing reference is escaped again
  (`&amp;` is written `&amp;amp;`), so pass decoded text; `getAttribute` reads it back as given.
- **A refused URL keeps the old value.** When `esc_url` turns a non-empty value into nothing (`javascript:`, `data:`,
  an unknown scheme), `setAttribute` returns false and the attribute is left as it was. A rejected attribute name
  (empty, or holding one of `" ' > & < / =`, a space, a control character or a Unicode noncharacter) is refused the
  same way.
- **Insertion order.** New attributes all go right after the tag name, in the order of their written text compared
  char by char (`Zed="1"` before `alt`, `data-x-y` before `data-x`, a bare `hidden` before `hidden-x`), whatever the
  order of the calls; the class attribute written by `addClass` on a tag without one takes part in the same sort.
  An existing attribute is rewritten in place, its first occurrence only, double-quoted, with the name's casing from
  the call.
- **Classes change the attribute only when something changes.** `addClass` of a class already there, or `removeClass`
  of one that is not, leaves the original bytes untouched, odd quoting and duplicate names included. Once something
  changes, the value is rebuilt: the kept names in order with their original separators, duplicates dropped, the
  added names appended with one space each; an empty result removes the `class` attribute, duplicates included.
  Names compare exactly (case-sensitive). A class name that PHP stores as an integer array key (`"0"`, `"1"`, `"-5"`,
  not `"01"` or `"+1"`) never matches a written name: adding one always appends it, removing one changes nothing.
- **Duplicates.** The first occurrence of an attribute name (ASCII case-insensitive) is the one read and rewritten;
  `removeAttribute` removes every occurrence, and only their text, so `<a id=1 ID=2 x>` becomes `<a   x>`.
  `getAttributeNamesWithPrefix` lists each name once, lowercased, the names queued for addition first.
- **Round trips.** `getAttribute` gives the decoded value (character references, CR LF and CR as LF, NUL as U+FFFD),
  and `setAttribute` of that value writes an equivalent attribute; a value queued on the current tag is read back
  through the same decoding (without the newline and NUL normalisation, which applies to source text).
- **Flush and cursor.** `getUpdatedHtml()` applies the edits of every tag visited so far, in one pass, and the
  processor stays on its current token, re-read from the new text; calling it again without new edits returns the same
  string. Edits can be queued on any number of tags before one flush. `seek` flushes too, then reads the bookmarked
  token again; a seek to the token the processor is already on does nothing and is not counted against the limit of
  1,000 moving seeks. At most 10 bookmarks are set at once; setting an existing name again moves it.
- **Bookmark offsets.** A bookmark spans a tag from `<` through `>`, a special element from its opener through its
  closer, any other token its whole text. Spans are moved by a flush as the text before them grows or shrinks, and
  otherwise stay where they were set; an edit before a bookmark changes its `start`, an edit inside its tag changes its
  `length`. Content replaced by `setContentBetweenBalancedTags` releases the bookmarks inside it, except one that ends
  exactly where the content ends: that one is moved by the change in length, so it may now point into the new text.
- **The after-tag flush.** Moving to the next token first applies every queued edit when a text queued by the
  balanced-tag methods starts at or after the end of the current token: content set on an element is applied as the
  walk leaves its opener, text appended after a template as it leaves the closer. The next token read is then the
  first of the new text, and what the replaced content held is never visited. `setContentBetweenBalancedTags`,
  `contentBetweenBalancedTemplateTags` (on a TEMPLATE) and `appendContentAfterTemplateTagCloser` (when it appends)
  apply the queued edits first, as WordPress's methods do.
- **The balanced-tag methods,** as WordPress's directives processor has them. Every tag but the void elements and
  SCRIPT, IFRAME, NOEMBED, NOFRAMES, STYLE, TEXTAREA, TITLE and XMP visits its closer; the balanced closer is found by
  counting only tags of the same name, so `<div><p></div></div>` closes at the first `</div>` and `<p>a<p>b</p>` has
  none. Skipping an SVG or MATH element does not count self-closing tags of its name, so a self-closing `<svg/>` is
  skipped to the end of the input. A processing instruction's target is a tag name to them (`<?TEMPLATE x?>` has
  template content). Content is escaped as `esc_html` escapes it (`& < > " '` as `&amp; &lt; &gt; &quot; &#039;`,
  an existing character reference kept); appended text is written as given, and `""` and `"0"` are not appended.
  Past 1,000 moving seeks `setContentBetweenBalancedTags` still writes the content and returns true, but stays on the
  closer.
- **Names.** `getTag()` is ASCII-uppercased with NUL as U+FFFD (`<a` NUL `>` gives `A` U+FFFD); a processing
  instruction's target, as written, is its `getTag()`; `tokenName()` is the tag name for a tag, `html` for a doctype
  and the WordPress type name (`#text`, `#comment`, ...) for the rest. Tag names in queries compare ASCII
  case-insensitively, class names exactly.
- **Tree-building details,** each as WordPress's HTML processor has it (`RichTextReplacement` follows it, and some
  differ from the HTML standard): `select` bounds every scope (the parsing of customizable selects); `button` bounds
  the scope that `</li>` looks in; the tokenizer reads raw text and CDATA sections by the namespace of the current
  node, HTML at an SVG or MathML integration point; `</br>` acts as `<br>` inside a template too; a table text's
  leading whitespace is a text of its own; a token the tree builder ignores is passed over, so an element it
  closed is noticed at the next token; and the bound element is followed by its depth. When an `<a>` takes an
  earlier, out-of-scope `a` out of the middle of the stack below the bound element, the stack shrinks under it, so
  WordPress's walk ends at the pop of the element one level above it (one more per such removal). If that element has
  the bound element's name, the content is replaced as for its own end tag (a real closer) or an implied one;
  otherwise the HTML is kept.

## Differences from WordPress

| Item | WordPress | QuarkWord | Why |
|---|---|---|---|
| D1 strings and offsets | works on bytes: invalid UTF-8 and encoded lone surrogates (such as a tag name holding the bytes `ED A0 80`) pass through unchanged; `set_content_between_balanced_tags` writes no content for invalid UTF-8; offsets and bookmark spans count bytes | works on a Java `String`: invalid UTF-8 cannot be in the input; a lone surrogate char passes through unchanged (`getTag()` of `<a\uD800>`), except that `esc_url` and the protocol check may turn one into U+FFFD when it is written to a URI attribute, and `setContentBetweenBalancedTags` writes it as U+FFFD; offsets and bookmark spans count UTF-16 chars | Java strings |
| D2 typed API | takes any PHP value: non-string HTML, non-array queries and null names; `has_class` and `get_attribute_names_with_prefix` give `null` off an opener and `get_attribute` gives `true` for a boolean attribute; invalid names, too many bookmarks, unknown bookmarks, refused seeks and directives inside a skipped element raise doing-it-wrong notices; `set_bookmark` and `set_content_between_balanced_tags` before the first token stop with a `TypeError` | inputs are Java strings, booleans, longs and doubles; `hasClass` gives `false` and `getAttributeNamesWithPrefix` an empty list (`attributeNamesIfOpener` an empty `Optional`); `getAttribute` gives `null` for a boolean attribute and `hasAttribute` tells it from a missing one; no notices (`refusedSeeks()` counts refused seeks, `skipToTagCloser` runs its callback); `setBookmark` before the first token throws `IllegalStateException`, and `setContentBetweenBalancedTags` returns `false` there | typed API, no PHP fatal errors |
| D3 more than 1,000 queued edits | applies them to its document when it moves to the next token, so bookmark spans read before `get_updated_html()` already refer to the new text | applies queued edits only in `getUpdatedHtml()` and `seek` (and, once a balanced-tag method has queued text, on moving past the token before it), so a span read in between refers to the text before them; the output, every return value and every later span agree once either has run | one flush path; no caller reads spans between edits |
| D5 attribute names that PHP stores as integer array keys (`"0"`, `"1"`, `"-5"`) | keeps their queued edits under integer keys that never move on with the tag, so a later tag's `set_attribute` of such a name overwrites an earlier tag's edit, `get_attribute` of such a name on a later tag reads an earlier tag's queued edit (a class rewrite included), `remove_attribute` of such a missing name drops an earlier tag's edit, and `get_attribute_names_with_prefix` lists the name as an int; with `"9223372036854775807"` and another edit on the same tag it stops with a fatal error on the next token | every tag keeps its own edits, reads see only the current tag, every name is a string, nothing stops (class names of this form follow WordPress, see above) | silent data loss and a fatal error are not copied |
| D6 the same duplicated attribute removed twice on one tag | queues the duplicates' removals again; the flush then copies overlapping tails of the document (the output can grow quadratically, and a copy counted in bytes can split a UTF-8 sequence) and moves the cursor and bookmarks by the summed deltas, which can fall below zero | queues each duplicate once per tag: the duplicates are removed once, and the cursor and bookmark spans stay in the document | linear output; valid text |
| D8 the balanced-tag methods with nine or ten bookmarks set by the caller | the methods take bookmarks of their own among the ten (two to read or set content, one to append): when the caller's leave too few, `set_content_between_balanced_tags` writes the new content followed by a second copy of the document (or over the whole document), `get_content_between_balanced_template_tags` reads `''`, and `append_content_after_template_tag_closer` inserts its text at the start of the document, with PHP warnings | the methods take none of the caller's bookmarks and work whatever the caller holds | corrupt output is not copied |
| D9 a bookmark that a content replacement moves before the start of the document | keeps a bookmark that ends exactly where replaced content ends and moves it by the content's change in length, so its start can fall below zero (`<p>aaaaaaa</p>` with the text bookmarked and the content set to `""`: `[-4, 7]`); a later seek to it reads from an offset counted from the end of the document | releases such a bookmark: `bookmarkSpan` is empty and a seek to it returns `false`; a bookmark whose moved start stays in the document is moved as WordPress moves it (`BalancedTagsTest.bookmarkMovedBeforeTheStartIsReleased`) | a span is never outside the document |

Each is listed in `src/test/resources/wp-parity-skip.txt`. D4 and D7 are unused.

## Thread safety

`HtmlTagProcessor` is a mutable cursor with queued edits and bookmarks: one caller owns it, and it is not thread-safe.
Make one per text to process, typically inside one block render. The input string is never changed, so it may be
shared. `TagQuery`, `HtmlSpan` and `TokenType` are immutable and thread-safe; `HtmlElements` and
`RichTextReplacement` are stateless. The library has no static mutable state: the one shared default is
`Kses.wordPress()`, which is immutable.

## Performance and safety

- No `java.util.regex` anywhere in the main code (a test enforces this), no `split`, `replaceAll` or Unicode case
  folds: hand-written scanners, with ASCII-only case folding and WordPress's five whitespace characters.
- Tokenizing a text of length n is O(n) in total, whatever the markup: text runs are found with `indexOf`, the closer
  search of a special element resumes where it stopped matching, script content is one pass through its escape
  states, and attribute lookup on a tag is a hash map. Each read of a tag is linear in that tag.
- A flush applies the queued replacements to the text in place, after a sort: the text keeps a gap where it was last
  edited, so a flush costs the size of its replacements plus how far they lie from the previous ones, and a walk that
  edits as it goes forward pays for the whole text once. WordPress copies its whole text on each flush, which makes a
  walk that sets content or appends after each of n elements quadratic there and linear here. A flush is paid on each
  `getUpdatedHtml()`, each moving `seek`, each balanced-tag method that applies the queued edits first and each
  after-tag flush; `getUpdatedHtml()` also copies the text into the string it returns, unless nothing changed since
  the last one. Moving the bookmarks costs the number of bookmarks (at most 10) times the number of replacements.
- A read of the class value (`getAttribute("class")`, `hasClass`, `classList`) after a queued class change rebuilds
  that value, linear in the number of classes, as WordPress does; read it once per tag after editing.
- `RichTextReplacement` walks the input once per tag name it tries. Each open element records the nearest special
  element, scope boundaries, heading, HTML element and mode-setting element below it, and the open elements and
  active formatting elements are indexed by name, so no token scans the stack: the walk is linear. The one element
  taken out of the middle of the stack (an `a` out of scope) has the records above it rebuilt, at most once per
  element. Nested tables, templates, selects and SVG or MathML elements with end tags that close nothing are linear
  too; several of these are quadratic or worse in WordPress. Deep stacks with many end tags that close nothing, list
  items in a deep list or links after many open formatting elements are quadratic in WordPress (3,000 of them take
  from one second to over two minutes there) and take milliseconds here, with the same output.
- Three shapes are quadratic in WordPress and linear here, with the same output: a script whose closer candidates
  each end in an attribute name that runs to the end of the input (`</script x="b</script>" c` repeated), which
  WordPress rescans from each candidate; `has_class` and class queries over a value with tens of thousands of classes,
  which WordPress splits again on each call; and the same duplicated attribute removed twice (D6), whose output grows
  quadratically in WordPress and ran a 100 KB input out of memory before the difference was taken.
- Hostile-input tests run each shape within 10 seconds and allocate less than 200 bytes per input character plus
  10 MB, with the exact output pinned (WordPress's answer where it can compute one): a 5 MB text, 50,000 nested
  openers, a tag name of 100,000 characters, a 1 MB unclosed comment, 1 MB of partial style closers and of script
  escapes, 1 MB of `<`, 1 MB of unclosed attributes and of funky comments, 200,000 script closers whose names run
  out, 100,000 alternating-quote script closers, a 1 MiB attribute value, 10,000 attributes with 100 distinct names,
  200,000 `&` in a value, 100,000 classes, a class query over 50,000 classed tags, more than 1,000 queued edits,
  10,000 new attributes on one tag, a 1 MB escaped value, 10,000 class additions, 50,000 duplicates of one attribute
  removed twice, 1,001 seeks, 100 rounds of seek-and-edit over 10,000 paragraphs, the balanced closer of 100,000
  nested `div`s, text appended after each of 100,000 templates, content set in each of 100,000 paragraphs, a 1 MiB
  template content and 1 MB of `<svg>` openers skipped. The esc_url and decoder inputs of lib-wp-kses that the
  processor relies on are bounded the same way.
- Escaping never breaks out of its quotes: plain values are written with `< > & " '` replaced, URI values through
  `esc_url`, and a refused URL leaves the attribute unchanged. The one place a `javascript:` value can be written is a
  non-URI attribute such as `title` or `data-*`, which WordPress treats the same way; add such names to the `Kses`'s
  `uriAttributes` when they hold URLs.

## Parity testing

`mvn verify -Pwp-parity` (needs `php` 8.4 and network) downloads the pinned WordPress 7.1.3 files into
`.cache/wp-source/` and compares `WP_HTML_Tag_Processor` and the balanced-tag methods of
`WP_Interactivity_API_Directives_Processor` (every public method above, run as scripts of calls on one text, with the
doing-it-wrong notices of refused seeks and skipped directives), `WP_HTML_Decoder`, `esc_url` and
`WP_HTML_Processor::is_void` with WordPress, on the behavior reference's examples, further hand-written cases and the
large shapes in `src/test/resources/wp-parity-cases.json` (about 580 cases, also checked without `php` in the normal
build), and on generated markup, queries, edit scripts and balanced-tag scripts (about 15,000 cases, fixed seeds).
Differences are shrunk to a small input and written to `target/wp-parity-failures.json`; the run also fails below a
pinned minimum of 16,000 comparisons, and when a skip-list entry no longer differs from WordPress. The run ends with a
line such as `lib-wp-html parity: 15826 cases, 16439 comparisons, 0 differences`. See `testing/wp-oracle`.

## Source policy

Written from a prose description of WordPress's observable behavior and from WordPress's output. WordPress PHP
was read to understand that behavior and runs as a test oracle; no WordPress code, regular expression or
comment is copied (QUARKWORD-SPEC.md §13).
