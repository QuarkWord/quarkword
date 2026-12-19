package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;

/**
 * Test scaffolding, not part of any API: the render comparison's binding source {@code qw-test/echo}, the twin of the
 * one the WordPress side's must-use plugin registers on every request. It gives its arguments' {@code v} as PHP holds
 * the decoded JSON value (a text, a number or a boolean; a list or a map WordPress cannot write), and no value, so
 * that the saved value stays, when the arguments have no {@code v}.
 */
@ApplicationScoped
public class ProbeBindingSource implements BlockBindingSource {

    static final String NAME = "qw-test/echo";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String label() {
        return "Echo";
    }

    @Override
    public BindingValue value(BindingCall call) {
        ObjectNode args = call.args();
        return args.has("v") ? BindingValue.of(args.get("v")) : BindingValue.NONE;
    }
}
