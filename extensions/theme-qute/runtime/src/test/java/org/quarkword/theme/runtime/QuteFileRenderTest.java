package org.quarkword.theme.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.qute.Engine;
import io.quarkus.qute.Template;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * What a theme Qute file's render gives when Qute fails: always a failure to log, never an exception or an error
 * reaching the request.
 */
class QuteFileRenderTest {

    private final Engine engine =
            Engine.builder().addDefaults().strictRendering(true).build();

    @Test
    void aRenderOutOfStackIsAFailure() throws InterruptedException {
        // as deep as a theme file may nest, rendered on a thread with a small stack
        String text = "{#for i in 1}".repeat(256) + "x" + "{/for}".repeat(256);
        Template template = engine.parse(text);
        AtomicReference<QuteFiles.Rendered> rendered = new AtomicReference<>();
        Thread small = new Thread(null, () -> rendered.set(QuteFiles.render(template, Map.of())), "small", 64 * 1024);
        small.start();
        small.join();
        assertThat(rendered.get()).isNotNull();
        assertThat(rendered.get().text()).isNull();
        assertThat(rendered.get().failure()).isEqualTo("the sections are nested too deeply to be rendered");
    }

    @Test
    void anExceptionOfTheDataIsAFailure() {
        Map<String, Object> data = new HashMap<>() {
            @Override
            public Object get(Object key) {
                throw new IllegalStateException("the data broke");
            }

            @Override
            public boolean containsKey(Object key) {
                return true;
            }
        };
        QuteFiles.Rendered rendered = QuteFiles.render(engine.parse("<p>{x}</p>"), data);
        assertThat(rendered.text()).isNull();
        assertThat(rendered.failure()).contains("the data broke");
    }

    @Test
    void aTemplateExceptionKeepsItsMessage() {
        QuteFiles.Rendered rendered = QuteFiles.render(engine.parse("<p>{nosuch}</p>"), Map.of());
        assertThat(rendered.text()).isNull();
        assertThat(rendered.failure()).contains("nosuch");
        assertThat(QuteFiles.render(engine.parse("<p>ok</p>"), Map.of()))
                .isEqualTo(new QuteFiles.Rendered("<p>ok</p>", null));
    }
}
