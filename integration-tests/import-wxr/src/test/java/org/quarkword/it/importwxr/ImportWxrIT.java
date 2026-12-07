package org.quarkword.it.importwxr;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;

/**
 * The same tests against the packaged application: the JVM jar locally, the native executable in CI. It runs in
 * production mode, so the provisioner gets its own client ({@link ImportProvisionerClient}). The test resources are
 * named again here, as test resources are looked up on the test class itself.
 */
@QuarkusIntegrationTest
@WithTestResource(ExportServer.class)
@WithTestResource(ImportProvisionerClient.class)
class ImportWxrIT extends ImportWxrDbTest {}
