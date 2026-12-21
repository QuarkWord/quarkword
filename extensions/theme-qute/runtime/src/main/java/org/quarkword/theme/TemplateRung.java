package org.quarkword.theme;

import java.util.List;

/**
 * One getter of WordPress's template ladder: its type ({@code 404}, {@code search}, {@code frontpage}, {@code home},
 * {@code privacypolicy}, {@code archive}, {@code taxonomy}, {@code attachment}, {@code single}, {@code page},
 * {@code singular}, {@code category}, {@code tag}, {@code author}, {@code date} or {@code index}) and the template
 * names it looks for, in order, as WordPress lists them ({@code page-about.php}, {@code page.php}). A name may hold
 * any text a stored slug or page template gives it; resolution decides what it finds.
 */
public record TemplateRung(String type, List<String> names) {

    public TemplateRung {
        names = List.copyOf(names);
    }
}
