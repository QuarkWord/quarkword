package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.meta;
import static org.quarkword.coreblocks.deployment.BindingRequests.metaKey;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;

/**
 * {@code core/post-meta} keys that are PHP integers, on both databases, against WordPress 7.1.3's output for the same
 * registrations and meta. WordPress looks a key up in the type's registrations followed by every type's, merged by
 * {@code array_merge}, which numbers the integer keys 0, 1, … in that order, so an integer key finds the registration
 * of whichever integer key took its number. A key prints only when that registration and its own are shown in REST;
 * where WordPress prints a key that is not registered or not shown in REST, the saved value stays (core-blocks D87).
 */
class NumericMetaKeysDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NumericMetaKeysDbTest.class,
            NumericMetaKeysDbTest.IntegerKeys.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            BindingRequests.PidFilter.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    /**
     * The php runs' integer keys: {@code "2"} (not shown in REST), then {@code "3"} and {@code "5"} (shown) for every
     * type, and {@code "1"} (shown) for pages. {@code "1"} is not registered for posts.
     */
    @ApplicationScoped
    public static class IntegerKeys implements MetaKeyProvider {
        @Override
        public List<MetaKeyDefinition> metaKeys(PostTypes types) {
            return List.of(
                    key("2", "").build(),
                    key("3", "").showInRest().build(),
                    key("5", "").showInRest().build(),
                    key("1", "page").showInRest().build());
        }

        private static MetaKeyDefinition.Builder key(String key, String subtype) {
            return MetaKeyDefinition.builder(key)
                    .subtype(subtype)
                    .type("string")
                    .single();
        }
    }

    private void store(PostSnapshot post) throws Exception {
        fixtures.meta(post, "1", TextNode.valueOf("One"));
        fixtures.meta(post, "2", TextNode.valueOf("Two"));
        fixtures.meta(post, "3", TextNode.valueOf("Three"));
        fixtures.meta(post, "5", TextNode.valueOf("Five"));
    }

    @Test
    void onAPostEveryTypesIntegerKeysTakeTheNumbers() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Num", ""));
        store(post);
        StringBuilder markup = new StringBuilder();
        for (String key : List.of("\"0\"", "\"1\"", "\"2\"", "\"3\"", "\"5\"", "1")) {
            markup.append(paragraph(meta(key), "Saved " + key));
        }
        // WordPress: "2" takes 0, "3" 1 and "5" 2, so "1" and the number 1 find "3" and print One, "2" finds "5" and
        // prints Two, "3" and "5" find nothing and "0" is an empty key; "1" is not registered and "2" not shown in
        // REST, so they keep the saved value here (core-blocks D87)
        assertThat(requests.render(markup.toString(), Optional.of(post)))
                .isEqualTo(p("Saved \"0\"")
                        + p("Saved \"1\"")
                        + p("Saved \"2\"")
                        + p("Saved \"3\"")
                        + p("Saved \"5\"")
                        + p("Saved 1"));
    }

    @Test
    void onAPageThePagesOwnIntegerKeysComeFirst() throws Exception {
        PostSnapshot page = fixtures.create(PostFixtures.page("Num page", ""));
        store(page);
        StringBuilder markup = new StringBuilder();
        for (String key : List.of("\"1\"", "\"2\"", "\"3\"", "\"5\"", "1")) {
            markup.append(paragraph(meta(key), "Saved " + key));
        }
        // WordPress: the page's "1" takes 0, then "2" 1, "3" 2 and "5" 3: "1" finds "2" (not shown) and keeps the saved
        // value, "2" finds "3" and prints Two, "3" finds "5" and prints Three, "5" finds nothing; "2" is not shown in
        // REST, so it keeps the saved value here (core-blocks D87)
        assertThat(requests.render(markup.toString(), Optional.of(page)))
                .isEqualTo(p("Saved \"1\"") + p("Saved \"2\"") + p("Three") + p("Saved \"5\"") + p("Saved 1"));
        // the keys of text names are looked up by name, as before
        fixtures.meta(page, "pageonly", TextNode.valueOf("Page only"));
        assertThat(requests.render(paragraph(metaKey("pageonly"), "Saved"), Optional.of(page)))
                .isEqualTo(p("Page only"));
    }
}
