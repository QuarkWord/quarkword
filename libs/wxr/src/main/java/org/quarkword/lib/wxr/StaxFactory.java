package org.quarkword.lib.wxr;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;

/**
 * The JDK's own StAX implementation, hardened: no DTDs, no external entities or DTD access, namespace aware,
 * not coalescing (text arrives in chunks, so value limits apply while reading), CDATA reported in chunks of at
 * most {@link #CDATA_CHUNK} chars.
 *
 * <p>DTD declarations are never read, so no entity other than the five predefined ones is ever expanded; a
 * reference to any other is a parse error (the pre-filter turns such references into text first). The JDK's
 * count limits on predefined references are lifted: since JDK 24 they stop a document after 100,000 references
 * such as {@code &amp;}, which real exports exceed. Names (of elements and attributes) may be
 * {@value #NAME_LENGTH} chars long, the JDK's own default, set here so it holds on every JDK: a longer one is a parse
 * error. WordPress's names are shorter than 30 chars, and the parser keeps the name of every open element. Elements may nest {@value #ELEMENT_DEPTH} deep: the JDK's own
 * limit is none up to JDK 24 and 100 since JDK 25, which an export's unknown markup can exceed; the parser keeps a
 * little state per open element, so a fixed limit keeps that bounded whatever the file's size.
 */
final class StaxFactory {

    static final int CDATA_CHUNK = 65_536;
    static final String CDATA_CHUNK_SIZE = "jdk.xml.cdataChunkSize";
    static final String REPORT_CDATA = "http://java.sun.com/xml/stream/properties/report-cdata-event";
    static final String MAX_GENERAL_ENTITY_SIZE = "jdk.xml.maxGeneralEntitySizeLimit";
    static final String TOTAL_ENTITY_SIZE = "jdk.xml.totalEntitySizeLimit";
    static final String MAX_NAME = "jdk.xml.maxXMLNameLimit";
    /** How long a name may be; longer is a parse error, so {@code MALFORMED} in lenient mode. */
    static final int NAME_LENGTH = 1_000;
    /** Held to {@link RepairingReader#MAX_ATTRIBUTES} by the pre-filter instead. */
    static final String MAX_ATTRIBUTES = "jdk.xml.elementAttributeLimit";

    static final String MAX_ELEMENT_DEPTH = "jdk.xml.maxElementDepth";
    /** How deep elements may nest; deeper is a parse error, so {@code MALFORMED} in lenient mode. */
    static final int ELEMENT_DEPTH = 10_000;
    /** The JDK's value for "no limit". */
    private static final int UNLIMITED = 0;

    private StaxFactory() {}

    static XMLInputFactory create() {
        return create(false);
    }

    /** {@code reportCdata}: report CDATA sections as CDATA events (tests compare the form WordPress writes). */
    static XMLInputFactory create(boolean reportCdata) {
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, Boolean.TRUE);
        factory.setProperty(XMLInputFactory.IS_COALESCING, Boolean.FALSE);
        factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, Boolean.TRUE);
        factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setProperty(CDATA_CHUNK_SIZE, CDATA_CHUNK);
        factory.setProperty(MAX_GENERAL_ENTITY_SIZE, UNLIMITED);
        factory.setProperty(TOTAL_ENTITY_SIZE, UNLIMITED);
        factory.setProperty(MAX_NAME, NAME_LENGTH);
        factory.setProperty(MAX_ATTRIBUTES, UNLIMITED);
        factory.setProperty(MAX_ELEMENT_DEPTH, ELEMENT_DEPTH);
        if (reportCdata) {
            factory.setProperty(REPORT_CDATA, Boolean.TRUE);
        }
        return factory;
    }
}
