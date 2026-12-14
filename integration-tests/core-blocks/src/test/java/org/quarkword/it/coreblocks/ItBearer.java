package org.quarkword.it.coreblocks;

import io.quarkus.security.AuthenticationFailedException;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.IdentityProvider;
import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.identity.request.BaseAuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Set;
import org.quarkword.core.UserId;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * Bearer tokens for the REST tests of this application, which has no identity provider: {@code Authorization: Bearer
 * it-<userId>} authenticates as that profile, any other bearer value fails, and a request without the header is left
 * to the other mechanisms (anonymous, or a preview session's cookie). Test code only: never part of the packaged
 * application.
 */
@ApplicationScoped
public class ItBearer implements HttpAuthenticationMechanism, IdentityProvider<ItBearer.Request> {

    private static final String SCHEME = "Bearer ";
    private static final String PREFIX = "it-";

    /** The bearer value of a request. */
    public static final class Request extends BaseAuthenticationRequest {

        private final String token;

        Request(String token) {
            this.token = token;
        }

        String token() {
            return token;
        }
    }

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext context, IdentityProviderManager identityProviderManager) {
        String header = context.request().getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return Uni.createFrom().nullItem();
        }
        return identityProviderManager.authenticate(new Request(header.substring(SCHEME.length())));
    }

    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext context) {
        return Uni.createFrom().item(new ChallengeData(401, "WWW-Authenticate", "Bearer"));
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of(Request.class);
    }

    @Override
    public int getPriority() {
        return DEFAULT_PRIORITY + 1000;
    }

    @Override
    public Class<Request> getRequestType() {
        return Request.class;
    }

    @Override
    public Uni<SecurityIdentity> authenticate(Request request, AuthenticationRequestContext context) {
        String token = request.token();
        if (token.startsWith(PREFIX)) {
            try {
                long id = Long.parseLong(token.substring(PREFIX.length()));
                if (id > 0) {
                    String subject = "user-" + id;
                    return Uni.createFrom()
                            .item(QuarkusSecurityIdentity.builder()
                                    .setPrincipal(new QuarkusPrincipal(subject))
                                    .addAttribute(
                                            QuarkWordPrincipal.ATTRIBUTE,
                                            new QuarkWordPrincipal(UserId.of(id), subject))
                                    .build());
                }
            } catch (NumberFormatException notAnId) {
                // falls through to the failure
            }
        }
        return Uni.createFrom().failure(new AuthenticationFailedException("invalid test token"));
    }
}
