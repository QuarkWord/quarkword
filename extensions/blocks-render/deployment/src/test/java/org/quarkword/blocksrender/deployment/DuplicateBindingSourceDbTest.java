package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;

/** Two block bindings source beans of one name stop the application at start-up, naming both. */
class DuplicateBindingSourceDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
                    DuplicateBindingSourceDbTest.class, First.class, Second.class, Failures.class)
            .assertException(failure -> assertThat(Failures.messages(failure))
                    .contains("QuarkWord: the block bindings source name acme/greeting is given by more than one bean:")
                    .contains(First.class.getName())
                    .contains(Second.class.getName()));

    @ApplicationScoped
    public static class First implements BlockBindingSource {

        @Override
        public String name() {
            return "acme/greeting";
        }

        @Override
        public String label() {
            return "First";
        }

        @Override
        public BindingValue value(BindingCall call) {
            return BindingValue.text("one");
        }
    }

    @ApplicationScoped
    public static class Second extends First {

        @Override
        public String label() {
            return "Second";
        }
    }

    @Test
    void aDuplicateNameStopsStartUp() {
        // assertException above checks the failure
    }
}
