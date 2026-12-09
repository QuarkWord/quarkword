package org.quarkword.it.coreblocks;

import io.quarkus.test.junit.QuarkusIntegrationTest;

/** The same tests against the packaged application: the JVM jar locally, the native executable in CI. */
@QuarkusIntegrationTest
class CoreBlocksAppIT extends CoreBlocksAppDbTest {}
