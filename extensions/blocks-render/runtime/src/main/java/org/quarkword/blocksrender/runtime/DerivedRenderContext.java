package org.quarkword.blocksrender.runtime;

import org.quarkword.core.RenderContext;

/**
 * A render context the shared chains derive from the request's outer one for a loop item or a block content pass: its
 * site, scheme, host and verdicts are the outer context's, so the scope never notes it as the outer context.
 */
interface DerivedRenderContext extends RenderContext {}
