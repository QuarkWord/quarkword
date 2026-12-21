package org.quarkword.theme.runtime;

import io.quarkus.runtime.annotations.Recorder;
import java.util.List;
import java.util.function.Supplier;

@Recorder
public class ThemeRecorder {

    /**
     * The installed themes, recorded at build time as the JSON text of {@link RecordedThemes#toJson}. The text comes in
     * consecutive parts, since one recorded string holds at most 65,535 characters.
     */
    public Supplier<RecordedThemes> themes(List<String> jsonParts) {
        return () -> RecordedThemes.fromJson(String.join("", jsonParts));
    }
}
