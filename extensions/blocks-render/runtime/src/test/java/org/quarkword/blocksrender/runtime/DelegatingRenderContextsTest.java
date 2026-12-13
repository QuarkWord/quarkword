package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.quarkword.core.RenderContext;

/**
 * The render contexts that stand for the request's own (a REST render's, a loop item's) declare every method of
 * {@link RenderContext}, so that a method added to the interface later cannot fall back to its default unnoticed.
 */
class DelegatingRenderContextsTest {

    @Test
    void everyRenderContextMethodIsDeclared() throws Exception {
        for (String name : new String[] {
            PipelineBlockRendering.class.getName() + "$ServingRest", ScopeRenderChains.class.getName() + "$ItemContext"
        }) {
            Class<?> context = Class.forName(name);
            for (Method method : RenderContext.class.getMethods()) {
                if (Modifier.isStatic(method.getModifiers())) {
                    continue;
                }
                assertThat(Arrays.stream(context.getDeclaredMethods())
                                .anyMatch(declared -> declared.getName().equals(method.getName())
                                        && Arrays.equals(declared.getParameterTypes(), method.getParameterTypes())))
                        .as(name + " declares " + method.getName())
                        .isTrue();
            }
        }
    }
}
