package org.quarkword.blocksrender;

import jakarta.enterprise.util.Nonbinding;
import jakarta.inject.Qualifier;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Makes a {@link BlockOutputFilter} bean WordPress's {@code render_block_{name}} for the block names it lists
 * ({@code core/paragraph}, ...; {@code ""} names the free text between blocks). Such a bean runs only for those
 * blocks, after every plain output filter. It is a CDI qualifier, so the pipeline reads the names from the bean's
 * metadata; the names do not take part in injection resolution.
 */
@Qualifier
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER})
public @interface ForBlock {

    /** The block names, {@code namespace/name}; {@code ""} for free text. */
    @Nonbinding
    String[] value();
}
