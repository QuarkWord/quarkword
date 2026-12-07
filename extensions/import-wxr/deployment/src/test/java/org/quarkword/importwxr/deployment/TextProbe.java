package org.quarkword.importwxr.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.inject.Inject;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.quarkword.core.PostId;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.SaveFilters;

/**
 * Sees every text an import replaces, inside the transaction that replaces it and before it does, and runs what a
 * test set: a hook that throws fails that transaction. Everything else is passed on.
 */
@Decorator
@Priority(10)
public class TextProbe implements PostImports {

    private static volatile Consumer<PostId> hook = post -> {};

    @Inject
    @Delegate
    PostImports delegate;

    public static void whenTextReplaced(Consumer<PostId> hook) {
        TextProbe.hook = hook;
    }

    public static void reset() {
        hook = post -> {};
    }

    @Override
    public void replaceText(PostId post, String content, String excerpt) {
        hook.accept(post);
        delegate.replaceText(post, content, excerpt);
    }

    @Override
    public <T> T filtered(Supplier<T> work) {
        return delegate.filtered(work);
    }

    @Override
    public SaveFilters saveFilters() {
        return delegate.saveFilters();
    }

    @Override
    public int addMeta(PostId post, List<MetaEntry> entries, boolean skipIdentical) {
        return delegate.addMeta(post, entries, skipIdentical);
    }

    @Override
    public void replaceMeta(PostId post, String key, List<JsonNode> values) {
        delegate.replaceMeta(post, key, values);
    }

    @Override
    public void stick(PostId post) {
        delegate.stick(post);
    }

    @Override
    public void setParent(PostId post, PostId parent) {
        delegate.setParent(post, parent);
    }
}
