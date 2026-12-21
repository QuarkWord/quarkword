package org.quarkword.it.theme;

import jakarta.ws.rs.Path;

/**
 * The setup resource of {@link ItThemeSetupResource} for a site in a subdirectory: {@code /<site>/it/...}. The request's
 * path binds that site (the network resolves the site from the path before any resource runs), so every operation
 * acts on it; the path segment itself is not read.
 */
@Path("/{site}/it")
public class ItThemeSiteSetupResource extends ItThemeSetupResource {}
