package org.quarkword.importwxr.deployment;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Small exports for the tests. */
public final class Exports {

    /** An export with one author, one category and one post. */
    public static final String ONE_ITEM = """
            <?xml version="1.0" encoding="UTF-8" ?>
            <rss version="2.0"
                xmlns:excerpt="http://wordpress.org/export/1.2/excerpt/"
                xmlns:content="http://purl.org/rss/1.0/modules/content/"
                xmlns:wfw="http://wellformedweb.org/CommentAPI/"
                xmlns:dc="http://purl.org/dc/elements/1.1/"
                xmlns:wp="http://wordpress.org/export/1.2/"
            >
            <channel>
                <title>One item</title>
                <link>http://old.example.test</link>
                <description>An export with one post</description>
                <language>en-US</language>
                <wp:wxr_version>1.2</wp:wxr_version>
                <wp:base_site_url>http://old.example.test</wp:base_site_url>
                <wp:base_blog_url>http://old.example.test</wp:base_blog_url>
                <wp:author><wp:author_id>1</wp:author_id><wp:author_login><![CDATA[admin]]></wp:author_login><wp:author_email><![CDATA[admin@example.test]]></wp:author_email><wp:author_display_name><![CDATA[Admin]]></wp:author_display_name><wp:author_first_name><![CDATA[]]></wp:author_first_name><wp:author_last_name><![CDATA[]]></wp:author_last_name></wp:author>
                <wp:category><wp:term_id>2</wp:term_id><wp:category_nicename><![CDATA[news]]></wp:category_nicename><wp:category_parent><![CDATA[]]></wp:category_parent><wp:cat_name><![CDATA[News]]></wp:cat_name></wp:category>
                <item>
                    <title><![CDATA[Hello]]></title>
                    <link>http://old.example.test/?p=100</link>
                    <pubDate>Mon, 06 Jan 2020 10:00:00 +0000</pubDate>
                    <dc:creator><![CDATA[admin]]></dc:creator>
                    <guid isPermaLink="false">http://old.example.test/?p=100</guid>
                    <description></description>
                    <content:encoded><![CDATA[<p>Hello</p>]]></content:encoded>
                    <excerpt:encoded><![CDATA[]]></excerpt:encoded>
                    <wp:post_id>100</wp:post_id>
                    <wp:post_date><![CDATA[2020-01-06 10:00:00]]></wp:post_date>
                    <wp:post_date_gmt><![CDATA[2020-01-06 10:00:00]]></wp:post_date_gmt>
                    <wp:post_modified><![CDATA[2020-01-06 10:00:00]]></wp:post_modified>
                    <wp:post_modified_gmt><![CDATA[2020-01-06 10:00:00]]></wp:post_modified_gmt>
                    <wp:comment_status><![CDATA[open]]></wp:comment_status>
                    <wp:ping_status><![CDATA[open]]></wp:ping_status>
                    <wp:post_name><![CDATA[hello]]></wp:post_name>
                    <wp:status><![CDATA[publish]]></wp:status>
                    <wp:post_parent>0</wp:post_parent>
                    <wp:menu_order>0</wp:menu_order>
                    <wp:post_type><![CDATA[post]]></wp:post_type>
                    <wp:post_password><![CDATA[]]></wp:post_password>
                    <wp:is_sticky>0</wp:is_sticky>
                    <category domain="category" nicename="news"><![CDATA[News]]></category>
                </item>
            </channel>
            </rss>
""";

    private Exports() {}

    /** Writes {@code text} to a new file under {@code target}, as an upload would leave it. */
    public static Path file(String text) {
        try {
            Path directory = Files.createDirectories(Path.of("target", "import-uploads"));
            return Files.writeString(directory.resolve(UUID.randomUUID() + ".xml"), text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
