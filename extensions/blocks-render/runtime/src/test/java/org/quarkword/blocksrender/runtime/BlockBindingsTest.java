package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.core.RenderContext;

/**
 * Block bindings as WordPress 7.1.3 processes them when a block renders: which blocks and attributes are processed,
 * how a source is found and called, what the renderer and the output filters see, the context a source's
 * {@code uses_context} copies, the {@code __default} expansion, and values WordPress fails on. The expected values are
 * WordPress's outputs and its render_block logs for the same markup and sources.
 */
class BlockBindingsTest {

    /** The calls and filter runs of one render, in order. */
    private final List<String> log = new ArrayList<>();

    private final List<LogRecord> warnings = new CopyOnWriteArrayList<>();
    private final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record);
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void record() {
        Logger.getLogger(BlockBindings.class.getName()).addHandler(recorder);
        Logger.getLogger(RequestRenderScope.class.getName()).addHandler(recorder);
    }

    @AfterEach
    void stopRecording() {
        Logger.getLogger(BlockBindings.class.getName()).removeHandler(recorder);
        Logger.getLogger(RequestRenderScope.class.getName()).removeHandler(recorder);
    }

    private List<String> budgetWarnings() {
        return warnings.stream()
                .map(r -> r.getParameters() == null ? r.getMessage() : String.format(r.getMessage(), r.getParameters()))
                .filter(m -> m.contains("render budget"))
                .toList();
    }

    /** Throws {@code failure} whether or not it is checked, as a source written without checked exceptions can. */
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> BindingValue sneakyThrow(Throwable failure) throws E {
        throw (E) failure;
    }

    private List<String> bindingWarnings() {
        return warnings.stream()
                .map(r -> r.getParameters() == null ? r.getMessage() : String.format(r.getMessage(), r.getParameters()))
                .filter(m -> m.startsWith("QuarkWord: the block bindings source"))
                .toList();
    }

    // --- test sources --------------------------------------------------------------------------------------

    /** A source by name, context keys and value. */
    private record Source(String name, List<String> usesContext, Value body) implements BlockBindingSource {
        interface Value {
            BindingValue of(BindingCall call);
        }

        @Override
        public String label() {
            return name;
        }

        @Override
        public BindingValue value(BindingCall call) {
            return body.of(call);
        }
    }

    /** {@code qw/echo}: {@code args.v} when the key exists, else no value. */
    private static Source echo() {
        return new Source(
                "qw/echo",
                List.of(),
                call -> call.args().has("v") ? BindingValue.of(call.args().get("v")) : BindingValue.NONE);
    }

    /** {@code qw/log}: as {@code qw/echo}, recording each call. */
    private Source logging() {
        return new Source("qw/log", List.of(), call -> {
            log.add("source " + call.block().name().orElse("") + "." + call.attribute() + " v="
                    + call.args().path("v").asText() + " ctx=" + call.block().context());
            return BindingValue.of(call.args().get("v"));
        });
    }

    /** {@code qw/ctx}: uses {@code postId} and a key no block has; gives the block's context as text. */
    private static Source ctx() {
        return new Source(
                "qw/ctx",
                List.of("postId", "nothere"),
                call -> BindingValue.text("ctx=" + call.block().context()));
    }

    /** {@code qw/throw}: throws. */
    private static Source throwing() {
        return new Source("qw/throw", List.of(), call -> {
            throw new IllegalStateException("boom");
        });
    }

    /** {@code qw/io}: throws a checked exception it does not declare. */
    private static Source throwingChecked() {
        return new Source("qw/io", List.of(), call -> sneakyThrow(new java.io.IOException("io")));
    }

    /** {@code qw/list}: a list, which WordPress cannot write into a block. */
    private static Source list() {
        return new Source(
                "qw/list",
                List.of(),
                call -> BindingValue.of(
                        TestBlocks.JSON.createArrayNode().add("a").add("b")));
    }

    /** {@code qw/null}: Java's null, which is no value. */
    private static Source javaNull() {
        return new Source("qw/null", List.of(), call -> null);
    }

    /** {@code render_block}: records the block's parsed and instance attributes and its context. */
    private BlockOutputFilter recording() {
        return (content, parsed, block, scope) -> {
            if (parsed.name() != null) {
                log.add("render_block " + parsed.name() + " parsed=" + parsed.attributes() + " instance="
                        + block.attributes() + " ctx=" + block.context());
            }
            return content;
        };
    }

    /** {@code render_block}: records the block's name only. */
    private BlockOutputFilter names() {
        return (content, parsed, block, scope) -> {
            if (parsed.name() != null) {
                log.add("render_block " + parsed.name());
            }
            return content;
        };
    }

    private static String render(Pipeline pipeline, String markup) {
        return render(pipeline, markup, TestBlocks.Context.NONE);
    }

    private static String render(Pipeline pipeline, String markup, RenderContext context) {
        return ScopeAccess.run(() -> pipeline.doBlocks(markup, context));
    }

    private static String para(String bindings, String text) {
        return "<!-- wp:paragraph {\"metadata\":{\"bindings\":" + bindings + "}} --><p>" + text
                + "</p><!-- /wp:paragraph -->";
    }

    private static String postDate(String bindings) {
        return "<!-- wp:post-date {\"datetime\":\"saved\",\"metadata\":{\"bindings\":" + bindings + "}} /-->";
    }

    // --- the cases -----------------------------------------------------------------------------------------

    @Test
    void supportedAttributesAreWordPressTable() {
        Map<String, List<String>> table = new LinkedHashMap<>();
        for (String name : List.of(
                "core/paragraph",
                "core/heading",
                "core/list-item",
                "core/image",
                "core/button",
                "core/post-date",
                "core/navigation-link",
                "core/navigation-submenu",
                "core/quote",
                "core/post-title",
                "core/cover",
                "")) {
            table.put(name, SupportedBindingAttributes.of(name));
        }
        table.put("(null)", SupportedBindingAttributes.of(null));
        // WordPress: get_block_bindings_supported_attributes for each name, no filters
        assertThat(TestBlocks.JSON.valueToTree(table).toString())
                .isEqualTo("{\"core/paragraph\":[\"content\"],\"core/heading\":[\"content\"],"
                        + "\"core/list-item\":[\"content\"],\"core/image\":[\"id\",\"url\",\"title\",\"alt\",\"caption\"],"
                        + "\"core/button\":[\"url\",\"text\",\"linkTarget\",\"rel\"],\"core/post-date\":[\"datetime\"],"
                        + "\"core/navigation-link\":[\"url\"],\"core/navigation-submenu\":[\"url\"],\"core/quote\":[],"
                        + "\"core/post-title\":[],\"core/cover\":[],\"\":[],\"(null)\":[]}");
        assertThat(SupportedBindingAttributes.TABLE.keySet())
                .containsExactly(
                        "core/paragraph",
                        "core/heading",
                        "core/list-item",
                        "core/image",
                        "core/button",
                        "core/post-date",
                        "core/navigation-link",
                        "core/navigation-submenu");
    }

    @Test
    void gateAndLookup() {
        Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(
                List.of(echo(), logging()), List.of(recording()), RenderBudget.DEFAULTS);
        // eleven malformed shapes: only the one whose __default is a text binds its content
        String markup =
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":\"core/post-meta\"}} --><p>S1 bindings string</p>"
                        + "<!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":[{\"source\":\"qw/echo\",\"args\":"
                        + "{\"v\":\"x\"}}]}} --><p>S2 bindings list</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":"
                        + "{\"bindings\":{\"content\":\"qw/echo\"}}} --><p>S3 entry string</p><!-- /wp:paragraph -->"
                        + "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":[\"qw/echo\"],\"args\":{\"v\":"
                        + "\"x\"}}}}} --><p>S4 source array</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":"
                        + "{\"bindings\":{\"content\":{\"source\":\"qw/nope\",\"args\":{\"v\":\"x\"}}}}} --><p>S5 unknown source"
                        + "</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":"
                        + "\"qw/echo\",\"args\":\"v\"}}}} --><p>S6 args string</p><!-- /wp:paragraph --><!-- wp:paragraph "
                        + "{\"metadata\":\"bindings\"} --><p>S7 metadata string</p><!-- /wp:paragraph --><!-- wp:paragraph "
                        + "{\"metadata\":{\"bindings\":{}}} --><p>S8 bindings empty</p><!-- /wp:paragraph --><!-- wp:paragraph "
                        + "{\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"x\"}},\"__default\":"
                        + "\"core/pattern-overrides\"}}} --><p>S9 __default string</p><!-- /wp:paragraph --><!-- wp:paragraph "
                        + "{\"metadata\":{\"bindings\":{\"content\":{\"source\":\"QW/ECHO\",\"args\":{\"v\":\"x\"}}}}} -->"
                        + "<p>S10 upper-case source</p><!-- /wp:paragraph --><!-- wp:paragraph {\"metadata\":{\"bindings\":"
                        + "{\"content\":{\"args\":{\"v\":\"x\"}}}}} --><p>S11 no source</p><!-- /wp:paragraph -->";
        render(pipeline, markup);
        List<String> bound = log.stream()
                .filter(line -> line.contains("\"content\":"))
                .filter(line -> line.substring(line.indexOf(" instance=")).contains(",\"content\":"))
                .toList();
        assertThat(bound)
                .containsExactly("render_block core/paragraph parsed={\"metadata\":{\"bindings\":{\"content\":"
                        + "{\"source\":\"qw/echo\",\"args\":{\"v\":\"x\"}},\"__default\":\"core/pattern-overrides\"}}}"
                        + " instance={\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":"
                        + "\"x\"}},\"__default\":\"core/pattern-overrides\"}},\"dropCap\":false,\"content\":\"x\"}"
                        + " ctx={}");
        assertThat(log).hasSize(11);

        // an unregistered block type is never processed
        log.clear();
        assertThat(render(
                        pipeline,
                        "<!-- wp:nope {\"metadata\":{\"bindings\":{\"content\":{\"source\":\"qw/log\",\"args\":"
                                + "{\"v\":\"x\"}}}}} --><p>Nope</p><!-- /wp:nope -->"))
                .isEqualTo("<p>Nope</p>");
        assertThat(log).noneMatch(line -> line.startsWith("source"));

        // attributes outside the supported list: the source is not called
        log.clear();
        assertThat(render(
                        pipeline,
                        para(
                                "{\"className\":{\"source\":\"qw/log\",\"args\":{\"v\":\"x\"}},\"align\":{\"source\":"
                                        + "\"qw/log\",\"args\":{\"v\":\"center\"}}}",
                                "Saved")))
                .isEqualTo("<p class=\"wp-block-paragraph\">Saved</p>");
        assertThat(log)
                .containsExactly("render_block core/paragraph parsed={\"metadata\":{\"bindings\":{\"className\":"
                        + "{\"source\":\"qw/log\",\"args\":{\"v\":\"x\"}},\"align\":{\"source\":\"qw/log\",\"args\":"
                        + "{\"v\":\"center\"}}}}} instance={\"metadata\":{\"bindings\":{\"className\":{\"source\":"
                        + "\"qw/log\",\"args\":{\"v\":\"x\"}},\"align\":{\"source\":\"qw/log\",\"args\":{\"v\":"
                        + "\"center\"}}}},\"dropCap\":false} ctx={}");
    }

    @Test
    void nullKeepsAndEverythingElseReplaces() {
        Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(List.of(echo(), javaNull()));
        // the post date's renderer writes its datetime attribute: no value keeps it, every other value replaces it
        assertThat(render(
                        pipeline,
                        postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":[]}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":null}}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/null\"}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"\"}}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":0}}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":1.5}}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":true}}}")
                                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":false}}}")))
                .isEqualTo("<time ctx='{}'>\"saved\"</time>".repeat(3)
                        + "<time ctx='{}'>\"\"</time><time ctx='{}'>0</time><time ctx='{}'>1.5</time>"
                        + "<time ctx='{}'>true</time><time ctx='{}'>false</time>");
    }

    @Test
    void filtersSeeSavedAndBound() {
        Pipeline pipeline =
                TestBlocks.pipelineWithCoreTypes(List.of(echo()), List.of(recording()), RenderBudget.DEFAULTS);
        render(pipeline, para("{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"Bound\"}}}", "Saved"));
        // WordPress's render_block sees the saved attributes in the parsed block and the bound value on the instance
        assertThat(log)
                .containsExactly("render_block core/paragraph parsed={\"metadata\":{\"bindings\":{\"content\":"
                        + "{\"source\":\"qw/echo\",\"args\":{\"v\":\"Bound\"}}}}} instance={\"metadata\":{\"bindings\":"
                        + "{\"content\":{\"source\":\"qw/echo\",\"args\":{\"v\":\"Bound\"}}}},\"dropCap\":false,"
                        + "\"content\":\"Bound\"} ctx={}");
    }

    @Test
    void parentSourcesRunBeforeChildren() {
        Pipeline pipeline =
                TestBlocks.pipelineWithCoreTypes(List.of(logging()), List.of(names()), RenderBudget.DEFAULTS);
        render(
                pipeline,
                "<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content\":"
                        + "{\"source\":\"qw/log\",\"args\":{\"v\":\"P\"}}}}} --><li>Item<!-- wp:list --><ul "
                        + "class=\"wp-block-list\"><!-- wp:list-item {\"metadata\":{\"bindings\":{\"content\":{\"source\":"
                        + "\"qw/log\",\"args\":{\"v\":\"C\"}}}}} --><li>Child</li><!-- /wp:list-item --></ul><!-- "
                        + "/wp:list --></li><!-- /wp:list-item --></ul><!-- /wp:list -->");
        assertThat(log)
                .containsExactly(
                        "source core/list-item.content v=P ctx={}",
                        "source core/list-item.content v=C ctx={}",
                        "render_block core/list-item",
                        "render_block core/list",
                        "render_block core/list-item",
                        "render_block core/list");
    }

    @Test
    void usesContextStaysOnTheInstance() {
        Pipeline pipeline =
                TestBlocks.pipelineWithCoreTypes(List.of(ctx()), List.of(recording()), RenderBudget.DEFAULTS);
        render(
                pipeline,
                para("{\"content\":{\"source\":\"qw/ctx\"}}", "Saved")
                        + para("{\"align\":{\"source\":\"qw/ctx\"}}", "Saved"),
                TestBlocks.Context.of(370, "post"));
        // the bound paragraph's context gains postId (not the key no block has); its unbound neighbour's stays empty
        assertThat(log)
                .containsExactly(
                        "render_block core/paragraph parsed={\"metadata\":{\"bindings\":{\"content\":{\"source\":"
                                + "\"qw/ctx\"}}}} instance={\"metadata\":{\"bindings\":{\"content\":{\"source\":"
                                + "\"qw/ctx\"}}},\"dropCap\":false,\"content\":\"ctx={\\\"postId\\\":370}\"}"
                                + " ctx={\"postId\":370}",
                        "render_block core/paragraph parsed={\"metadata\":{\"bindings\":{\"align\":{\"source\":"
                                + "\"qw/ctx\"}}}} instance={\"metadata\":{\"bindings\":{\"align\":{\"source\":"
                                + "\"qw/ctx\"}}},\"dropCap\":false} ctx={}");
    }

    @Test
    void bindingsAddedByADataFilterCount() {
        BlockDataFilter addsBinding = (parsed, source, parent, scope) -> "core/post-date".equals(parsed.name())
                ? parsed.withAttribute(
                        "metadata",
                        TestBlocks.object("{\"bindings\":{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":"
                                + "\"From filter\"}}}}"))
                : parsed;
        Pipeline pipeline =
                TestBlocks.pipelineWithCoreTypes(List.of(echo()), List.of(addsBinding), RenderBudget.DEFAULTS);
        assertThat(render(pipeline, "<!-- wp:post-date {\"datetime\":\"saved\"} /-->"))
                .isEqualTo("<time ctx='{}'>\"From filter\"</time>");
    }

    @Test
    void defaultExpands() {
        // a stand-in for the pattern overrides source: the values one pattern's overrides give its image
        Source overrides = new Source("core/pattern-overrides", List.of("pattern/overrides"), call -> {
            Map<String, String> values =
                    Map.of("url", "https://e.com/over.png", "alt", "Over alt", "caption", "Over cap");
            return BindingValue.text(values.get(call.attribute()));
        });
        Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(
                List.of(overrides, echo(), logging()), List.of(recording()), RenderBudget.DEFAULTS);
        render(
                pipeline,
                "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"__default\":{\"source\":"
                        + "\"core/pattern-overrides\"},\"url\":{\"source\":\"core/post-meta\",\"args\":{\"key\":"
                        + "\"nosuch\"}}},\"name\":\"Pic\"}} --><figure class=\"wp-block-image size-full\"><img "
                        + "src=\"http://example.org/old.png\" alt=\"Old alt\" class=\"wp-image-7\" title=\"Old title\"/>"
                        + "</figure><!-- /wp:image -->");
        // WordPress: the bindings are rebuilt in the supported order, the explicit url binding kept (its source is
        // not registered here, as the post's meta has no such key there: no value), __default dropped
        assertThat(log)
                .containsExactly("render_block core/image parsed={\"id\":7,\"sizeSlug\":\"full\",\"metadata\":"
                        + "{\"bindings\":{\"__default\":{\"source\":\"core/pattern-overrides\"},\"url\":{\"source\":"
                        + "\"core/post-meta\",\"args\":{\"key\":\"nosuch\"}}},\"name\":\"Pic\"}} instance={\"id\":7,"
                        + "\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"id\":{\"source\":"
                        + "\"core/pattern-overrides\"},\"url\":{\"source\":\"core/post-meta\",\"args\":{\"key\":"
                        + "\"nosuch\"}},\"title\":{\"source\":\"core/pattern-overrides\"},\"alt\":{\"source\":"
                        + "\"core/pattern-overrides\"},\"caption\":{\"source\":\"core/pattern-overrides\"}},\"name\":"
                        + "\"Pic\"},\"alt\":\"Over alt\",\"isDecorative\":false,\"caption\":\"Over cap\"} ctx={}");

        // a __default of another source is an ordinary binding nobody supports; a quote supports nothing: neither
        // block's metadata is expanded, and no source is called
        log.clear();
        Pipeline metadataOnly = TestBlocks.pipelineWithCoreTypes(
                List.of(overrides, logging()),
                List.<Object>of((BlockOutputFilter) (content, parsed, block, scope) -> {
                    log.add(parsed.name() + " " + block.attributes().get("metadata") + " "
                            + block.attributes().has("content")
                            + block.attributes().has("citation"));
                    return content;
                }),
                RenderBudget.DEFAULTS);
        render(
                metadataOnly,
                "<!-- wp:quote {\"metadata\":{\"bindings\":{\"__default\":{\"source\":\"core/pattern-overrides\"}},"
                        + "\"name\":\"Q\"}} --><blockquote class=\"wp-block-quote\"><cite>Old</cite></blockquote>"
                        + "<!-- /wp:quote --><!-- wp:paragraph {\"metadata\":{\"bindings\":{\"__default\":{\"source\":"
                        + "\"qw/log\",\"args\":{\"v\":\"Y\"}}},\"name\":\"P\"}} --><p>Original P</p><!-- /wp:paragraph -->");
        assertThat(log)
                .containsExactly(
                        "core/quote {\"bindings\":{\"__default\":{\"source\":\"core/pattern-overrides\"}},\"name\":"
                                + "\"Q\"} falsefalse",
                        "core/paragraph {\"bindings\":{\"__default\":{\"source\":\"qw/log\",\"args\":{\"v\":\"Y\"}}},"
                                + "\"name\":\"P\"} falsefalse");
    }

    @Test
    void fatalShapedValuesKeepTheSavedValue() {
        Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(List.of(echo(), list(), throwing(), throwingChecked()));
        String markup = postDate("{\"datetime\":{\"source\":\"qw/list\"}}")
                + postDate("{\"datetime\":{\"source\":\"qw/throw\"}}")
                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":[\"a\"]}}}")
                + postDate("{\"datetime\":{\"source\":\"qw/echo\",\"args\":{\"v\":{\"a\":1}}}}")
                + para("{\"content\":{\"source\":\"qw/throw\"}}", "Saved");
        String expected = "<time ctx='{}'>\"saved\"</time>".repeat(4) + "<p class=\"wp-block-paragraph\">Saved</p>";
        // WordPress fails the page on each of these; QuarkWord keeps the saved value and warns once per request
        assertThat(render(pipeline, markup)).isEqualTo(expected);
        assertThat(bindingWarnings())
                .containsExactly("QuarkWord: the block bindings source qw/list gave a list for core/post-date datetime,"
                        + " which WordPress cannot render: the saved value stays (further such bindings in this request"
                        + " are not reported)");
        // the next request warns again
        assertThat(render(pipeline, postDate("{\"datetime\":{\"source\":\"qw/throw\"}}")))
                .isEqualTo("<time ctx='{}'>\"saved\"</time>");
        assertThat(bindingWarnings()).hasSize(2);
        assertThat(bindingWarnings().get(1))
                .startsWith("QuarkWord: the block bindings source qw/throw threw java.lang.IllegalStateException for"
                        + " core/post-date datetime");
        // the exception goes to the log as the warning's cause, with its stack trace; never into the page
        assertThat(warnings.get(warnings.size() - 1).getThrown()).hasMessage("boom");
        // a checked exception the source does not declare keeps the saved value too
        assertThat(render(pipeline, postDate("{\"datetime\":{\"source\":\"qw/io\"}}")))
                .isEqualTo("<time ctx='{}'>\"saved\"</time>");
        assertThat(bindingWarnings()).hasSize(3);
        assertThat(bindingWarnings().get(2))
                .startsWith("QuarkWord: the block bindings source qw/io threw java.io.IOException for"
                        + " core/post-date datetime");
        assertThat(budgetWarnings()).isEmpty();
    }

    @Test
    void topLevelBindingsCountAgainstTheOutputBudget() {
        AtomicInteger calls = new AtomicInteger();
        Source large = new Source("qw/large", List.of(), call -> {
            calls.incrementAndGet();
            return BindingValue.text("x".repeat(300));
        });
        Pipeline pipeline =
                TestBlocks.pipelineWithCoreTypes(List.of(large), List.of(), new RenderBudget(100_000, 1_000));
        String bound = postDate("{\"datetime\":{\"source\":\"qw/large\"}}");
        // ten top-level blocks bound to one 300-character value: the fourth takes the output to 1,200 of 1,000, so the
        // other six call no source and keep their saved value, under the budget's one warning
        String out = render(pipeline, bound.repeat(10));
        String value = "<time ctx='{}'>\"" + "x".repeat(300) + "\"</time>";
        assertThat(out).isEqualTo(value.repeat(4) + "<time ctx='{}'>\"saved\"</time>".repeat(6));
        assertThat(calls).hasValue(4);
        assertThat(budgetWarnings()).hasSize(1);
        assertThat(bindingWarnings()).isEmpty();
        // a new request has its own budget
        assertThat(render(pipeline, bound)).isEqualTo(value);
        assertThat(calls).hasValue(5);
    }

    @Test
    void contextKeysAreReadOnceAtStartUp() {
        List<String> keys = new ArrayList<>(List.of("postType"));
        Source changing = new Source(
                "qw/changing",
                keys,
                call -> BindingValue.text("ctx=" + call.block().context()));
        BlockOutputFilter context = (content, parsed, block, scope) -> {
            log.add(String.valueOf(block.context()));
            return content;
        };
        Pipeline pipeline =
                TestBlocks.pipelineWithCoreTypes(List.of(changing), List.of(context), RenderBudget.DEFAULTS);
        // the list the source answers changes after start-up: the keys read then stay
        keys.clear();
        keys.add("postId");
        render(pipeline, para("{\"content\":{\"source\":\"qw/changing\"}}", "Saved"), TestBlocks.Context.of(3, "post"));
        assertThat(log).containsExactly("{\"postType\":\"post\"}");
        // a source whose context keys cannot be read stops the start-up
        BlockBindingSource broken = new BlockBindingSource() {
            @Override
            public String name() {
                return "qw/broken";
            }

            @Override
            public String label() {
                return "Broken";
            }

            @Override
            public List<String> usesContext() {
                throw new IllegalStateException("no keys");
            }

            @Override
            public BindingValue value(BindingCall call) {
                return BindingValue.NONE;
            }
        };
        assertThatThrownBy(() -> BindingSources.of(List.of(broken)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("(qw/broken) failed to give its list of context keys")
                .hasRootCauseMessage("no keys");
        // a checked exception the source does not declare stops it the same way
        BlockBindingSource brokenChecked = new BlockBindingSource() {
            @Override
            public String name() {
                return "qw/broken-io";
            }

            @Override
            public String label() {
                return "Broken";
            }

            @Override
            public List<String> usesContext() {
                sneakyThrow(new java.io.IOException("no keys io"));
                return List.of();
            }

            @Override
            public BindingValue value(BindingCall call) {
                return BindingValue.NONE;
            }
        };
        assertThatThrownBy(() -> BindingSources.of(List.of(brokenChecked)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("(qw/broken-io) failed to give its list of context keys")
                .hasRootCauseInstanceOf(java.io.IOException.class);
    }

    @Test
    void bindingsAreSkippedPastTheBudget() {
        AtomicInteger calls = new AtomicInteger();
        Source counting = new Source("qw/count", List.of(), call -> {
            calls.incrementAndGet();
            return BindingValue.text("x");
        });
        Pipeline pipeline = TestBlocks.pipelineWithCoreTypes(List.of(counting), List.of(), new RenderBudget(5, 64));
        String out = render(
                pipeline,
                "<!-- wp:test/repeat -->" + postDate("{\"datetime\":{\"source\":\"qw/count\"}}")
                        + "<!-- /wp:test/repeat -->");
        // each item is a render started from inside a render, 25 characters: the third takes the output to 75 of 64,
        // so from the fourth on nothing renders and no source is called
        assertThat(out).isEqualTo("<time ctx='{}'>\"x\"</time>".repeat(3));
        assertThat(calls).hasValue(3);
    }

    @Test
    void sourceNamesAreCheckedAsWordPressRegistersThem() {
        BindingValue none = BindingValue.NONE;
        // WordPress's registry refuses upper case, a missing namespace and an underscore, and a second source of a name
        for (String bad : List.of("QW/x", "qwx", "qw/a_b", "/x", "qw/", "qw/a/b", "qw /x", "")) {
            assertThatThrownBy(() -> BindingSources.of(List.of(new Source(bad, List.of(), call -> none))))
                    .as(bad)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(Source.class.getName())
                    .hasMessageContaining("namespace/name");
        }
        assertThat(BindingSources.of(List.of(new Source("my-plugin/source-2", List.of(), call -> none)))
                        .find("my-plugin/source-2"))
                .isPresent();
        assertThatThrownBy(() -> BindingSources.of(
                        List.of(new Source("qw/h", List.of(), call -> none), new Source("qw/h", List.of(), c -> none))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("qw/h is given by more than one bean");
        assertThatThrownBy(() -> BindingSources.of(List.of(new BlockBindingSource() {
                    @Override
                    public String name() {
                        return "qw/l";
                    }

                    @Override
                    public String label() {
                        return " \t";
                    }

                    @Override
                    public BindingValue value(BindingCall call) {
                        return none;
                    }
                })))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("(qw/l) has no label");
        // names are case-sensitive and exact
        BindingSources sources = BindingSources.of(List.of(echo()));
        assertThat(sources.find("qw/echo")).isPresent();
        assertThat(sources.find("QW/ECHO")).isEmpty();
        assertThat(sources.find(null)).isEmpty();
    }

    @Test
    void argsAreWhatWordPressPasses() {
        assertThat(BlockBindings.args(TestBlocks.object("{\"v\":\"x\"}"))).hasToString("{\"v\":\"x\"}");
        assertThat(BlockBindings.args(TestBlocks.json("[\"pub\",5]", com.fasterxml.jackson.databind.JsonNode.class)))
                .hasToString("{\"0\":\"pub\",\"1\":5}");
        for (String shape : List.of("\"v\"", "5", "[]", "{}", "null", "true")) {
            ObjectNode args = BlockBindings.args(TestBlocks.json(shape, com.fasterxml.jackson.databind.JsonNode.class));
            assertThat(args).as(shape).isEmpty();
        }
        assertThat(BlockBindings.args(null)).isEmpty();
    }

    @Test
    void theSharedEmptyResultCannotBeChanged() {
        assertThatThrownBy(() -> BlockBindings.Computed.NONE.values().put("content", BindingValue.text("Leaked")))
                .as("one request must not leave a value in the result every request shares")
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(BlockBindings.Computed.NONE.isEmpty()).isTrue();
    }
}
