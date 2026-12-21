package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;
import org.quarkword.theme.runtime.ThemeRecorder;

/** The index reaches the running application whole, however large its text, in parts the recorder can hold. */
class RecordedIndexTest {

    @Test
    void largeIndexIsRecordedInPartsAndReadBackWhole() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Name", "QWA Big \ud83d\ude00");
        headers.put("ThemeURI", "");
        headers.put("Template", "");
        String themeJson = "{\"version\":3,\"title\":\"" + "\ud83d\ude00".repeat(60_000) + "\"}";
        RecordedTheme big = new RecordedTheme(
                "qwa-big",
                "qwa-big",
                headers,
                false,
                "/srv/themes/qwa-big",
                List.of("style.css", "theme.json", "\u00e9.css"),
                List.of(30L, 240_020L, 0L),
                "templates",
                "parts",
                false,
                Optional.of(themeJson),
                Optional.empty(),
                Optional.of("screenshot.png"));
        RecordedTheme small = new RecordedTheme(
                "qwa-small",
                "qwa-big",
                Map.of(),
                true,
                "META-INF/quarkword/themes/qwa-small",
                List.of(),
                List.of(),
                "block-templates",
                "block-template-parts",
                true,
                Optional.empty(),
                Optional.of("{}"),
                Optional.empty());
        String json = new RecordedThemes(List.of(big, small), "qwa-small").toJson();

        List<String> parts = ThemeQuteProcessor.parts(json);

        assertThat(json.length()).isGreaterThan(65_535);
        assertThat(parts).allSatisfy(part -> assertThat(part.length()).isLessThanOrEqualTo(16_000));
        assertThat(parts)
                .allSatisfy(part -> assertThat(Character.isHighSurrogate(part.charAt(part.length() - 1)))
                        .isFalse());
        RecordedThemes read = new ThemeRecorder().themes(parts).get();
        assertThat(read.all()).containsExactly(big, small);
        assertThat(read.defaultStylesheet()).isEqualTo("qwa-small");
        assertThat(read.all().get(0).rawHeaders().keySet()).containsExactly("Name", "ThemeURI", "Template");
    }
}
