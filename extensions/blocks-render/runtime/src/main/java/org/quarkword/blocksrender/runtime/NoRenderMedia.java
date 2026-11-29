package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.RenderMedia;

/** The renderer's media access without the media module: there is no attachment, whatever is asked. */
@ApplicationScoped
@DefaultBean
public class NoRenderMedia implements RenderMedia {

    @Override
    public boolean present() {
        return false;
    }

    @Override
    public Optional<AttachmentView> attachment(long id) {
        return Optional.empty();
    }

    @Override
    public Map<Long, AttachmentView> attachments(Collection<Long> ids) {
        Objects.requireNonNull(ids, "ids");
        return Map.of();
    }

    @Override
    public String attachmentImage(long id, ImageSize size, Map<String, String> attr, Map<String, String> loading) {
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(attr, "attr");
        Objects.requireNonNull(loading, "loading");
        return "";
    }
}
