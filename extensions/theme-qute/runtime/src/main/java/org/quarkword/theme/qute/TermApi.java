package org.quarkword.theme.qute;

import io.quarkus.qute.RawString;

/** A term of the Qute API, as {@code PostApi.terms(taxonomy)} gives it. */
public interface TermApi {

    /**
     * The term's name as {@code esc_html($term->name)} prints it: WordPress stores a name with {@code &}, {@code <} and
     * {@code >} already written as references, which are not encoded again.
     */
    RawString name();

    /** The term's slug, plain text. */
    String slug();

    /** {@code get_term_link()}: the term's archive address, as {@code esc_url} writes it. */
    RawString link();
}
