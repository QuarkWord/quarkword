package org.quarkword.coreblocks.deployment;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * The log-in and log-out block's request, as a test sets it: the address as the front end gives it to the blocks
 * (slashed, as {@code wp_magic_quotes} leaves {@code REQUEST_URI}), the host the request named, its scheme, and a
 * logged-in user or none. One render is one request, through the page's {@code do_blocks}.
 */
final class LoginoutRequests {

    /** The host WordPress's runs name. */
    static final String HOST = "example.org";

    /** A request for {@code slashedUri} on {@code host} (none when null) over http or https, by a visitor or a user. */
    record Request(String slashedUri, String host, boolean secure, boolean loggedIn) {

        static Request visitor(String slashedUri) {
            return new Request(slashedUri, HOST, false, false);
        }

        static Request user(String slashedUri) {
            return new Request(slashedUri, HOST, false, true);
        }

        Request withHost(String value) {
            return new Request(slashedUri, value, secure, loggedIn);
        }

        /** The request without a host, as a render context that names none gives it. */
        Request withoutHost() {
            return new Request(slashedUri, null, secure, loggedIn);
        }

        Request overHttps() {
            return new Request(slashedUri, host, true, loggedIn);
        }
    }

    private LoginoutRequests() {}

    /** {@code markup} rendered on the calling thread as {@code request}, in a request of its own. */
    static String renderHere(Pipeline pipeline, TestMainQueries queries, Request request, String markup) {
        return CoreRenders.inRequestOnThisThread(scope -> {
                    if (request.loggedIn()) {
                        Arc.container()
                                .instance(CurrentIdentityAssociation.class)
                                .get()
                                .setIdentity(identity(UserId.of(501)));
                    }
                    queries.set(main(request.slashedUri()));
                    return pipeline.doBlocks(markup, context(request));
                })
                .html();
    }

    /** A main query that found nothing, for a request to {@code slashedUri}. */
    private static MainQuery main(String slashedUri) {
        return new MainQuery(
                List.of(), 0, 0, 0, 0, Set.of(), Optional.empty(), Map.of(), Optional.empty(), slashedUri, Map.of());
    }

    private static RenderContext context(Request request) {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public boolean secure() {
                return request.secure();
            }

            @Override
            public Optional<String> requestHost() {
                return Optional.ofNullable(request.host());
            }
        };
    }

    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }
}
