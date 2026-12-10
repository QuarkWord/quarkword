package org.quarkword.front.runtime;

import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Permalinks;
import org.quarkword.posts.PostSnapshot;

/** The password form of an application without the blocks-render module: the classic markup. */
@DefaultBean
@ApplicationScoped
public class ClassicFallbackPasswordForm implements FallbackPasswordForm {

    @Inject
    FrontUrls urls;

    @Inject
    Permalinks permalinks;

    @Override
    public String html(PostSnapshot post, boolean invalid) {
        return PasswordForm.html(post, urls.login(), permalinks.post(post), invalid);
    }
}
