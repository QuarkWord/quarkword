package org.quarkword.it.importwxr;

import jakarta.ws.rs.Path;

/**
 * The scaffolding of {@link ItSitesResource} for a site in a subdirectory: {@code /<site>/it/...}. The request's path
 * binds that site (the network resolves the site from the path before any resource runs), so every call acts on it;
 * the path segment itself is not read.
 */
@Path("/{site}/it")
public class ItSiteSitesResource extends ItSitesResource {}
