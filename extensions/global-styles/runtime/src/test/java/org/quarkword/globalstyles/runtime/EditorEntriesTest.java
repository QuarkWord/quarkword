package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.EditorStyle;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;

/**
 * The block editor's global styles entries a site's styles keep per editor address, beside and apart from the front
 * styles they keep per page address, over QuarkWord's own parity themes; the values are the library's.
 */
class EditorEntriesTest {

    private static final String THEME = "qwgs-duotone";

    private static ResolvedStyles styles(AtomicLong kept, List<String> notified) {
        ThemeSourceSet sources = FrontStylesTest.own(THEME, FrontStylesTest.baseSupports());
        return ResolvedSiteStyles.of(
                SiteResolution.of(ThemeBundleTest.bundle(sources), Optional.empty(), false),
                true,
                false,
                DirectoryThemeSourceFiles.own(THEME),
                (siteUrl, front, characters) -> {
                    kept.set(characters);
                    notified.add("front " + siteUrl);
                },
                (siteUrl, warnings, characters) -> {
                    kept.set(characters);
                    notified.add("editor " + siteUrl);
                });
    }

    private static long characters(List<EditorStyle> entries) {
        long characters = 0;
        for (EditorStyle entry : entries) {
            characters += entry.css().length() + entry.type().length();
        }
        return characters;
    }

    @Test
    void editorEntriesAreKeptPerAddress() {
        AtomicLong kept = new AtomicLong();
        List<String> notified = new ArrayList<>();
        ResolvedStyles styles = styles(kept, notified);
        List<EditorStyle> first = styles.editorEntries("http://a.example");
        assertThat(first)
                .isEqualTo(GlobalStylesheet.editorEntries(
                                styles.mergedWithThemeFileUris("http://a.example"), styles.callerFacts())
                        .entries());
        assertThat(styles.editorEntries("http://a.example")).isSameAs(first);
        List<EditorStyle> second = styles.editorEntries("http://b.example");
        assertThat(second).isNotSameAs(first);
        styles.editorEntries("http://c.example");
        styles.editorEntries("http://d.example");
        // a used last but one; the fifth address drops b, the least recently used
        assertThat(styles.editorEntries("http://a.example")).isSameAs(first);
        styles.editorEntries("http://e.example");
        assertThat(styles.editorEntries("http://a.example")).isSameAs(first);
        assertThat(styles.editorEntries("http://b.example")).isNotSameAs(second).isEqualTo(second);
        assertThat(notified)
                .containsExactly(
                        "editor http://a.example",
                        "editor http://b.example",
                        "editor http://c.example",
                        "editor http://d.example",
                        "editor http://e.example",
                        "editor http://b.example");
    }

    @Test
    void editorAddressesDoNotEvictFrontAddresses() {
        AtomicLong kept = new AtomicLong();
        ResolvedStyles styles = styles(kept, new ArrayList<>());
        List<String> addresses =
                List.of("http://a.example", "http://b.example", "http://c.example", "http://d.example");
        List<FrontStyles> fronts = new ArrayList<>();
        List<List<EditorStyle>> editors = new ArrayList<>();
        for (String address : addresses) {
            fronts.add(styles.front(address));
            editors.add(styles.editorEntries(address));
        }
        for (int i = 0; i < addresses.size(); i++) {
            assertThat(styles.front(addresses.get(i))).isSameAs(fronts.get(i));
            assertThat(styles.editorEntries(addresses.get(i))).isSameAs(editors.get(i));
        }
        // an editor address past the four drops an editor address, never a page address's front styles
        styles.editorEntries("http://e.example");
        for (int i = 0; i < addresses.size(); i++) {
            assertThat(styles.front(addresses.get(i))).isSameAs(fronts.get(i));
        }
    }

    @Test
    void editorEntriesCountInTheEntryWeight() {
        AtomicLong kept = new AtomicLong();
        ResolvedStyles styles = styles(kept, new ArrayList<>());
        List<EditorStyle> editor = styles.editorEntries("http://a.example");
        long one = characters(editor);
        assertThat(one).isGreaterThan(1000);
        assertThat(kept.get()).isEqualTo(one);
        FrontStyles front = styles.front("http://a.example");
        long withFront = kept.get();
        assertThat(withFront).isEqualTo(one + front.characters());
        styles.editorEntries("http://b.example");
        assertThat(kept.get()).isEqualTo(withFront + one);
        for (String address : List.of("http://c.example", "http://d.example", "http://e.example")) {
            styles.editorEntries(address);
        }
        // four editor addresses are kept, whatever was dropped
        assertThat(kept.get()).isEqualTo(4 * one + front.characters());
        // the overload that counts only characters is told the same
        AtomicLong counted = new AtomicLong();
        ThemeSourceSet sources = FrontStylesTest.own(THEME, FrontStylesTest.baseSupports());
        ResolvedStyles counting = ResolvedSiteStyles.of(
                SiteResolution.of(ThemeBundleTest.bundle(sources), Optional.empty(), false),
                true,
                false,
                DirectoryThemeSourceFiles.own(THEME),
                counted::set);
        counting.editorEntries("http://a.example");
        assertThat(counted.get()).isEqualTo(one);
    }

    @Test
    void sharedStylesKeepNoEditorEntries() {
        List<Long> told = new ArrayList<>();
        ThemeSourceSet sources = FrontStylesTest.own(THEME, FrontStylesTest.baseSupports());
        ResolvedStyles shared = ResolvedSiteStyles.shared(
                SiteResolution.of(ThemeBundleTest.bundle(sources), Optional.empty(), false),
                true,
                false,
                DirectoryThemeSourceFiles.own(THEME),
                (siteUrl, front, characters) -> told.add(characters),
                (siteUrl, warnings, characters) -> told.add(characters));
        List<EditorStyle> first = shared.editorEntries("http://a.example");
        assertThat(shared.editorEntries("http://a.example")).isEqualTo(first).isNotSameAs(first);
        assertThat(told).containsExactly(0L, 0L);
    }
}
