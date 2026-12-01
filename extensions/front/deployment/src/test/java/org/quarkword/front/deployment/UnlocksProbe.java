package org.quarkword.front.deployment;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.quarkword.core.PostId;
import org.quarkword.posts.PostPassCookie;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;

/** Whether {@link PostPassCookie} unlocks a post of the main site for the probing request: {@code true} or {@code false}. */
@Path("/probe-unlocks")
@Produces(MediaType.TEXT_PLAIN)
public class UnlocksProbe {

    @Inject
    PostPassCookie cookies;

    @Inject
    PostRepository posts;

    @GET
    @Path("/{id}")
    public String unlocked(@PathParam("id") long id, @HeaderParam("Cookie") List<String> cookieHeaders) {
        return Boolean.toString(cookies.unlocks(
                posts.findPost(TestData.MAIN, PostId.of(id))
                        .map(PostEntity::toSnapshot)
                        .orElseThrow(),
                cookieHeaders == null ? List.of() : cookieHeaders));
    }
}
