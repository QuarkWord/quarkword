package org.quarkword.it.theme;

import jakarta.ws.rs.Path;

/**
 * The probe of {@link ItTemplateProbeResource} for a site in a subdirectory: {@code /<site>/it/probe/...}. The request's
 * path binds that site (the network resolves the site from the path before any resource runs), so every call acts on
 * it; the path segment itself is not read. Test scaffolding, not part of any API.
 */
@Path("/{site}/it/probe")
public class ItTemplateProbeSiteResource extends ItTemplateProbeResource {}
