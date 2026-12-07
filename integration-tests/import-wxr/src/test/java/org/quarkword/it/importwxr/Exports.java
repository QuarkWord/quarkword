package org.quarkword.it.importwxr;

import java.util.UUID;

/** Small exports, written as WordPress 7.1.3 writes them, for the import tests. */
final class Exports {

    private Exports() {}

    /** A token that keeps a test's names and logins apart from every other run on the same database. */
    static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    /** An id no earlier run took: posts keep the export's ids where they are free. */
    static long freeId() {
        return 200_000L + (long) (Math.random() * 10_000_000L) * 4;
    }

    /** An export of {@code http://old.example.test} with these author blocks and items. */
    static String export(String authors, String... items) {
        StringBuilder export = new StringBuilder();
        export.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n")
                .append("<rss version=\"2.0\" xmlns:excerpt=\"http://wordpress.org/export/1.2/excerpt/\"")
                .append(" xmlns:content=\"http://purl.org/rss/1.0/modules/content/\"")
                .append(" xmlns:wfw=\"http://wellformedweb.org/CommentAPI/\"")
                .append(" xmlns:dc=\"http://purl.org/dc/elements/1.1/\"")
                .append(" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n")
                .append("<title>Old</title>\n<link>http://old.example.test</link>\n")
                .append("<wp:wxr_version>1.2</wp:wxr_version>\n")
                .append("<wp:base_site_url>http://old.example.test</wp:base_site_url>\n")
                .append("<wp:base_blog_url>http://old.example.test</wp:base_blog_url>\n")
                .append(authors);
        for (String item : items) {
            export.append(item).append('\n');
        }
        return export.append("</channel>\n</rss>\n").toString();
    }

    static String author(long id, String login) {
        return "<wp:author><wp:author_id>" + id + "</wp:author_id><wp:author_login>" + cdata(login)
                + "</wp:author_login><wp:author_email>" + cdata(login + "@example.test") + "</wp:author_email>"
                + "<wp:author_display_name>" + cdata(login) + "</wp:author_display_name>"
                + "<wp:author_first_name><![CDATA[]]></wp:author_first_name>"
                + "<wp:author_last_name><![CDATA[]]></wp:author_last_name></wp:author>\n";
    }

    /** A published post by {@code creator}, dated 2021-06-06 06:06:06; {@code more} goes into the item as it is. */
    static String post(long id, String creator, String title, String content, String more) {
        return "<item><title>" + cdata(title) + "</title><link>http://old.example.test/?p=" + id + "</link>"
                + "<dc:creator>" + cdata(creator) + "</dc:creator>"
                + "<guid isPermaLink=\"false\">http://old.example.test/?p=" + id + "</guid>"
                + "<description></description><content:encoded>" + cdata(content) + "</content:encoded>"
                + "<excerpt:encoded><![CDATA[]]></excerpt:encoded><wp:post_id>" + id + "</wp:post_id>"
                + "<wp:post_date><![CDATA[2021-06-06 06:06:06]]></wp:post_date>"
                + "<wp:post_date_gmt><![CDATA[2021-06-06 06:06:06]]></wp:post_date_gmt>"
                + "<wp:comment_status><![CDATA[open]]></wp:comment_status>"
                + "<wp:ping_status><![CDATA[open]]></wp:ping_status>"
                + "<wp:post_name>" + cdata("post-" + id) + "</wp:post_name><wp:status><![CDATA[publish]]></wp:status>"
                + "<wp:post_parent>0</wp:post_parent><wp:menu_order>0</wp:menu_order>"
                + "<wp:post_type><![CDATA[post]]></wp:post_type><wp:post_password><![CDATA[]]></wp:post_password>"
                + "<wp:is_sticky>0</wp:is_sticky>" + more + "</item>";
    }

    /** An attachment by {@code creator} whose file is at {@code url}, dated {@code date} (local and GMT). */
    static String attachment(long id, String creator, String title, String url, String date) {
        return "<item><title>" + cdata(title) + "</title><dc:creator>" + cdata(creator) + "</dc:creator>"
                + "<guid isPermaLink=\"false\">http://old.example.test/?attachment_id=" + id + "</guid>"
                + "<content:encoded><![CDATA[]]></content:encoded><excerpt:encoded><![CDATA[]]></excerpt:encoded>"
                + "<wp:post_id>" + id + "</wp:post_id><wp:post_date>" + cdata(date) + "</wp:post_date>"
                + "<wp:post_date_gmt>" + cdata(date) + "</wp:post_date_gmt>"
                + "<wp:comment_status><![CDATA[open]]></wp:comment_status>"
                + "<wp:ping_status><![CDATA[closed]]></wp:ping_status>"
                + "<wp:post_name>" + cdata("attachment-" + id) + "</wp:post_name>"
                + "<wp:status><![CDATA[inherit]]></wp:status><wp:post_parent>0</wp:post_parent>"
                + "<wp:menu_order>0</wp:menu_order><wp:post_type><![CDATA[attachment]]></wp:post_type>"
                + "<wp:attachment_url>" + cdata(url) + "</wp:attachment_url></item>";
    }

    static String meta(String key, String value) {
        return "<wp:postmeta><wp:meta_key>" + cdata(key) + "</wp:meta_key><wp:meta_value>" + cdata(value)
                + "</wp:meta_value></wp:postmeta>";
    }

    static String tag(String slug) {
        return "<category domain=\"post_tag\" nicename=\"" + slug + "\">" + cdata(slug) + "</category>";
    }

    static String cdata(String text) {
        return "<![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]>";
    }
}
