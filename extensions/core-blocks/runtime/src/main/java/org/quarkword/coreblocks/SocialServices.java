package org.quarkword.coreblocks;

import java.util.List;
import java.util.Optional;

/** The services of the social link block, as WordPress lists them: a name and an SVG icon for each service key. */
public interface SocialServices {

    /** The service's display name, such as {@code Mail} for {@code mail}. */
    Optional<String> name(String service);

    /** The service's SVG icon. */
    Optional<String> icon(String service);

    /** Every service key, in WordPress's order. */
    List<String> services();
}
