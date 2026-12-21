package org.quarkword.core.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Without a theme module, no page template is offered. */
class NoPageTemplatesTest {

    @Test
    void offersNoPageTemplateToAnyPostType() {
        NoPageTemplates none = new NoPageTemplates();
        for (String type : new String[] {"page", "post", "attachment", "", null}) {
            assertThat(none.pageTemplates(type)).isEmpty();
        }
    }
}
