package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocksrender.RenderMedia;

/** The renderer's media access without the media module: there is no attachment, whatever is asked. */
@ApplicationScoped
@DefaultBean
public class NoRenderMedia implements RenderMedia {

    @Override
    public boolean present() {
        return false;
    }
}
