package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;

/** A block bindings source bean whose name WordPress's registry would refuse stops the application at start-up. */
class BindingSourceNameDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
                    BindingSourceNameDbTest.class, UpperCase.class, Failures.class)
            .assertException(failure -> assertThat(Failures.messages(failure))
                    .contains("QuarkWord: the block bindings source " + UpperCase.class.getName()
                            + " has the name \"Acme/x\": a source name is namespace/name in lower-case letters, digits"
                            + " and hyphens"));

    @ApplicationScoped
    public static class UpperCase implements BlockBindingSource {

        @Override
        public String name() {
            return "Acme/x";
        }

        @Override
        public String label() {
            return "Upper case";
        }

        @Override
        public BindingValue value(BindingCall call) {
            return BindingValue.NONE;
        }
    }

    @Test
    void anInvalidNameStopsStartUp() {
        // assertException above checks the failure
    }
}
