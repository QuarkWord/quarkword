package org.quarkword.lib.phpdate;

/**
 * Month, weekday and meridiem names, as WordPress's {@code WP_Locale} gives them to {@code wp_date}. Version 1.0 ships
 * en_US only ({@link #enUs()}); other locales implement this interface.
 */
public interface DateLocale {

    /** The month name, {@code month} 1 to 12: "January". */
    String month(int month);

    /** The abbreviated month name, {@code month} 1 to 12: "Jan". */
    String monthAbbrev(int month);

    /** The month name in the genitive case, for locales that decline month names; en_US gives {@link #month}. */
    String monthGenitive(int month);

    /** The weekday name, {@code isoDayOfWeek} 1 (Monday) to 7 (Sunday): "Monday". */
    String weekday(int isoDayOfWeek);

    /** The abbreviated weekday name, {@code isoDayOfWeek} 1 (Monday) to 7 (Sunday): "Mon". */
    String weekdayAbbrev(int isoDayOfWeek);

    /** The meridiem for the key "am", "pm", "AM" or "PM"; any other key is returned as it is. */
    String meridiem(String key);

    /** The en_US names, the ones WordPress uses without a translation. */
    static DateLocale enUs() {
        return EnUsLocale.INSTANCE;
    }
}
