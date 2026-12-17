package org.quarkword.coreblocks.deployment;

import java.util.List;

/**
 * WordPress's output for the playlists the tests render, as its php runs on {@code qwclassic} print it with directive
 * processing off: the markup given ({@code _IN}), the rendered markup ({@code _HTML}), the {@code core/playlist}
 * interactivity state as JSON ({@code _STATE}, {@code ""} for none), the script modules ({@code _MODULES}) and the
 * styles ({@code _STYLES}) queued; for the large cases the markup's length ({@code _IN_LENGTH}), the rendered markup's
 * length in bytes and its MD5 ({@code _LENGTH}, {@code _MD5}), and the length and MD5 of each state value
 * ({@code _STATE_FIELDS}, JSON).
 */
final class PlaylistExpected {

    private PlaylistExpected() {}

    /** two tracks with ids and one without, a javascript: source, an image, an artist and a length. */
    static final String TWO_TRACKS_IN =
            "{open}<!-- wp:playlist-track {\"id\":10,\"src\":\"https://example.org/a.mp3\",\"title\":\"Song <b>A<"
                    + "/b>\",\"artist\":\"Art\",\"album\":\"Alb\",\"length\":\"3:01\",\"image\":\"https://example.org/a.jpg"
                    + "\",\"imageAlt\":\"cover\"} /--><!-- wp:playlist-track {\"src\":\"https://example.org/b.mp3\",\"title"
                    + "\":\"No id\"} /--><!-- wp:playlist-track {\"id\":11,\"src\":\"javascript:alert(1)\"} /-->{close}";

    static final String TWO_TRACKS_HTML =
            "<figure {figure-context:playlist-1:2} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}<img class=\"wp-b"
                    + "lock-playlist-track__image\" src=\"https://example.org/a.jpg\" alt=\"cover\" />{title}Song &lt;b&gt;"
                    + "A&lt;/b&gt;</span><span class=\"wp-block-playlist-track__artist\">Art</span></span><span class=\"wp-"
                    + "block-playlist-track__length\"><span class=\"screen-reader-text\">Duration: </span>3:01</span>{play}"
                    + "{li}{track-context:1} {button}{unknown}{play}</ol></figure>";

    static final String TWO_TRACKS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://example.org/a.mp3\",\"tit"
                    + "le\":\"Song A\",\"artist\":\"Art\",\"album\":\"Alb\",\"image\":\"https://example.org/a.jpg\",\"image"
                    + "Alt\":\"cover\",\"ariaLabel\":\"Song A by Art from the album Alb\"},\"track-1\":{\"url\":\"\",{unkno"
                    + "wn}}}}}}";

    static final List<String> TWO_TRACKS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> TWO_TRACKS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** a playlist with no tracks. */
    static final String NO_TRACKS_IN = "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><ol>{close}";

    static final String NO_TRACKS_HTML = "";

    static final String NO_TRACKS_STATE = "";

    static final List<String> NO_TRACKS_MODULES = List.of();

    static final List<String> NO_TRACKS_STYLES = List.of();

    /** aria labels and text fields. */
    static final String TEXTS_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"T\",\"artist\":\""
                    + "A\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"T\",\"album\":"
                    + "\"B\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"artist\":\"A\",\"album"
                    + "\":\"B\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"  \",\"ar"
                    + "tist\":\" \",\"album\":\" \"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\","
                    + "\"title\":\"<i>x</i> &amp; y \\\"q\\\" \\u0027s\\u0027\",\"artist\":\"<b>a</b>&\",\"album\":\"<scrip"
                    + "t>z</script>w\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"0"
                    + "\",\"artist\":\"0\",\"album\":\"0\"} /-->{close}";

    static final String TEXTS_HTML =
            "<figure {figure-context:playlist-1:6} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}T</span><s"
                    + "pan class=\"wp-block-playlist-track__artist\">A</span></span>{play}{li}{track-context:1} {button}{ti"
                    + "tle}T</span></span>{play}{li}{track-context:2} {button}{title}Unknown title</span><span class=\"wp-b"
                    + "lock-playlist-track__artist\">A</span></span>{play}{li}{track-context:3} {button}{title}  </span><sp"
                    + "an class=\"wp-block-playlist-track__artist\"> </span></span>{play}{li}{track-context:4} {button}{tit"
                    + "le}&lt;i&gt;x&lt;/i&gt; &amp; y &quot;q&quot; &#039;s&#039;</span><span class=\"wp-block-playlist-tr"
                    + "ack__artist\">&lt;b&gt;a&lt;/b&gt;&amp;</span></span>{play}{li}{track-context:5} {button}{unknown}{p"
                    + "lay}</ol></figure>";

    static final String TEXTS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"T\",\"artist\":\"A\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"T\"},\"track-"
                    + "1\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"T\",\"artist\":\"\",\"album\":\"B\",\"image\":\"\","
                    + "\"imageAlt\":\"\",\"ariaLabel\":\"T\"},\"track-2\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"Unkn"
                    + "own title\",\"artist\":\"A\",\"album\":\"B\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknow"
                    + "n title by A from the album B\"},\"track-3\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"\",\"artis"
                    + "t\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"by   from the album\"},\"tr"
                    + "ack-4\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"x &amp; y \\\"q\\\" 's'\",\"artist\":\"a&\",\"a"
                    + "lbum\":\"w\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"x &amp; y \\\"q\\\" 's' by a& from the"
                    + " album w\"},\"track-5\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"Unknown title\",\"artist\":\"0"
                    + "\",\"album\":\"0\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"}}}}}";

    static final List<String> TEXTS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> TEXTS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** showArtists and showImages off. */
    static final String CONTEXT_OFF_IN =
            "<!-- wp:playlist {\"showArtists\":false,\"showImages\":false} --><figure class=\"wp-block-playlist\""
                    + "><ol class=\"wp-block-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org"
                    + "/a.mp3\",\"title\":\"T\",\"artist\":\"A\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"x\",\"len"
                    + "gth\":\"1:00\"} /-->{close}";

    static final String CONTEXT_OFF_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}T</span><s"
                    + "pan class=\"wp-block-playlist-track__artist\">A</span></span><span class=\"wp-block-playlist-track__"
                    + "length\"><span class=\"screen-reader-text\">Duration: </span>1:00</span>{play}</ol></figure>";

    static final String CONTEXT_OFF_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"T\",\"artist\":\"A\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"x\",\"ariaLab"
                    + "el\":\"T\"}}}}}";

    static final List<String> CONTEXT_OFF_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CONTEXT_OFF_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** context casts. */
    static final String CONTEXT_CASTS_IN =
            "<!-- wp:playlist {\"showArtists\":\"0\",\"showImages\":0} --><figure class=\"wp-block-playlist\"><ol"
                    + " class=\"wp-block-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.m"
                    + "p3\",\"title\":\"T\",\"artist\":\"A\",\"image\":\"https://e.org/i.jpg\"} /-->{close}<!-- wp:playlist"
                    + " {\"showArtists\":\"\",\"showImages\":\"x\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-b"
                    + "lock-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title"
                    + "\":\"T\",\"artist\":\"A\",\"image\":\"https://e.org/i.jpg\"} /-->{close}";

    static final String CONTEXT_CASTS_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}T</span><s"
                    + "pan class=\"wp-block-playlist-track__artist\">A</span></span>{play}</ol></figure><figure {figure-con"
                    + "text:playlist-2:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class"
                    + "=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}<img class=\"wp-block-playlist-track"
                    + "__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{title}T</span><span class=\"wp-block-playlist-trac"
                    + "k__artist\">A</span></span>{play}</ol></figure>";

    static final String CONTEXT_CASTS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"T\",\"artist\":\"A\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabe"
                    + "l\":\"T\"}}},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"T"
                    + "\",\"artist\":\"A\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\""
                    + ":\"T\"}}}}}";

    static final List<String> CONTEXT_CASTS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CONTEXT_CASTS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** playlist attributes. */
    static final String ATTRIBUTES_IN =
            "<!-- wp:playlist {\"waveformStyle\":\"mirror\",\"showPlayButtonArtwork\":true,\"order\":\"desc\",\"s"
                    + "howTracklist\":false,\"showNumbers\":false,\"showTrackLength\":false,\"type\":\"video\",\"caption\":"
                    + "\"Cap\",\"waveformColor\":\"red\",\"waveformGradient\":\"g\",\"waveformBackgroundColor\":\"b\",\"wav"
                    + "eformBackgroundGradient\":\"bg\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playli"
                    + "st__tracklist\">{tid}{close}";

    static final String ATTRIBUTES_HTML =
            "<figure data-wp-context=\"{&quot;playlistId&quot;:&quot;playlist-1&quot;,&quot;currentId&quot;:&quot"
                    + ";track-0&quot;,&quot;isPlaying&quot;:false,&quot;tracks&quot;:[&quot;track-0&quot;],&quot;waveformSt"
                    + "yle&quot;:&quot;mirror&quot;,&quot;showPlayButtonArtwork&quot;:true,&quot;labelPauseTrack&quot;:&quo"
                    + "t;Pause&quot;,&quot;labelSelectTrack&quot;:&quot;Play&quot;}\" data-wp-interactive=\"core/playlist\""
                    + " class=\"wp-block-playlist\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-"
                    + "color=\"red\" data-waveform-player-gradient=\"g\" data-waveform-player-background-color=\"b\" data-w"
                    + "aveform-player-background-gradient=\"bg\"{wave-end}<ol class=\"wp-block-playlist__tracklist\">{li}{t"
                    + "rack-context:0} {button}{unknown}{play}</ol></figure>";

    static final String ATTRIBUTES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> ATTRIBUTES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> ATTRIBUTES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** order desc with three tracks. */
    static final String ORDER_IN =
            "<!-- wp:playlist {\"order\":\"desc\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-pl"
                    + "aylist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"one"
                    + "\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"two\"} /--><!--"
                    + " wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"three\"} /-->{close}";

    static final String ORDER_HTML =
            "<figure {figure-context:playlist-1:3} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}one</span>"
                    + "</span>{play}{li}{track-context:1} {button}{title}two</span></span>{play}{li}{track-context:2} {butt"
                    + "on}{title}three</span></span>{play}</ol></figure>";

    static final String ORDER_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"one\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"one\"},\"tra"
                    + "ck-1\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"two\",\"artist\":\"\",\"album\":\"\",\"image\":"
                    + "\"\",\"imageAlt\":\"\",\"ariaLabel\":\"two\"},\"track-2\":{\"url\":\"https://e.org/a.mp3\",\"title\""
                    + ":\"three\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"three\"}}"
                    + "}}}";

    static final List<String> ORDER_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> ORDER_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** src schemes. */
    static final String SOURCES_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"src\":\"http://e.org/a b.mp"
                    + "3\"} /--><!-- wp:playlist-track {\"id\":2,\"src\":\"/rel/a.mp3\"} /--><!-- wp:playlist-track {\"id\""
                    + ":3,\"src\":\"a.mp3\"} /--><!-- wp:playlist-track {\"id\":4,\"src\":\"data:audio/mp3,xx\"} /--><!-- w"
                    + "p:playlist-track {\"id\":5,\"src\":\"ftp://e.org/a\"} /--><!-- wp:playlist-track {\"id\":6} /--><!--"
                    + " wp:playlist-track {\"id\":7,\"src\":\"https://e.org/a\\\"b<c>.mp3?x=1&y=2\"} /--><!-- wp:playlist-t"
                    + "rack {\"id\":8,\"src\":\"JaVaScRiPt:x\"} /--><!-- wp:playlist-track {\"id\":9,\"src\":\"https://e.or"
                    + "g/x\\u0000y\"} /--><!-- wp:playlist-track {\"id\":10,\"src\":\"//e.org/a\"} /-->{close}";

    static final String SOURCES_HTML =
            "<figure {figure-context:playlist-1:10} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}{"
                    + "li}{track-context:1} {button}{unknown}{play}{li}{track-context:2} {button}{unknown}{play}{li}{track-"
                    + "context:3} {button}{unknown}{play}{li}{track-context:4} {button}{unknown}{play}{li}{track-context:5}"
                    + " {button}{unknown}{play}{li}{track-context:6} {button}{unknown}{play}{li}{track-context:7} {button}{"
                    + "unknown}{play}{li}{track-context:8} {button}{unknown}{play}{li}{track-context:9} {button}{unknown}{p"
                    + "lay}</ol></figure>";

    static final String SOURCES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"http://e.org/a%20b.mp3\",{unknown"
                    + "}},\"track-1\":{\"url\":\"/rel/a.mp3\",{unknown}},\"track-2\":{\"url\":\"http://a.mp3\",{unknown}},"
                    + "\"track-3\":{\"url\":\"\",{unknown}},\"track-4\":{\"url\":\"ftp://e.org/a\",{unknown}},\"track-5\":{"
                    + "\"url\":\"\",{unknown}},\"track-6\":{\"url\":\"https://e.org/abc.mp3?x=1&#038;y=2\",{unknown}},\"tra"
                    + "ck-7\":{\"url\":\"\",{unknown}},\"track-8\":{\"url\":\"https://e.org/xy\",{unknown}},\"track-9\":{\""
                    + "url\":\"//e.org/a\",{unknown}}}}}}";

    static final List<String> SOURCES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> SOURCES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** images. */
    static final String IMAGES_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"image\":\"javascript:x\",\""
                    + "imageAlt\":\"a\\\"b<c>\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"ima"
                    + "ge\":\"https://e.org/i\\\"x.jpg\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp"
                    + "3\",\"imageAlt\":\"only alt\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\","
                    + "\"image\":\"\",\"imageAlt\":\"\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3"
                    + "\",\"image\":\"rel/i.jpg\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"i"
                    + "mage\":\"0\"} /-->{close}";

    static final String IMAGES_HTML =
            "<figure {figure-context:playlist-1:6} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}<img class=\"wp-b"
                    + "lock-playlist-track__image\" src=\"\" alt=\"a&quot;b&lt;c&gt;\" />{unknown}{play}{li}{track-context:"
                    + "1} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/ix.jpg\" alt=\"\" />{un"
                    + "known}{play}{li}{track-context:2} {button}{unknown}{play}{li}{track-context:3} {button}{unknown}{pla"
                    + "y}{li}{track-context:4} {button}<img class=\"wp-block-playlist-track__image\" src=\"http://rel/i.jpg"
                    + "\" alt=\"\" />{unknown}{play}{li}{track-context:5} {button}{unknown}{play}</ol></figure>";

    static final String IMAGES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"a\\\"b\",\"ariaLabel"
                    + "\":\"Unknown title\"},\"track-1\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"Unknown title\",\"art"
                    + "ist\":\"\",\"album\":\"\",\"image\":\"https://e.org/ix.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unkno"
                    + "wn title\"},\"track-2\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"Unknown title\",\"artist\":\"\""
                    + ",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"only alt\",\"ariaLabel\":\"Unknown title\"},\"track-3"
                    + "\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-4\":{\"url\":\"https://e.org/a.mp3\",\"title"
                    + "\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"http://rel/i.jpg\",\"imageAlt\":\"\""
                    + ",\"ariaLabel\":\"Unknown title\"},\"track-5\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"Unknown t"
                    + "itle\",\"artist\":\"\",\"album\":\"\",\"image\":\"http://0\",\"imageAlt\":\"\",\"ariaLabel\":\"Unkno"
                    + "wn title\"}}}}}";

    static final List<String> IMAGES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> IMAGES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** lengths. */
    static final String LENGTHS_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"length\":\"0\"} /--><!-- wp"
                    + ":playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"length\":\"\"} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"length\":\"<b>3</b>\"} /--><!-- wp:playlist-track {\"i"
                    + "d\":1,\"src\":\"https://e.org/a.mp3\",\"length\":\"  \"} /--><!-- wp:playlist-track {\"id\":1,\"src"
                    + "\":\"https://e.org/a.mp3\",\"length\":\"1:02:03\"} /-->{close}";

    static final String LENGTHS_HTML =
            "<figure {figure-context:playlist-1:5} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}{l"
                    + "i}{track-context:1} {button}{unknown}{play}{li}{track-context:2} {button}{unknown}<span class=\"wp-b"
                    + "lock-playlist-track__length\"><span class=\"screen-reader-text\">Duration: </span>&lt;b&gt;3&lt;/b&g"
                    + "t;</span>{play}{li}{track-context:3} {button}{unknown}<span class=\"wp-block-playlist-track__length"
                    + "\"><span class=\"screen-reader-text\">Duration: </span>  </span>{play}{li}{track-context:4} {button}"
                    + "{unknown}<span class=\"wp-block-playlist-track__length\"><span class=\"screen-reader-text\">Duration"
                    + ": </span>1:02:03</span>{play}</ol></figure>";

    static final String LENGTHS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}},"
                    + "\"track-1\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-2\":{\"url\":\"https://e.org/a.mp3\""
                    + ",{unknown}},\"track-3\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-4\":{\"url\":\"https://e"
                    + ".org/a.mp3\",{unknown}}}}}}";

    static final List<String> LENGTHS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> LENGTHS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** content without a figure. */
    static final String NO_FIGURE_IN =
            "<!-- wp:playlist --><div class=\"wp-block-playlist\"><ol>{tid}</ol></div><!-- /wp:playlist -->";

    static final String NO_FIGURE_HTML = "<div class=\"wp-block-playlist\"><ol>{li}{button}{unknown}{play}</ol></div>";

    static final String NO_FIGURE_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> NO_FIGURE_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> NO_FIGURE_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** no content at all. */
    static final String NO_CONTENT_IN = "<!-- wp:playlist -->{tid}<!-- /wp:playlist -->";

    static final String NO_CONTENT_HTML = "{li}{button}{unknown}{play}";

    static final String NO_CONTENT_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> NO_CONTENT_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> NO_CONTENT_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** figure shapes. */
    static final String FIGURE_SHAPES_IN =
            "<!-- wp:playlist --><p>lead</p><FIGURE class=\"x\" data-a=\">\"><ol class=\"wp-block-playlist__track"
                    + "list\">{tid}</ol></FIGURE><!-- /wp:playlist --><!-- wp:playlist --><figurex><figure><ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{tid}</ol></figure></figurex><!-- /wp:playlist --><!-- wp:playlist --><fi"
                    + "gure><ol class=\"wp-block-playlist__tracklist\">{tid}</ol></figure><figure class=\"second\"></figure"
                    + "><!-- /wp:playlist --><!-- wp:playlist --><figure\nclass=\"nl\"><ol class=\"wp-block-playlist__track"
                    + "list\">{tid}{close}<!-- wp:playlist --><figure/><ol class=\"wp-block-playlist__tracklist\">{tid}</ol"
                    + "><!-- /wp:playlist -->";

    static final String FIGURE_SHAPES_HTML =
            "<p>lead</p><FIGURE {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"x\" d"
                    + "ata-a=\">\"><ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}"
                    + "</ol></FIGURE><figurex>{wave}<figure {figure-context:playlist-2:1} data-wp-interactive=\"core/playli"
                    + "st\"><ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></"
                    + "figure></figurex><figure {figure-context:playlist-3:1} data-wp-interactive=\"core/playlist\">{wave}<"
                    + "ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure"
                    + "><figure class=\"second\"></figure><figure {figure-context:playlist-4:1} data-wp-interactive=\"core/"
                    + "playlist\"\nclass=\"nl\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {but"
                    + "ton}{unknown}{play}</ol></figure><figure {figure-context:playlist-5:1} data-wp-interactive=\"core/pl"
                    + "aylist\"/>{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{p"
                    + "lay}</ol>";

    static final String FIGURE_SHAPES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-3"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-4\":{\"tracks\""
                    + ":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-5\":{\"tracks\":{\"track-0\":"
                    + "{\"url\":\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> FIGURE_SHAPES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> FIGURE_SHAPES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** figure already has the directives. */
    static final String FIGURE_ATTRIBUTES_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\" data-wp-context=\"{&quot;x&quot;:1}\" data-w"
                    + "p-interactive=\"other\" id=\"an\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}";

    static final String FIGURE_ATTRIBUTES_HTML =
            "<figure class=\"wp-block-playlist\" {figure-context:playlist-1:1} data-wp-interactive=\"core/playlis"
                    + "t\" id=\"an\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknow"
                    + "n}{play}</ol></figure>";

    static final String FIGURE_ATTRIBUTES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> FIGURE_ATTRIBUTES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> FIGURE_ATTRIBUTES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** two playlists and a search. */
    static final String BETWEEN_SEARCH_IN = "{open}{tid}{close}<!-- wp:search /-->{open}{tid}{tid}{close}";

    static final String BETWEEN_SEARCH_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><form role=\"search\" method=\"get\" action=\"{home}/\" class=\"wp-block-search__button-"
                    + "outside wp-block-search__text-button wp-block-search\" ><label class=\"wp-block-search__label\" for="
                    + "\"wp-block-search__input-2\" >Search</label><div class=\"wp-block-search__inside-wrapper\" ><input c"
                    + "lass=\"wp-block-search__input\" id=\"wp-block-search__input-2\" placeholder=\"\" value=\"\" type=\"s"
                    + "earch\" name=\"s\" required /><button aria-label=\"Search\" class=\"wp-block-search__button wp-eleme"
                    + "nt-button\" type=\"submit\" >Search</button></div></form><figure {figure-context:playlist-3:2} data-"
                    + "wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tr"
                    + "acklist\">{li}{track-context:0} {button}{unknown}{play}{li}{track-context:1} {button}{unknown}{play}"
                    + "</ol></figure>";

    static final String BETWEEN_SEARCH_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-3\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-1\":{"
                    + "\"url\":\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> BETWEEN_SEARCH_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> BETWEEN_SEARCH_STYLES =
            List.of("wp-block-playlist-track", "wp-block-playlist", "wp-block-search");

    /** a playlist whose only track has no id, then a search. */
    static final String NO_IDS_THEN_SEARCH_IN =
            "{open}<!-- wp:playlist-track {\"src\":\"x\"} /-->{close}<!-- wp:search /-->";

    static final String NO_IDS_THEN_SEARCH_HTML =
            "<form role=\"search\" method=\"get\" action=\"{home}/\" class=\"wp-block-search__button-outside wp-b"
                    + "lock-search__text-button wp-block-search\" ><label class=\"wp-block-search__label\" for=\"wp-block-s"
                    + "earch__input-2\" >Search</label><div class=\"wp-block-search__inside-wrapper\" ><input class=\"wp-bl"
                    + "ock-search__input\" id=\"wp-block-search__input-2\" placeholder=\"\" value=\"\" type=\"search\" name"
                    + "=\"s\" required /><button aria-label=\"Search\" class=\"wp-block-search__button wp-element-button\" "
                    + "type=\"submit\" >Search</button></div></form>";

    static final String NO_IDS_THEN_SEARCH_STATE = "";

    static final List<String> NO_IDS_THEN_SEARCH_MODULES = List.of();

    static final List<String> NO_IDS_THEN_SEARCH_STYLES = List.of("wp-block-search");

    /** a track outside a playlist. */
    static final String TRACK_ALONE_IN =
            "<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"T\",\"artist\":\"A\",\""
                    + "image\":\"https://e.org/i.jpg\"} /--><!-- wp:playlist-track {\"src\":\"x\"} /-->";

    static final String TRACK_ALONE_HTML =
            "{li}{button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{ti"
                    + "tle}T</span><span class=\"wp-block-playlist-track__artist\">A</span></span>{play}";

    static final String TRACK_ALONE_STATE = "";

    static final List<String> TRACK_ALONE_MODULES = List.of();

    static final List<String> TRACK_ALONE_STYLES = List.of("wp-block-playlist-track");

    /** tracks inside a group inside a playlist. */
    static final String NESTED_TRACKS_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><!-- wp:group --><div class=\"wp-block-group"
                    + "\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"in group\"} /--></di"
                    + "v><!-- /wp:group --><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"dir"
                    + "ect\"} /--></figure><!-- /wp:playlist -->";

    static final String NESTED_TRACKS_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow "
                    + "wp-block-group-is-layout-flow\">{li}{track-context:0} {button}{title}in group</span></span>{play}</d"
                    + "iv></div>{li}{button}{title}direct</span></span>{play}</figure>";

    static final String NESTED_TRACKS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"direct\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"direct\"}"
                    + "}}}}";

    static final List<String> NESTED_TRACKS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> NESTED_TRACKS_STYLES =
            List.of("wp-block-playlist-track", "wp-block-group", "wp-block-playlist");

    /** more track buttons than tracks. */
    static final String EXTRA_BUTTONS_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><!-- wp:html --><button class=\"wp-block-pla"
                    + "ylist-track__button\">h</button><!-- /wp:html --><!-- wp:playlist-track {\"id\":1,\"src\":\"https://"
                    + "e.org/a.mp3\",\"title\":\"t\"} /--><!-- wp:html --><button class=\"x wp-block-playlist-track__button"
                    + " y\">h2</button><!-- /wp:html --></figure><!-- /wp:playlist -->";

    static final String EXTRA_BUTTONS_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<button {track-context:0} class=\"wp-block-playlist-track__button\">h</button>{li}{button}"
                    + "{title}t</span></span>{play}<button class=\"x wp-block-playlist-track__button y\">h2</button></figur"
                    + "e>";

    static final String EXTRA_BUTTONS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"t\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"t\"}}}}}";

    static final List<String> EXTRA_BUTTONS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> EXTRA_BUTTONS_STYLES =
            List.of("wp-block-html", "wp-block-playlist-track", "wp-block-playlist");

    /** two tracks with one id. */
    static final String ONE_ID_TWICE_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"a\"} /--><!-- wp:"
                    + "playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"b\"} /-->{close}";

    static final String ONE_ID_TWICE_HTML =
            "<figure {figure-context:playlist-1:2} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}a</span></"
                    + "span>{play}{li}{track-context:1} {button}{title}b</span></span>{play}</ol></figure>";

    static final String ONE_ID_TWICE_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"a\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"a\"},\"track-1"
                    + "\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"b\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\""
                    + "imageAlt\":\"\",\"ariaLabel\":\"b\"}}}}}";

    static final List<String> ONE_ID_TWICE_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> ONE_ID_TWICE_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** supports on the playlist and the track. */
    static final String SUPPORTS_IN =
            "<!-- wp:playlist {\"className\":\"pc\",\"anchor\":\"pa\",\"align\":\"wide\",\"style\":{\"color\":{\""
                    + "text\":\"#f00\"},\"elements\":{\"link\":{\"color\":{\"text\":\"#0f0\"}}}},\"fontSize\":\"large\"} --"
                    + "><figure class=\"wp-block-playlist alignwide pc has-text-color has-large-font-size\" id=\"pa\" style"
                    + "=\"color:#f00\"><ol class=\"wp-block-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":"
                    + "\"https://e.org/a\",\"className\":\"tc\",\"anchor\":\"ta\"} /-->{close}";

    static final String SUPPORTS_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t alignwide pc has-text-color has-large-font-size wp-elements-1\" id=\"pa\" style=\"color:#f00\">{wa"
                    + "ve}<ol class=\"wp-block-playlist__tracklist\"><li class=\"tc wp-block-playlist-track\"><button {trac"
                    + "k-context:0} {button}{unknown}{play}</ol></figure>";

    static final String SUPPORTS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a\",{unknown}}}}}}";

    static final List<String> SUPPORTS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> SUPPORTS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    static final String SUPPORTS_CSS = ".wp-elements-1 a:where(:not(.wp-element-button)){color:#0f0;}";

    /** no inner blocks, then a search. */
    static final String EMPTY_THEN_SEARCH_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><ol>{close}<!-- wp:search /-->";

    static final String EMPTY_THEN_SEARCH_HTML =
            "<form role=\"search\" method=\"get\" action=\"{home}/\" class=\"wp-block-search__button-outside wp-b"
                    + "lock-search__text-button wp-block-search\" ><label class=\"wp-block-search__label\" for=\"wp-block-s"
                    + "earch__input-2\" >Search</label><div class=\"wp-block-search__inside-wrapper\" ><input class=\"wp-bl"
                    + "ock-search__input\" id=\"wp-block-search__input-2\" placeholder=\"\" value=\"\" type=\"search\" name"
                    + "=\"s\" required /><button aria-label=\"Search\" class=\"wp-block-search__button wp-element-button\" "
                    + "type=\"submit\" >Search</button></div></form>";

    static final String EMPTY_THEN_SEARCH_STATE = "";

    static final List<String> EMPTY_THEN_SEARCH_MODULES = List.of();

    static final List<String> EMPTY_THEN_SEARCH_STYLES = List.of("wp-block-search");

    /** figure with > in an attribute. */
    static final String FIGURE_QUOTED_GT_IN =
            "<!-- wp:playlist --><figure class=\"x\" data-a=\">\"><ol class=\"wp-block-playlist__tracklist\">{tid"
                    + "}{close}";

    static final String FIGURE_QUOTED_GT_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"x\" data-a=\">{w"
                    + "ave}\"><ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol>"
                    + "</figure>";

    static final String FIGURE_QUOTED_GT_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> FIGURE_QUOTED_GT_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> FIGURE_QUOTED_GT_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** figure text inside an attribute and a comment first. */
    static final String FIGURE_TEXT_FIRST_IN =
            "<!-- wp:playlist --><p title=\"<figure>\">x</p><!--<figure class=\"c\">--><figure class=\"r\"><ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{tid}{close}";

    static final String FIGURE_TEXT_FIRST_HTML =
            "<p title=\"<figure>{wave}\">x</p><!--<figure class=\"c\">--><figure {figure-context:playlist-1:1} da"
                    + "ta-wp-interactive=\"core/playlist\" class=\"r\"><ol class=\"wp-block-playlist__tracklist\">{li}{trac"
                    + "k-context:0} {button}{unknown}{play}</ol></figure>";

    static final String FIGURE_TEXT_FIRST_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> FIGURE_TEXT_FIRST_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> FIGURE_TEXT_FIRST_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** figure only inside a comment. */
    static final String FIGURE_IN_COMMENT_IN =
            "<!-- wp:playlist --><!--<figure class=\"c\">--><div><ol class=\"wp-block-playlist__tracklist\">{tid}"
                    + "</ol></div><!-- /wp:playlist -->";

    static final String FIGURE_IN_COMMENT_HTML =
            "<!--<figure class=\"c\">{wave}--><div><ol class=\"wp-block-playlist__tracklist\">{li}{button}{unknow"
                    + "n}{play}</ol></div>";

    static final String FIGURE_IN_COMMENT_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> FIGURE_IN_COMMENT_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> FIGURE_IN_COMMENT_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** a non-track block with an id inside. */
    static final String OTHER_BLOCKS_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><!-- wp:audio {\"id\":5} --><figure class=\""
                    + "wp-block-audio\"><audio controls src=\"x\"></audio></figure><!-- /wp:audio --><!-- wp:playlist-track"
                    + " {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"t\"} /--></figure><!-- /wp:playlist -->";

    static final String OTHER_BLOCKS_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<figure class=\"wp-block-audio\"><audio controls src=\"x\"></audio></figure>{li}{track-con"
                    + "text:0} {button}{title}t</span></span>{play}</figure>";

    static final String OTHER_BLOCKS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"t\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"t\"}}}}}";

    static final List<String> OTHER_BLOCKS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> OTHER_BLOCKS_STYLES =
            List.of("wp-block-audio", "wp-block-playlist-track", "wp-block-playlist");

    /** waveform data attributes one by one. */
    static final String WAVEFORM_ATTRIBUTES_IN =
            "<!-- wp:playlist {\"waveformColor\":\"a\\\"b<c>&d\"} --><figure class=\"wp-block-playlist\"><ol clas"
                    + "s=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformGradient\":\"0\"} --><fig"
                    + "ure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playl"
                    + "ist {\"waveformBackgroundColor\":\"\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-p"
                    + "laylist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformBackgroundGradient\":5} --><figure clas"
                    + "s=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"w"
                    + "aveformColor\":\"x\\u0000y\",\"waveformBackgroundColor\":\" \"} --><figure class=\"wp-block-playlist"
                    + "\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}";

    static final String WAVEFORM_ATTRIBUTES_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"a&quot;b&lt;c&gt;"
                    + "&amp;d\"{wave-end}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}"
                    + "{play}</ol></figure><figure {figure-context:playlist-2:1} data-wp-interactive=\"core/playlist\" clas"
                    + "s=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {butt"
                    + "on}{unknown}{play}</ol></figure><figure {figure-context:playlist-3:1} data-wp-interactive=\"core/pla"
                    + "ylist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-cont"
                    + "ext:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-4:1} data-wp-interactiv"
                    + "e=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li"
                    + "}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-5:1} data-w"
                    + "p-interactive=\"core/playlist\" class=\"wp-block-playlist\"><div class=\"wp-block-playlist__waveform"
                    + "-player\" data-waveform-player-color=\"x\u0000y\" data-waveform-player-background-color=\" \"{wave-e"
                    + "nd}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></fi"
                    + "gure>";

    static final String WAVEFORM_ATTRIBUTES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-3"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-4\":{\"tracks\""
                    + ":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-5\":{\"tracks\":{\"track-0\":"
                    + "{\"url\":\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> WAVEFORM_ATTRIBUTES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> WAVEFORM_ATTRIBUTES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** titles that strip to nothing. */
    static final String STRIPPED_TEXTS_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"<b></b>\",\"artis"
                    + "t\":\"<i></i>\",\"album\":\"<u></u>\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/"
                    + "a.mp3\",\"title\":\" <b>x</b> \",\"artist\":\"a\",\"album\":\"b\"} /--><!-- wp:playlist-track {\"id"
                    + "\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"t\",\"artist\":\"a\",\"album\":\"0\"} /--><!-- wp:p"
                    + "laylist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"t\",\"artist\":\"0\",\"album\":"
                    + "\"b\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"title\":\"a\\nb\\tc\","
                    + "\"artist\":\"x  y\",\"album\":\"z\"} /-->{close}";

    static final String STRIPPED_TEXTS_HTML =
            "<figure {figure-context:playlist-1:5} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}&lt;b&gt;&"
                    + "lt;/b&gt;</span><span class=\"wp-block-playlist-track__artist\">&lt;i&gt;&lt;/i&gt;</span></span>{pl"
                    + "ay}{li}{track-context:1} {button}{title} &lt;b&gt;x&lt;/b&gt; </span><span class=\"wp-block-playlist"
                    + "-track__artist\">a</span></span>{play}{li}{track-context:2} {button}{title}t</span><span class=\"wp-"
                    + "block-playlist-track__artist\">a</span></span>{play}{li}{track-context:3} {button}{title}t</span></s"
                    + "pan>{play}{li}{track-context:4} {button}{title}a\nb\tc</span><span class=\"wp-block-playlist-track__"
                    + "artist\">x  y</span></span>{play}</ol></figure>";

    static final String STRIPPED_TEXTS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"by  from the al"
                    + "bum\"},\"track-1\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"x\",\"artist\":\"a\",\"album\":\"b\""
                    + ",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"x  by a from the album b\"},\"track-2\":{\"url\":"
                    + "\"https://e.org/a.mp3\",\"title\":\"t\",\"artist\":\"a\",\"album\":\"0\",\"image\":\"\",\"imageAlt\""
                    + ":\"\",\"ariaLabel\":\"t\"},\"track-3\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"t\",\"artist\":"
                    + "\"0\",\"album\":\"b\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"t\"},\"track-4\":{\"url\":\"h"
                    + "ttps://e.org/a.mp3\",\"title\":\"a\\nb\\tc\",\"artist\":\"x  y\",\"album\":\"z\",\"image\":\"\",\"im"
                    + "ageAlt\":\"\",\"ariaLabel\":\"a\\nb\\tc by x  y from the album z\"}}}}}";

    static final List<String> STRIPPED_TEXTS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> STRIPPED_TEXTS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** a span with the button class and a button before the figure. */
    static final String SPAN_BUTTON_IN =
            "<!-- wp:playlist --><!-- wp:html --><button class=\"wp-block-playlist-track__button\">before</button"
                    + "><!-- /wp:html --><figure class=\"wp-block-playlist\"><!-- wp:html --><span class=\"wp-block-playlis"
                    + "t-track__button\">s</span><!-- /wp:html --><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/"
                    + "a.mp3\",\"title\":\"t\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\",\"titl"
                    + "e\":\"u\"} /--></figure><!-- /wp:playlist -->";

    static final String SPAN_BUTTON_HTML =
            "<button class=\"wp-block-playlist-track__button\">before</button><figure {figure-context:playlist-1:"
                    + "2} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<span {track-context:0} c"
                    + "lass=\"wp-block-playlist-track__button\">s</span>{li}{track-context:1} {button}{title}t</span></span"
                    + ">{play}{li}{button}{title}u</span></span>{play}</figure>";

    static final String SPAN_BUTTON_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"t\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"t\"},\"track-1"
                    + "\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"u\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\""
                    + "imageAlt\":\"\",\"ariaLabel\":\"u\"}}}}}";

    static final List<String> SPAN_BUTTON_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> SPAN_BUTTON_STYLES =
            List.of("wp-block-html", "wp-block-playlist-track", "wp-block-playlist");

    /** a playlist inside a playlist. */
    static final String NESTED_PLAYLISTS_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><ol><!-- wp:playlist-track {\"id\":1,\"src\""
                    + ":\"https://e.org/a.mp3\",\"title\":\"outer1\"} /-->{open}<!-- wp:playlist-track {\"id\":1,\"src\":\""
                    + "https://e.org/a.mp3\",\"title\":\"inner1\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e"
                    + ".org/a.mp3\",\"title\":\"inner2\"} /-->{close}<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.o"
                    + "rg/a.mp3\",\"title\":\"outer2\"} /-->{close}";

    static final String NESTED_PLAYLISTS_HTML =
            "<figure {figure-context:playlist-2:2} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol>{li}{track-context:0} {button}{title}outer1</span></span>{play}<figure {figure-context"
                    + ":playlist-1:2} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"w"
                    + "p-block-playlist__tracklist\">{li}{track-context:1} {button}{title}inner1</span></span>{play}{li}{tr"
                    + "ack-context:1} {button}{title}inner2</span></span>{play}</ol></figure>{li}{button}{title}outer2</spa"
                    + "n></span>{play}</ol></figure>";

    static final String NESTED_PLAYLISTS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"inner1\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"inner1\"}"
                    + ",\"track-1\":{\"url\":\"https://e.org/a.mp3\",\"title\":\"inner2\",\"artist\":\"\",\"album\":\"\",\""
                    + "image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"inner2\"}}},\"playlist-2\":{\"tracks\":{\"track-0\":{"
                    + "\"url\":\"https://e.org/a.mp3\",\"title\":\"outer1\",\"artist\":\"\",\"album\":\"\",\"image\":\"\","
                    + "\"imageAlt\":\"\",\"ariaLabel\":\"outer1\"},\"track-1\":{\"url\":\"https://e.org/a.mp3\",\"title\":"
                    + "\"outer2\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"outer2\"}"
                    + "}}}}";

    static final List<String> NESTED_PLAYLISTS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> NESTED_PLAYLISTS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** more id values. */
    static final String MORE_IDS_IN =
            "{open}<!-- wp:playlist-track {\"id\":\"0.0\",\"title\":\"s00\"} /--><!-- wp:playlist-track {\"id\":"
                    + "\"-0\",\"title\":\"sm0\"} /--><!-- wp:playlist-track {\"id\":0.0,\"title\":\"f00\"} /--><!-- wp:play"
                    + "list-track {\"id\":-0.0,\"title\":\"fm0\"} /--><!-- wp:playlist-track {\"id\":\"0x1A\",\"title\":\"h"
                    + "ex\"} /--><!-- wp:playlist-track {\"id\":\" 7 \",\"title\":\"sp7sp\"} /--><!-- wp:playlist-track {\""
                    + "id\":\".5\",\"title\":\"dot5\"} /--><!-- wp:playlist-track {\"id\":\"1e400\",\"title\":\"s1e400\"} /"
                    + "-->{close}";

    static final String MORE_IDS_HTML =
            "<figure {figure-context:playlist-1:5} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}s00</span>"
                    + "</span>{play}{li}{track-context:1} {button}{title}sm0</span></span>{play}{li}{track-context:2} {butt"
                    + "on}{title}sp7sp</span></span>{play}{li}{track-context:3} {button}{title}dot5</span></span>{play}{li}"
                    + "{track-context:4} {button}{title}s1e400</span></span>{play}</ol></figure>";

    static final String MORE_IDS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",\"title\":\"s00\",\"artist\":"
                    + "\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"s00\"},\"track-1\":{\"url\":\""
                    + "\",\"title\":\"sm0\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":"
                    + "\"sm0\"},\"track-2\":{\"url\":\"\",\"title\":\"sp7sp\",\"artist\":\"\",\"album\":\"\",\"image\":\"\""
                    + ",\"imageAlt\":\"\",\"ariaLabel\":\"sp7sp\"},\"track-3\":{\"url\":\"\",\"title\":\"dot5\",\"artist\":"
                    + "\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"dot5\"},\"track-4\":{\"url\":\""
                    + "\",\"title\":\"s1e400\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel"
                    + "\":\"s1e400\"}}}}}";

    static final List<String> MORE_IDS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> MORE_IDS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** one track with a title. */
    static final String ONE_TRACK_IN =
            "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><ol><!-- wp:playlist-track {\"id\":10,\"src"
                    + "\":\"https://example.org/a.mp3\",\"title\":\"A\"} /-->{close}";

    static final String ONE_TRACK_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol>{li}{track-context:0} {button}{title}A</span></span>{play}</ol></figure>";

    static final String ONE_TRACK_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://example.org/a.mp3\",\"tit"
                    + "le\":\"A\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"A\"}}}}}";

    static final List<String> ONE_TRACK_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> ONE_TRACK_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** one playlist of one track. */
    static final String ONE_IN = "{open}{tid}{close}";

    static final String ONE_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure>";

    static final String ONE_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> ONE_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> ONE_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** back-references to the whole match in the waveform values. */
    static final String BACKREFERENCES_IN =
            "<!-- wp:playlist {\"waveformColor\":\"$0|\\\\0|${0}|$1|\\\\1|$01\",\"waveformBackgroundGradient\":\""
                    + "${1}x\"} --><figure class=\"f\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}";

    /** WordPress's markup for it, the figure tag written raw inside the attribute. */
    static final String BACKREFERENCES_WP_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"f\"><div class="
                    + "\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"<figure class=\"f\">|<figure cla"
                    + "ss=\"f\">|<figure class=\"f\">|<figure class=\"f\">|<figure class=\"f\">|<figure class=\"f\">\" data"
                    + "-waveform-player-background-gradient=\"<figure class=\"f\">x\"{wave-end}<ol class=\"wp-block-playlis"
                    + "t__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>";

    static final String BACKREFERENCES_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"f\"><div class="
                    + "\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"&lt;figure class=&quot;f&quot;&g"
                    + "t;|&lt;figure class=&quot;f&quot;&gt;|&lt;figure class=&quot;f&quot;&gt;|&lt;figure class=&quot;f&qu"
                    + "ot;&gt;|&lt;figure class=&quot;f&quot;&gt;|&lt;figure class=&quot;f&quot;&gt;\" data-waveform-player"
                    + "-background-gradient=\"&lt;figure class=&quot;f&quot;&gt;x\"{wave-end}<ol class=\"wp-block-playlist_"
                    + "_tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>";

    static final String BACKREFERENCES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> BACKREFERENCES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> BACKREFERENCES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** other back-references and backslashes in the waveform values. */
    static final String ESCAPES_IN =
            "<!-- wp:playlist {\"waveformColor\":\"$2|\\\\3|${4}|$99|$$|\\\\\\\\|\\\\$0|\\\\${1}|$|\\\\|%1$s|${1|"
                    + "${a}|x\\\\\",\"waveformGradient\":\"\\\\\\\\$2\",\"waveformBackgroundColor\":\"a\\\\\\\\\\\\$1b\"} -"
                    + "-><figure class=\"f\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}";

    static final String ESCAPES_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"f\"><div class="
                    + "\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"||||$$|\\|$0|${1}|$|\\|%1$s|${1|"
                    + "${a}|x\\\" data-waveform-player-gradient=\"\\\" data-waveform-player-background-color=\"a\\$1b\"{wav"
                    + "e-end}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol><"
                    + "/figure>";

    static final String ESCAPES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "}}}";

    static final List<String> ESCAPES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> ESCAPES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** id casts. */
    static final String CAST_ID_IN =
            "{open}<!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":\"3.7\"} /--><!-- wp:playlist-t"
                    + "rack {\"src\":\"https://e.org/a.mp3\",\"id\":\"1e1\"} /--><!-- wp:playlist-track {\"src\":\"https://"
                    + "e.org/a.mp3\",\"id\":\" 7\"} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":\"7a"
                    + "bc\"} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":-0} /--><!-- wp:playlist-tr"
                    + "ack {\"src\":\"https://e.org/a.mp3\",\"id\":9223372036854775807} /--><!-- wp:playlist-track {\"src\""
                    + ":\"https://e.org/a.mp3\",\"id\":9223372036854775808} /--><!-- wp:playlist-track {\"src\":\"https://e"
                    + ".org/a.mp3\",\"id\":1e400} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":true} "
                    + "/--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":false} /--><!-- wp:playlist-track"
                    + " {\"src\":\"https://e.org/a.mp3\",\"id\":null} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a"
                    + ".mp3\",\"id\":[1]} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":{\"a\":1}} /--"
                    + "><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":[]} /--><!-- wp:playlist-track {\"sr"
                    + "c\":\"https://e.org/a.mp3\",\"id\":\"a\\u0000b\"} /--><!-- wp:playlist-track {\"src\":\"https://e.or"
                    + "g/a.mp3\",\"id\":0} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":\"0\"} /--><!"
                    + "-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":\"\"} /--><!-- wp:playlist-track {\"src"
                    + "\":\"https://e.org/a.mp3\",\"id\":1.5} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\","
                    + "\"id\":-3} /--><!-- wp:playlist-track {\"src\":\"https://e.org/a.mp3\",\"id\":7} /-->{close}";

    static final String CAST_ID_HTML =
            "<figure {figure-context:playlist-1:9} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}{l"
                    + "i}{track-context:1} {button}{unknown}{play}{li}{track-context:2} {button}{unknown}{play}{li}{track-c"
                    + "ontext:3} {button}{unknown}{play}{li}{track-context:4} {button}{unknown}{play}{li}{track-context:5} "
                    + "{button}{unknown}{play}{li}{track-context:6} {button}{unknown}{play}{li}{track-context:7} {button}{u"
                    + "nknown}{play}{li}{track-context:8} {button}{unknown}{play}</ol></figure>";

    static final String CAST_ID_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}},"
                    + "\"track-1\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-2\":{\"url\":\"https://e.org/a.mp3\""
                    + ",{unknown}},\"track-3\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-4\":{\"url\":\"https://e"
                    + ".org/a.mp3\",{unknown}},\"track-5\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-6\":{\"url\""
                    + ":\"https://e.org/a.mp3\",{unknown}},\"track-7\":{\"url\":\"https://e.org/a.mp3\",{unknown}},\"track-"
                    + "8\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> CAST_ID_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_ID_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** src casts. */
    static final String CAST_SRC_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"src\":\"3.7\"} /--><!-- wp:playlist-track {\"id\":1,\"src\""
                    + ":\"1e1\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\" 7\"} /--><!-- wp:playlist-track {\"id\":1,"
                    + "\"src\":\"7abc\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":-0} /--><!-- wp:playlist-track {\"id"
                    + "\":1,\"src\":9223372036854775807} /--><!-- wp:playlist-track {\"id\":1,\"src\":9223372036854775808} "
                    + "/--><!-- wp:playlist-track {\"id\":1,\"src\":1e400} /--><!-- wp:playlist-track {\"id\":1,\"src\":tru"
                    + "e} /--><!-- wp:playlist-track {\"id\":1,\"src\":false} /--><!-- wp:playlist-track {\"id\":1,\"src\":"
                    + "null} /--><!-- wp:playlist-track {\"id\":1,\"src\":[1]} /--><!-- wp:playlist-track {\"id\":1,\"src\""
                    + ":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"src\":[]} /--><!-- wp:playlist-track {\"id\":1,\""
                    + "src\":\"a\\u0000b\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":0} /--><!-- wp:playlist-track {\"i"
                    + "d\":1,\"src\":\"0\"} /--><!-- wp:playlist-track {\"id\":1,\"src\":\"\"} /--><!-- wp:playlist-track {"
                    + "\"id\":1,\"src\":1.5} /--><!-- wp:playlist-track {\"id\":1,\"src\":-3} /--><!-- wp:playlist-track {"
                    + "\"id\":1,\"src\":7} /-->{close}";

    static final String CAST_SRC_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}{"
                    + "li}{track-context:1} {button}{unknown}{play}{li}{track-context:2} {button}{unknown}{play}{li}{track-"
                    + "context:3} {button}{unknown}{play}{li}{track-context:4} {button}{unknown}{play}{li}{track-context:5}"
                    + " {button}{unknown}{play}{li}{track-context:6} {button}{unknown}{play}{li}{track-context:7} {button}{"
                    + "unknown}{play}{li}{track-context:8} {button}{unknown}{play}{li}{track-context:9} {button}{unknown}{p"
                    + "lay}{li}{track-context:10} {button}{unknown}{play}{li}{track-context:11} {button}{unknown}{play}{li}"
                    + "{track-context:12} {button}{unknown}{play}{li}{track-context:13} {button}{unknown}{play}{li}{track-c"
                    + "ontext:14} {button}{unknown}{play}{li}{track-context:15} {button}{unknown}{play}{li}{track-context:1"
                    + "6} {button}{unknown}{play}{li}{track-context:17} {button}{unknown}{play}{li}{track-context:18} {butt"
                    + "on}{unknown}{play}{li}{track-context:19} {button}{unknown}{play}{li}{track-context:20} {button}{unkn"
                    + "own}{play}</ol></figure>";

    static final String CAST_SRC_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"http://3.7\",{unknown}},\"track-1"
                    + "\":{\"url\":\"http://1e1\",{unknown}},\"track-2\":{\"url\":\"http://7\",{unknown}},\"track-3\":{\"ur"
                    + "l\":\"http://7abc\",{unknown}},\"track-4\":{\"url\":\"\",{unknown}},\"track-5\":{\"url\":\"\",{unkno"
                    + "wn}},\"track-6\":{\"url\":\"\",{unknown}},\"track-7\":{\"url\":\"\",{unknown}},\"track-8\":{\"url\":"
                    + "\"\",{unknown}},\"track-9\":{\"url\":\"\",{unknown}},\"track-10\":{\"url\":\"\",{unknown}},\"track-1"
                    + "1\":{\"url\":\"\",{unknown}},\"track-12\":{\"url\":\"\",{unknown}},\"track-13\":{\"url\":\"\",{unkno"
                    + "wn}},\"track-14\":{\"url\":\"http://ab\",{unknown}},\"track-15\":{\"url\":\"\",{unknown}},\"track-16"
                    + "\":{\"url\":\"http://0\",{unknown}},\"track-17\":{\"url\":\"\",{unknown}},\"track-18\":{\"url\":\"\""
                    + ",{unknown}},\"track-19\":{\"url\":\"\",{unknown}},\"track-20\":{\"url\":\"\",{unknown}}}}}}";

    static final List<String> CAST_SRC_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_SRC_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** title casts. */
    static final String CAST_TITLE_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"title\":\"3.7\"} /--><!-- wp:playlist-track {\"id\":1,\"tit"
                    + "le\":\"1e1\"} /--><!-- wp:playlist-track {\"id\":1,\"title\":\" 7\"} /--><!-- wp:playlist-track {\"i"
                    + "d\":1,\"title\":\"7abc\"} /--><!-- wp:playlist-track {\"id\":1,\"title\":-0} /--><!-- wp:playlist-tr"
                    + "ack {\"id\":1,\"title\":9223372036854775807} /--><!-- wp:playlist-track {\"id\":1,\"title\":92233720"
                    + "36854775808} /--><!-- wp:playlist-track {\"id\":1,\"title\":1e400} /--><!-- wp:playlist-track {\"id"
                    + "\":1,\"title\":true} /--><!-- wp:playlist-track {\"id\":1,\"title\":false} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"title\":null} /--><!-- wp:playlist-track {\"id\":1,\"title\":[1]} /--><!-- wp:playlist"
                    + "-track {\"id\":1,\"title\":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"title\":[]} /--><!-- wp"
                    + ":playlist-track {\"id\":1,\"title\":\"a\\u0000b\"} /--><!-- wp:playlist-track {\"id\":1,\"title\":0}"
                    + " /--><!-- wp:playlist-track {\"id\":1,\"title\":\"0\"} /--><!-- wp:playlist-track {\"id\":1,\"title"
                    + "\":\"\"} /--><!-- wp:playlist-track {\"id\":1,\"title\":1.5} /--><!-- wp:playlist-track {\"id\":1,\""
                    + "title\":-3} /--><!-- wp:playlist-track {\"id\":1,\"title\":7} /-->{close}";

    static final String CAST_TITLE_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}3.7</span"
                    + "></span>{play}{li}{track-context:1} {button}{title}1e1</span></span>{play}{li}{track-context:2} {but"
                    + "ton}{title} 7</span></span>{play}{li}{track-context:3} {button}{title}7abc</span></span>{play}{li}{t"
                    + "rack-context:4} {button}{unknown}{play}{li}{track-context:5} {button}{unknown}{play}{li}{track-conte"
                    + "xt:6} {button}{unknown}{play}{li}{track-context:7} {button}{unknown}{play}{li}{track-context:8} {but"
                    + "ton}{unknown}{play}{li}{track-context:9} {button}{unknown}{play}{li}{track-context:10} {button}{unkn"
                    + "own}{play}{li}{track-context:11} {button}{unknown}{play}{li}{track-context:12} {button}{unknown}{pla"
                    + "y}{li}{track-context:13} {button}{unknown}{play}{li}{track-context:14} {button}{title}a\u0000b</span"
                    + "></span>{play}{li}{track-context:15} {button}{unknown}{play}{li}{track-context:16} {button}{unknown}"
                    + "{play}{li}{track-context:17} {button}{unknown}{play}{li}{track-context:18} {button}{unknown}{play}{l"
                    + "i}{track-context:19} {button}{unknown}{play}{li}{track-context:20} {button}{unknown}{play}</ol></fig"
                    + "ure>";

    static final String CAST_TITLE_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",\"title\":\"3.7\",\"artist\":"
                    + "\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"3.7\"},\"track-1\":{\"url\":\""
                    + "\",\"title\":\"1e1\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":"
                    + "\"1e1\"},\"track-2\":{\"url\":\"\",\"title\":\"7\",\"artist\":\"\",\"album\":\"\",\"image\":\"\",\"i"
                    + "mageAlt\":\"\",\"ariaLabel\":\"7\"},\"track-3\":{\"url\":\"\",\"title\":\"7abc\",\"artist\":\"\",\"a"
                    + "lbum\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"7abc\"},\"track-4\":{\"url\":\"\",{unkn"
                    + "own}},\"track-5\":{\"url\":\"\",{unknown}},\"track-6\":{\"url\":\"\",{unknown}},\"track-7\":{\"url\""
                    + ":\"\",{unknown}},\"track-8\":{\"url\":\"\",{unknown}},\"track-9\":{\"url\":\"\",{unknown}},\"track-1"
                    + "0\":{\"url\":\"\",{unknown}},\"track-11\":{\"url\":\"\",{unknown}},\"track-12\":{\"url\":\"\",{unkno"
                    + "wn}},\"track-13\":{\"url\":\"\",{unknown}},\"track-14\":{\"url\":\"\",\"title\":\"ab\",\"artist\":\""
                    + "\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"ab\"},\"track-15\":{\"url\":\"\","
                    + "{unknown}},\"track-16\":{\"url\":\"\",{unknown}},\"track-17\":{\"url\":\"\",{unknown}},\"track-18\":"
                    + "{\"url\":\"\",{unknown}},\"track-19\":{\"url\":\"\",{unknown}},\"track-20\":{\"url\":\"\",{unknown}}"
                    + "}}}}";

    static final List<String> CAST_TITLE_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_TITLE_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** artist casts. */
    static final String CAST_ARTIST_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"artist\":\"3.7\"} /--><!-- wp:playlist-track {\"id\":1,\"ar"
                    + "tist\":\"1e1\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\" 7\"} /--><!-- wp:playlist-track {"
                    + "\"id\":1,\"artist\":\"7abc\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":-0} /--><!-- wp:playli"
                    + "st-track {\"id\":1,\"artist\":9223372036854775807} /--><!-- wp:playlist-track {\"id\":1,\"artist\":9"
                    + "223372036854775808} /--><!-- wp:playlist-track {\"id\":1,\"artist\":1e400} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"artist\":true} /--><!-- wp:playlist-track {\"id\":1,\"artist\":false} /--><!-- wp:play"
                    + "list-track {\"id\":1,\"artist\":null} /--><!-- wp:playlist-track {\"id\":1,\"artist\":[1]} /--><!-- "
                    + "wp:playlist-track {\"id\":1,\"artist\":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"artist\":[]"
                    + "} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\\u0000b\"} /--><!-- wp:playlist-track {\"id\":"
                    + "1,\"artist\":0} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"0\"} /--><!-- wp:playlist-track {"
                    + "\"id\":1,\"artist\":\"\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":1.5} /--><!-- wp:playlist-"
                    + "track {\"id\":1,\"artist\":-3} /--><!-- wp:playlist-track {\"id\":1,\"artist\":7} /-->{close}";

    static final String CAST_ARTIST_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}Unknown t"
                    + "itle</span><span class=\"wp-block-playlist-track__artist\">3.7</span></span>{play}{li}{track-context"
                    + ":1} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">1e1</span></s"
                    + "pan>{play}{li}{track-context:2} {button}{title}Unknown title</span><span class=\"wp-block-playlist-t"
                    + "rack__artist\"> 7</span></span>{play}{li}{track-context:3} {button}{title}Unknown title</span><span "
                    + "class=\"wp-block-playlist-track__artist\">7abc</span></span>{play}{li}{track-context:4} {button}{unk"
                    + "nown}{play}{li}{track-context:5} {button}{unknown}{play}{li}{track-context:6} {button}{unknown}{play"
                    + "}{li}{track-context:7} {button}{unknown}{play}{li}{track-context:8} {button}{unknown}{play}{li}{trac"
                    + "k-context:9} {button}{unknown}{play}{li}{track-context:10} {button}{unknown}{play}{li}{track-context"
                    + ":11} {button}{unknown}{play}{li}{track-context:12} {button}{unknown}{play}{li}{track-context:13} {bu"
                    + "tton}{unknown}{play}{li}{track-context:14} {button}{title}Unknown title</span><span class=\"wp-block"
                    + "-playlist-track__artist\">a\u0000b</span></span>{play}{li}{track-context:15} {button}{unknown}{play}"
                    + "{li}{track-context:16} {button}{unknown}{play}{li}{track-context:17} {button}{unknown}{play}{li}{tra"
                    + "ck-context:18} {button}{unknown}{play}{li}{track-context:19} {button}{unknown}{play}{li}{track-conte"
                    + "xt:20} {button}{unknown}{play}</ol></figure>";

    static final String CAST_ARTIST_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",\"title\":\"Unknown title\",\""
                    + "artist\":\"3.7\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\""
                    + "track-1\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"1e1\",\"album\":\"\",\"image\":\"\""
                    + ",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-2\":{\"url\":\"\",\"title\":\"Unknown ti"
                    + "tle\",\"artist\":\"7\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title"
                    + "\"},\"track-3\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"7abc\",\"album\":\"\",\"image"
                    + "\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-4\":{\"url\":\"\",{unknown}},\"tr"
                    + "ack-5\":{\"url\":\"\",{unknown}},\"track-6\":{\"url\":\"\",{unknown}},\"track-7\":{\"url\":\"\",{unk"
                    + "nown}},\"track-8\":{\"url\":\"\",{unknown}},\"track-9\":{\"url\":\"\",{unknown}},\"track-10\":{\"url"
                    + "\":\"\",{unknown}},\"track-11\":{\"url\":\"\",{unknown}},\"track-12\":{\"url\":\"\",{unknown}},\"tra"
                    + "ck-13\":{\"url\":\"\",{unknown}},\"track-14\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":"
                    + "\"ab\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-15\""
                    + ":{\"url\":\"\",{unknown}},\"track-16\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"0\",\""
                    + "album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-17\":{\"url\""
                    + ":\"\",{unknown}},\"track-18\":{\"url\":\"\",{unknown}},\"track-19\":{\"url\":\"\",{unknown}},\"track"
                    + "-20\":{\"url\":\"\",{unknown}}}}}}";

    static final List<String> CAST_ARTIST_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_ARTIST_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** album casts. */
    static final String CAST_ALBUM_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":\"3.7\"} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"artist\":\"a\",\"album\":\"1e1\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a"
                    + "\",\"album\":\" 7\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":\"7abc\"} /--><"
                    + "!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":-0} /--><!-- wp:playlist-track {\"id\":1,"
                    + "\"artist\":\"a\",\"album\":9223372036854775807} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a"
                    + "\",\"album\":9223372036854775808} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":1e"
                    + "400} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":true} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"artist\":\"a\",\"album\":false} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\","
                    + "\"album\":null} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":[1]} /--><!-- wp:pla"
                    + "ylist-track {\"id\":1,\"artist\":\"a\",\"album\":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"a"
                    + "rtist\":\"a\",\"album\":[]} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":\"a\\u00"
                    + "00b\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":0} /--><!-- wp:playlist-track"
                    + " {\"id\":1,\"artist\":\"a\",\"album\":\"0\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\","
                    + "\"album\":\"\"} /--><!-- wp:playlist-track {\"id\":1,\"artist\":\"a\",\"album\":1.5} /--><!-- wp:pla"
                    + "ylist-track {\"id\":1,\"artist\":\"a\",\"album\":-3} /--><!-- wp:playlist-track {\"id\":1,\"artist\""
                    + ":\"a\",\"album\":7} /-->{close}";

    static final String CAST_ALBUM_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{title}Unknown t"
                    + "itle</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-context:1"
                    + "} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">a</span></span>"
                    + "{play}{li}{track-context:2} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track"
                    + "__artist\">a</span></span>{play}{li}{track-context:3} {button}{title}Unknown title</span><span class"
                    + "=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-context:4} {button}{title}Unkno"
                    + "wn title</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-conte"
                    + "xt:5} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">a</span></s"
                    + "pan>{play}{li}{track-context:6} {button}{title}Unknown title</span><span class=\"wp-block-playlist-t"
                    + "rack__artist\">a</span></span>{play}{li}{track-context:7} {button}{title}Unknown title</span><span c"
                    + "lass=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-context:8} {button}{title}U"
                    + "nknown title</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-c"
                    + "ontext:9} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">a</span"
                    + "></span>{play}{li}{track-context:10} {button}{title}Unknown title</span><span class=\"wp-block-playl"
                    + "ist-track__artist\">a</span></span>{play}{li}{track-context:11} {button}{title}Unknown title</span><"
                    + "span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-context:12} {button}{"
                    + "title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{"
                    + "track-context:13} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\""
                    + ">a</span></span>{play}{li}{track-context:14} {button}{title}Unknown title</span><span class=\"wp-blo"
                    + "ck-playlist-track__artist\">a</span></span>{play}{li}{track-context:15} {button}{title}Unknown title"
                    + "</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-context:16} {"
                    + "button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{pl"
                    + "ay}{li}{track-context:17} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__"
                    + "artist\">a</span></span>{play}{li}{track-context:18} {button}{title}Unknown title</span><span class="
                    + "\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-context:19} {button}{title}Unkno"
                    + "wn title</span><span class=\"wp-block-playlist-track__artist\">a</span></span>{play}{li}{track-conte"
                    + "xt:20} {button}{title}Unknown title</span><span class=\"wp-block-playlist-track__artist\">a</span></"
                    + "span>{play}</ol></figure>";

    static final String CAST_ALBUM_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",\"title\":\"Unknown title\",\""
                    + "artist\":\"a\",\"album\":\"3.7\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title by a"
                    + " from the album 3.7\"},\"track-1\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"albu"
                    + "m\":\"1e1\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title by a from the album 1e1\""
                    + "},\"track-2\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"7\",\"image\":"
                    + "\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title by a from the album  7\"},\"track-3\":{\"url\":"
                    + "\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"7abc\",\"image\":\"\",\"imageAlt\":\""
                    + "\",\"ariaLabel\":\"Unknown title by a from the album 7abc\"},\"track-4\":{\"url\":\"\",\"title\":\"U"
                    + "nknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unkn"
                    + "own title\"},\"track-5\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\","
                    + "\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-6\":{\"url\":\"\",\"title"
                    + "\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":"
                    + "\"Unknown title\"},\"track-7\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":"
                    + "\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-8\":{\"url\":\"\",\"t"
                    + "itle\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabe"
                    + "l\":\"Unknown title\"},\"track-9\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"albu"
                    + "m\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-10\":{\"url\":\""
                    + "\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ar"
                    + "iaLabel\":\"Unknown title\"},\"track-11\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\""
                    + ",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-12\":{\"ur"
                    + "l\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\""
                    + "\",\"ariaLabel\":\"Unknown title\"},\"track-13\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist"
                    + "\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-14"
                    + "\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"ab\",\"image\":\"\",\"imag"
                    + "eAlt\":\"\",\"ariaLabel\":\"Unknown title by a from the album ab\"},\"track-15\":{\"url\":\"\",\"tit"
                    + "le\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel"
                    + "\":\"Unknown title\"},\"track-16\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"albu"
                    + "m\":\"0\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-17\":{\"url\":\""
                    + "\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ar"
                    + "iaLabel\":\"Unknown title\"},\"track-18\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\""
                    + ",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-19\":{\"ur"
                    + "l\":\"\",\"title\":\"Unknown title\",\"artist\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\""
                    + "\",\"ariaLabel\":\"Unknown title\"},\"track-20\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist"
                    + "\":\"a\",\"album\":\"\",\"image\":\"\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"}}}}}";

    static final List<String> CAST_ALBUM_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_ALBUM_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** length casts. */
    static final String CAST_LENGTH_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"length\":\"3.7\"} /--><!-- wp:playlist-track {\"id\":1,\"le"
                    + "ngth\":\"1e1\"} /--><!-- wp:playlist-track {\"id\":1,\"length\":\" 7\"} /--><!-- wp:playlist-track {"
                    + "\"id\":1,\"length\":\"7abc\"} /--><!-- wp:playlist-track {\"id\":1,\"length\":-0} /--><!-- wp:playli"
                    + "st-track {\"id\":1,\"length\":9223372036854775807} /--><!-- wp:playlist-track {\"id\":1,\"length\":9"
                    + "223372036854775808} /--><!-- wp:playlist-track {\"id\":1,\"length\":1e400} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"length\":true} /--><!-- wp:playlist-track {\"id\":1,\"length\":false} /--><!-- wp:play"
                    + "list-track {\"id\":1,\"length\":null} /--><!-- wp:playlist-track {\"id\":1,\"length\":[1]} /--><!-- "
                    + "wp:playlist-track {\"id\":1,\"length\":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"length\":[]"
                    + "} /--><!-- wp:playlist-track {\"id\":1,\"length\":\"a\\u0000b\"} /--><!-- wp:playlist-track {\"id\":"
                    + "1,\"length\":0} /--><!-- wp:playlist-track {\"id\":1,\"length\":\"0\"} /--><!-- wp:playlist-track {"
                    + "\"id\":1,\"length\":\"\"} /--><!-- wp:playlist-track {\"id\":1,\"length\":1.5} /--><!-- wp:playlist-"
                    + "track {\"id\":1,\"length\":-3} /--><!-- wp:playlist-track {\"id\":1,\"length\":7} /-->{close}";

    static final String CAST_LENGTH_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}<span c"
                    + "lass=\"wp-block-playlist-track__length\"><span class=\"screen-reader-text\">Duration: </span>3.7</sp"
                    + "an>{play}{li}{track-context:1} {button}{unknown}<span class=\"wp-block-playlist-track__length\"><spa"
                    + "n class=\"screen-reader-text\">Duration: </span>1e1</span>{play}{li}{track-context:2} {button}{unkno"
                    + "wn}<span class=\"wp-block-playlist-track__length\"><span class=\"screen-reader-text\">Duration: </sp"
                    + "an> 7</span>{play}{li}{track-context:3} {button}{unknown}<span class=\"wp-block-playlist-track__leng"
                    + "th\"><span class=\"screen-reader-text\">Duration: </span>7abc</span>{play}{li}{track-context:4} {but"
                    + "ton}{unknown}{play}{li}{track-context:5} {button}{unknown}{play}{li}{track-context:6} {button}{unkno"
                    + "wn}{play}{li}{track-context:7} {button}{unknown}{play}{li}{track-context:8} {button}{unknown}{play}{"
                    + "li}{track-context:9} {button}{unknown}{play}{li}{track-context:10} {button}{unknown}{play}{li}{track"
                    + "-context:11} {button}{unknown}{play}{li}{track-context:12} {button}{unknown}{play}{li}{track-context"
                    + ":13} {button}{unknown}{play}{li}{track-context:14} {button}{unknown}<span class=\"wp-block-playlist-"
                    + "track__length\"><span class=\"screen-reader-text\">Duration: </span>a\u0000b</span>{play}{li}{track-"
                    + "context:15} {button}{unknown}{play}{li}{track-context:16} {button}{unknown}{play}{li}{track-context:"
                    + "17} {button}{unknown}{play}{li}{track-context:18} {button}{unknown}{play}{li}{track-context:19} {but"
                    + "ton}{unknown}{play}{li}{track-context:20} {button}{unknown}{play}</ol></figure>";

    static final String CAST_LENGTH_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",{unknown}},\"track-1\":{\"url"
                    + "\":\"\",{unknown}},\"track-2\":{\"url\":\"\",{unknown}},\"track-3\":{\"url\":\"\",{unknown}},\"track"
                    + "-4\":{\"url\":\"\",{unknown}},\"track-5\":{\"url\":\"\",{unknown}},\"track-6\":{\"url\":\"\",{unknow"
                    + "n}},\"track-7\":{\"url\":\"\",{unknown}},\"track-8\":{\"url\":\"\",{unknown}},\"track-9\":{\"url\":"
                    + "\"\",{unknown}},\"track-10\":{\"url\":\"\",{unknown}},\"track-11\":{\"url\":\"\",{unknown}},\"track-"
                    + "12\":{\"url\":\"\",{unknown}},\"track-13\":{\"url\":\"\",{unknown}},\"track-14\":{\"url\":\"\",{unkn"
                    + "own}},\"track-15\":{\"url\":\"\",{unknown}},\"track-16\":{\"url\":\"\",{unknown}},\"track-17\":{\"ur"
                    + "l\":\"\",{unknown}},\"track-18\":{\"url\":\"\",{unknown}},\"track-19\":{\"url\":\"\",{unknown}},\"tr"
                    + "ack-20\":{\"url\":\"\",{unknown}}}}}}";

    static final List<String> CAST_LENGTH_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_LENGTH_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** image casts. */
    static final String CAST_IMAGE_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"image\":\"3.7\"} /--><!-- wp:playlist-track {\"id\":1,\"ima"
                    + "ge\":\"1e1\"} /--><!-- wp:playlist-track {\"id\":1,\"image\":\" 7\"} /--><!-- wp:playlist-track {\"i"
                    + "d\":1,\"image\":\"7abc\"} /--><!-- wp:playlist-track {\"id\":1,\"image\":-0} /--><!-- wp:playlist-tr"
                    + "ack {\"id\":1,\"image\":9223372036854775807} /--><!-- wp:playlist-track {\"id\":1,\"image\":92233720"
                    + "36854775808} /--><!-- wp:playlist-track {\"id\":1,\"image\":1e400} /--><!-- wp:playlist-track {\"id"
                    + "\":1,\"image\":true} /--><!-- wp:playlist-track {\"id\":1,\"image\":false} /--><!-- wp:playlist-trac"
                    + "k {\"id\":1,\"image\":null} /--><!-- wp:playlist-track {\"id\":1,\"image\":[1]} /--><!-- wp:playlist"
                    + "-track {\"id\":1,\"image\":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"image\":[]} /--><!-- wp"
                    + ":playlist-track {\"id\":1,\"image\":\"a\\u0000b\"} /--><!-- wp:playlist-track {\"id\":1,\"image\":0}"
                    + " /--><!-- wp:playlist-track {\"id\":1,\"image\":\"0\"} /--><!-- wp:playlist-track {\"id\":1,\"image"
                    + "\":\"\"} /--><!-- wp:playlist-track {\"id\":1,\"image\":1.5} /--><!-- wp:playlist-track {\"id\":1,\""
                    + "image\":-3} /--><!-- wp:playlist-track {\"id\":1,\"image\":7} /-->{close}";

    static final String CAST_IMAGE_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}<img class=\"wp-"
                    + "block-playlist-track__image\" src=\"http://3.7\" alt=\"\" />{unknown}{play}{li}{track-context:1} {bu"
                    + "tton}<img class=\"wp-block-playlist-track__image\" src=\"http://1e1\" alt=\"\" />{unknown}{play}{li}"
                    + "{track-context:2} {button}<img class=\"wp-block-playlist-track__image\" src=\"http://7\" alt=\"\" />"
                    + "{unknown}{play}{li}{track-context:3} {button}<img class=\"wp-block-playlist-track__image\" src=\"htt"
                    + "p://7abc\" alt=\"\" />{unknown}{play}{li}{track-context:4} {button}{unknown}{play}{li}{track-context"
                    + ":5} {button}{unknown}{play}{li}{track-context:6} {button}{unknown}{play}{li}{track-context:7} {butto"
                    + "n}{unknown}{play}{li}{track-context:8} {button}{unknown}{play}{li}{track-context:9} {button}{unknown"
                    + "}{play}{li}{track-context:10} {button}{unknown}{play}{li}{track-context:11} {button}{unknown}{play}{"
                    + "li}{track-context:12} {button}{unknown}{play}{li}{track-context:13} {button}{unknown}{play}{li}{trac"
                    + "k-context:14} {button}<img class=\"wp-block-playlist-track__image\" src=\"http://ab\" alt=\"\" />{un"
                    + "known}{play}{li}{track-context:15} {button}{unknown}{play}{li}{track-context:16} {button}{unknown}{p"
                    + "lay}{li}{track-context:17} {button}{unknown}{play}{li}{track-context:18} {button}{unknown}{play}{li}"
                    + "{track-context:19} {button}{unknown}{play}{li}{track-context:20} {button}{unknown}{play}</ol></figur"
                    + "e>";

    static final String CAST_IMAGE_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",\"title\":\"Unknown title\",\""
                    + "artist\":\"\",\"album\":\"\",\"image\":\"http://3.7\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown titl"
                    + "e\"},\"track-1\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":"
                    + "\"http://1e1\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-2\":{\"url\":\"\",\"title"
                    + "\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"http://7\",\"imageAlt\":\"\",\"ariaL"
                    + "abel\":\"Unknown title\"},\"track-3\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"al"
                    + "bum\":\"\",\"image\":\"http://7abc\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-4\":"
                    + "{\"url\":\"\",{unknown}},\"track-5\":{\"url\":\"\",{unknown}},\"track-6\":{\"url\":\"\",{unknown}},"
                    + "\"track-7\":{\"url\":\"\",{unknown}},\"track-8\":{\"url\":\"\",{unknown}},\"track-9\":{\"url\":\"\","
                    + "{unknown}},\"track-10\":{\"url\":\"\",{unknown}},\"track-11\":{\"url\":\"\",{unknown}},\"track-12\":"
                    + "{\"url\":\"\",{unknown}},\"track-13\":{\"url\":\"\",{unknown}},\"track-14\":{\"url\":\"\",\"title\":"
                    + "\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"http://ab\",\"imageAlt\":\"\",\"ariaLab"
                    + "el\":\"Unknown title\"},\"track-15\":{\"url\":\"\",{unknown}},\"track-16\":{\"url\":\"\",\"title\":"
                    + "\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"http://0\",\"imageAlt\":\"\",\"ariaLabe"
                    + "l\":\"Unknown title\"},\"track-17\":{\"url\":\"\",{unknown}},\"track-18\":{\"url\":\"\",{unknown}},"
                    + "\"track-19\":{\"url\":\"\",{unknown}},\"track-20\":{\"url\":\"\",{unknown}}}}}}";

    static final List<String> CAST_IMAGE_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_IMAGE_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** imageAlt casts. */
    static final String CAST_IMAGEALT_IN =
            "{open}<!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"3.7\"} /--><"
                    + "!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"1e1\"} /--><!-- wp:"
                    + "playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\" 7\"} /--><!-- wp:playlist"
                    + "-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"7abc\"} /--><!-- wp:playlist-track"
                    + " {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":-0} /--><!-- wp:playlist-track {\"id\":1,"
                    + "\"image\":\"https://e.org/i.jpg\",\"imageAlt\":9223372036854775807} /--><!-- wp:playlist-track {\"id"
                    + "\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":9223372036854775808} /--><!-- wp:playlist-track "
                    + "{\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":1e400} /--><!-- wp:playlist-track {\"id\":1"
                    + ",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":true} /--><!-- wp:playlist-track {\"id\":1,\"image\""
                    + ":\"https://e.org/i.jpg\",\"imageAlt\":false} /--><!-- wp:playlist-track {\"id\":1,\"image\":\"https:"
                    + "//e.org/i.jpg\",\"imageAlt\":null} /--><!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i."
                    + "jpg\",\"imageAlt\":[1]} /--><!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"ima"
                    + "geAlt\":{\"a\":1}} /--><!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt"
                    + "\":[]} /--><!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"a\\u000"
                    + "0b\"} /--><!-- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":0} /--><!-"
                    + "- wp:playlist-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"0\"} /--><!-- wp:play"
                    + "list-track {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\"} /--><!-- wp:playlist-track"
                    + " {\"id\":1,\"image\":\"https://e.org/i.jpg\",\"imageAlt\":1.5} /--><!-- wp:playlist-track {\"id\":1,"
                    + "\"image\":\"https://e.org/i.jpg\",\"imageAlt\":-3} /--><!-- wp:playlist-track {\"id\":1,\"image\":\""
                    + "https://e.org/i.jpg\",\"imageAlt\":7} /-->{close}";

    static final String CAST_IMAGEALT_HTML =
            "<figure {figure-context:playlist-1:21} data-wp-interactive=\"core/playlist\" class=\"wp-block-playli"
                    + "st\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}<img class=\"wp-"
                    + "block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"3.7\" />{unknown}{play}{li}{track-co"
                    + "ntext:1} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"1e1"
                    + "\" />{unknown}{play}{li}{track-context:2} {button}<img class=\"wp-block-playlist-track__image\" src="
                    + "\"https://e.org/i.jpg\" alt=\" 7\" />{unknown}{play}{li}{track-context:3} {button}<img class=\"wp-bl"
                    + "ock-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"7abc\" />{unknown}{play}{li}{track-con"
                    + "text:4} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" /"
                    + ">{unknown}{play}{li}{track-context:5} {button}<img class=\"wp-block-playlist-track__image\" src=\"ht"
                    + "tps://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:6} {button}<img class=\"wp-block-pl"
                    + "aylist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:7} {b"
                    + "utton}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}"
                    + "{play}{li}{track-context:8} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.or"
                    + "g/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:9} {button}<img class=\"wp-block-playlist-tra"
                    + "ck__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:10} {button}<im"
                    + "g class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li"
                    + "}{track-context:11} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg"
                    + "\" alt=\"\" />{unknown}{play}{li}{track-context:12} {button}<img class=\"wp-block-playlist-track__im"
                    + "age\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:13} {button}<img clas"
                    + "s=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{trac"
                    + "k-context:14} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt="
                    + "\"a\u0000b\" />{unknown}{play}{li}{track-context:15} {button}<img class=\"wp-block-playlist-track__i"
                    + "mage\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:16} {button}<img cla"
                    + "ss=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"0\" />{unknown}{play}{li}{tr"
                    + "ack-context:17} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" al"
                    + "t=\"\" />{unknown}{play}{li}{track-context:18} {button}<img class=\"wp-block-playlist-track__image\""
                    + " src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-context:19} {button}<img class=\"w"
                    + "p-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" />{unknown}{play}{li}{track-con"
                    + "text:20} {button}<img class=\"wp-block-playlist-track__image\" src=\"https://e.org/i.jpg\" alt=\"\" "
                    + "/>{unknown}{play}</ol></figure>";

    static final String CAST_IMAGEALT_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"\",\"title\":\"Unknown title\",\""
                    + "artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"3.7\",\"ariaLabel\":\""
                    + "Unknown title\"},\"track-1\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\""
                    + "\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"1e1\",\"ariaLabel\":\"Unknown title\"},\"track-2"
                    + "\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.or"
                    + "g/i.jpg\",\"imageAlt\":\"7\",\"ariaLabel\":\"Unknown title\"},\"track-3\":{\"url\":\"\",\"title\":\""
                    + "Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"7abc"
                    + "\",\"ariaLabel\":\"Unknown title\"},\"track-4\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\""
                    + ":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown tit"
                    + "le\"},\"track-5\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\""
                    + ":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-6\":{\"url\":\""
                    + "\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"im"
                    + "ageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-7\":{\"url\":\"\",\"title\":\"Unknown title\""
                    + ",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\""
                    + "Unknown title\"},\"track-8\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\""
                    + "\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-9\":"
                    + "{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i"
                    + ".jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-10\":{\"url\":\"\",\"title\":\"Unk"
                    + "nown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ar"
                    + "iaLabel\":\"Unknown title\"},\"track-11\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\","
                    + "\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},"
                    + "\"track-12\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"ht"
                    + "tps://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-13\":{\"url\":\"\",\""
                    + "title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAl"
                    + "t\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-14\":{\"url\":\"\",\"title\":\"Unknown title\",\"a"
                    + "rtist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"ab\",\"ariaLabel\":\"Un"
                    + "known title\"},\"track-15\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\""
                    + ",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-16\":{"
                    + "\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i."
                    + "jpg\",\"imageAlt\":\"0\",\"ariaLabel\":\"Unknown title\"},\"track-17\":{\"url\":\"\",\"title\":\"Unk"
                    + "nown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ar"
                    + "iaLabel\":\"Unknown title\"},\"track-18\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\","
                    + "\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},"
                    + "\"track-19\":{\"url\":\"\",\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"ht"
                    + "tps://e.org/i.jpg\",\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"},\"track-20\":{\"url\":\"\",\""
                    + "title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"https://e.org/i.jpg\",\"imageAl"
                    + "t\":\"\",\"ariaLabel\":\"Unknown title\"}}}}}";

    static final List<String> CAST_IMAGEALT_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_IMAGEALT_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** waveformStyle casts. */
    static final String CAST_WAVEFORMSTYLE_IN =
            "<!-- wp:playlist {\"waveformStyle\":\"3.7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":\"1e1\"} --><figure class"
                    + "=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"wa"
                    + "veformStyle\":\" 7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklis"
                    + "t\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":\"7abc\"} --><figure class=\"wp-block-playlist\""
                    + "><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":-0} --><"
                    + "figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:pl"
                    + "aylist {\"waveformStyle\":9223372036854775807} --><figure class=\"wp-block-playlist\"><ol class=\"wp"
                    + "-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":9223372036854775808} --"
                    + "><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:"
                    + "playlist {\"waveformStyle\":1e400} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playl"
                    + "ist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":true} --><figure class=\"wp-block-p"
                    + "laylist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\""
                    + ":false} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{clos"
                    + "e}<!-- wp:playlist {\"waveformStyle\":null} --><figure class=\"wp-block-playlist\"><ol class=\"wp-bl"
                    + "ock-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":[1]} --><figure class=\"wp"
                    + "-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"wavefor"
                    + "mStyle\":{\"a\":1}} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist"
                    + "\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":[]} --><figure class=\"wp-block-playlist\"><ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":\"a\\u0000b\"} "
                    + "--><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- w"
                    + "p:playlist {\"waveformStyle\":0} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlis"
                    + "t__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":\"0\"} --><figure class=\"wp-block-pl"
                    + "aylist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":"
                    + "\"\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}"
                    + "<!-- wp:playlist {\"waveformStyle\":1.5} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block"
                    + "-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformStyle\":-3} --><figure class=\"wp-blo"
                    + "ck-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformSty"
                    + "le\":7} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{clos"
                    + "e}";

    static final String CAST_WAVEFORMSTYLE_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-2:1} data-wp-interactive=\"core/playlist\" class=\"wp-b"
                    + "lock-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unkn"
                    + "own}{play}</ol></figure><figure {figure-context:playlist-3:1} data-wp-interactive=\"core/playlist\" "
                    + "class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {"
                    + "button}{unknown}{play}</ol></figure><figure {figure-context:playlist-4:1} data-wp-interactive=\"core"
                    + "/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-"
                    + "context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-5:1} data-wp-intera"
                    + "ctive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\""
                    + ">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-6:1} da"
                    + "ta-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist_"
                    + "_tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:play"
                    + "list-7:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-blo"
                    + "ck-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-"
                    + "context:playlist-8:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><fig"
                    + "ure {figure-context:playlist-9:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">"
                    + "{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol><"
                    + "/figure><figure {figure-context:playlist-10:1} data-wp-interactive=\"core/playlist\" class=\"wp-bloc"
                    + "k-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown"
                    + "}{play}</ol></figure><figure {figure-context:playlist-11:1} data-wp-interactive=\"core/playlist\" cl"
                    + "ass=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {bu"
                    + "tton}{unknown}{play}</ol></figure><figure {figure-context:playlist-12:1} data-wp-interactive=\"core/"
                    + "playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-c"
                    + "ontext:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-13:1} data-wp-intera"
                    + "ctive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\""
                    + ">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-14:1} d"
                    + "ata-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist"
                    + "__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:pla"
                    + "ylist-15:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figur"
                    + "e-context:playlist-16:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol"
                    + " class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><"
                    + "figure {figure-context:playlist-17:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-18:1} data-wp-interactive=\"core/playlist\" class=\"wp-"
                    + "block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unk"
                    + "nown}{play}</ol></figure><figure {figure-context:playlist-19:1} data-wp-interactive=\"core/playlist"
                    + "\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0"
                    + "} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-20:1} data-wp-interactive=\""
                    + "core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{tr"
                    + "ack-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-21:1} data-wp-i"
                    + "nteractive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__trackl"
                    + "ist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>";

    static final String CAST_WAVEFORMSTYLE_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-3"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-4\":{\"tracks\""
                    + ":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-5\":{\"tracks\":{\"track-0\":"
                    + "{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-6\":{\"tracks\":{\"track-0\":{\"url\":\"htt"
                    + "ps://e.org/a.mp3\",{unknown}}}},\"playlist-7\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.m"
                    + "p3\",{unknown}}}},\"playlist-8\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}"
                    + "}}},\"playlist-9\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist"
                    + "-10\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-11\":{\"trac"
                    + "ks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-12\":{\"tracks\":{\"track"
                    + "-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-13\":{\"tracks\":{\"track-0\":{\"url\""
                    + ":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-14\":{\"tracks\":{\"track-0\":{\"url\":\"https://e."
                    + "org/a.mp3\",{unknown}}}},\"playlist-15\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{"
                    + "unknown}}}},\"playlist-16\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},"
                    + "\"playlist-17\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-18"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-19\":{\"tracks"
                    + "\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-20\":{\"tracks\":{\"track-0"
                    + "\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-21\":{\"tracks\":{\"track-0\":{\"url\":"
                    + "\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> CAST_WAVEFORMSTYLE_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_WAVEFORMSTYLE_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** waveformColor casts. */
    static final String CAST_WAVEFORMCOLOR_IN =
            "<!-- wp:playlist {\"waveformColor\":\"3.7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":\"1e1\"} --><figure class"
                    + "=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"wa"
                    + "veformColor\":\" 7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklis"
                    + "t\">{tid}{close}<!-- wp:playlist {\"waveformColor\":\"7abc\"} --><figure class=\"wp-block-playlist\""
                    + "><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":-0} --><"
                    + "figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:pl"
                    + "aylist {\"waveformColor\":9223372036854775807} --><figure class=\"wp-block-playlist\"><ol class=\"wp"
                    + "-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":9223372036854775808} --"
                    + "><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:"
                    + "playlist {\"waveformColor\":1e400} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playl"
                    + "ist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":true} --><figure class=\"wp-block-p"
                    + "laylist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\""
                    + ":false} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{clos"
                    + "e}<!-- wp:playlist {\"waveformColor\":null} --><figure class=\"wp-block-playlist\"><ol class=\"wp-bl"
                    + "ock-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":[1]} --><figure class=\"wp"
                    + "-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"wavefor"
                    + "mColor\":{\"a\":1}} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist"
                    + "\">{tid}{close}<!-- wp:playlist {\"waveformColor\":[]} --><figure class=\"wp-block-playlist\"><ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":\"a\\u0000b\"} "
                    + "--><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- w"
                    + "p:playlist {\"waveformColor\":0} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlis"
                    + "t__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":\"0\"} --><figure class=\"wp-block-pl"
                    + "aylist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":"
                    + "\"\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}"
                    + "<!-- wp:playlist {\"waveformColor\":1.5} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block"
                    + "-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformColor\":-3} --><figure class=\"wp-blo"
                    + "ck-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"waveformCol"
                    + "or\":7} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{clos"
                    + "e}";

    static final String CAST_WAVEFORMCOLOR_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"3.7\"{wave-end}<o"
                    + "l class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>"
                    + "<figure {figure-context:playlist-2:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"1e1\"{wave-end}<o"
                    + "l class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>"
                    + "<figure {figure-context:playlist-3:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\" 7\"{wave-end}<ol"
                    + " class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><"
                    + "figure {figure-context:playlist-4:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist"
                    + "\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"7abc\"{wave-end}<o"
                    + "l class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>"
                    + "<figure {figure-context:playlist-5:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-6:1} data-wp-interactive=\"core/playlist\" class=\"wp-b"
                    + "lock-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unkn"
                    + "own}{play}</ol></figure><figure {figure-context:playlist-7:1} data-wp-interactive=\"core/playlist\" "
                    + "class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {"
                    + "button}{unknown}{play}</ol></figure><figure {figure-context:playlist-8:1} data-wp-interactive=\"core"
                    + "/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-"
                    + "context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-9:1} data-wp-intera"
                    + "ctive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\""
                    + ">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-10:1} d"
                    + "ata-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist"
                    + "__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:pla"
                    + "ylist-11:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figur"
                    + "e-context:playlist-12:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol"
                    + " class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><"
                    + "figure {figure-context:playlist-13:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-14:1} data-wp-interactive=\"core/playlist\" class=\"wp-"
                    + "block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unk"
                    + "nown}{play}</ol></figure><figure {figure-context:playlist-15:1} data-wp-interactive=\"core/playlist"
                    + "\" class=\"wp-block-playlist\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-playe"
                    + "r-color=\"a\u0000b\"{wave-end}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {butt"
                    + "on}{unknown}{play}</ol></figure><figure {figure-context:playlist-16:1} data-wp-interactive=\"core/pl"
                    + "aylist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-con"
                    + "text:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-17:1} data-wp-interact"
                    + "ive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{"
                    + "li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-18:1} dat"
                    + "a-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__"
                    + "tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playl"
                    + "ist-19:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-blo"
                    + "ck-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-"
                    + "context:playlist-20:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol c"
                    + "lass=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><fi"
                    + "gure {figure-context:playlist-21:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist"
                    + "\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</o"
                    + "l></figure>";

    static final String CAST_WAVEFORMCOLOR_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-3"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-4\":{\"tracks\""
                    + ":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-5\":{\"tracks\":{\"track-0\":"
                    + "{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-6\":{\"tracks\":{\"track-0\":{\"url\":\"htt"
                    + "ps://e.org/a.mp3\",{unknown}}}},\"playlist-7\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.m"
                    + "p3\",{unknown}}}},\"playlist-8\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}"
                    + "}}},\"playlist-9\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist"
                    + "-10\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-11\":{\"trac"
                    + "ks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-12\":{\"tracks\":{\"track"
                    + "-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-13\":{\"tracks\":{\"track-0\":{\"url\""
                    + ":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-14\":{\"tracks\":{\"track-0\":{\"url\":\"https://e."
                    + "org/a.mp3\",{unknown}}}},\"playlist-15\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{"
                    + "unknown}}}},\"playlist-16\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},"
                    + "\"playlist-17\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-18"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-19\":{\"tracks"
                    + "\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-20\":{\"tracks\":{\"track-0"
                    + "\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-21\":{\"tracks\":{\"track-0\":{\"url\":"
                    + "\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> CAST_WAVEFORMCOLOR_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_WAVEFORMCOLOR_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** showPlayButtonArtwork casts. */
    static final String CAST_SHOWPLAYBUTTONARTWORK_IN =
            "<!-- wp:playlist {\"showPlayButtonArtwork\":\"3.7\"} --><figure class=\"wp-block-playlist\"><ol clas"
                    + "s=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":\"1e1\"} "
                    + "--><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- w"
                    + "p:playlist {\"showPlayButtonArtwork\":\" 7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-"
                    + "block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":\"7abc\"} --><fi"
                    + "gure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:play"
                    + "list {\"showPlayButtonArtwork\":-0} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-play"
                    + "list__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":9223372036854775807} --><f"
                    + "igure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:pla"
                    + "ylist {\"showPlayButtonArtwork\":9223372036854775808} --><figure class=\"wp-block-playlist\"><ol cla"
                    + "ss=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":1e400} -"
                    + "-><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp"
                    + ":playlist {\"showPlayButtonArtwork\":true} --><figure class=\"wp-block-playlist\"><ol class=\"wp-blo"
                    + "ck-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":false} --><figure c"
                    + "lass=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {"
                    + "\"showPlayButtonArtwork\":null} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist"
                    + "__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":[1]} --><figure class=\"wp-blo"
                    + "ck-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayBut"
                    + "tonArtwork\":{\"a\":1}} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__trackl"
                    + "ist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":[]} --><figure class=\"wp-block-playli"
                    + "st\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwor"
                    + "k\":\"a\\u0000b\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\""
                    + ">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":0} --><figure class=\"wp-block-playlist\"><"
                    + "ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":\""
                    + "0\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<"
                    + "!-- wp:playlist {\"showPlayButtonArtwork\":\"\"} --><figure class=\"wp-block-playlist\"><ol class=\""
                    + "wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":1.5} --><figu"
                    + "re class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playli"
                    + "st {\"showPlayButtonArtwork\":-3} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playli"
                    + "st__tracklist\">{tid}{close}<!-- wp:playlist {\"showPlayButtonArtwork\":7} --><figure class=\"wp-blo"
                    + "ck-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}";

    static final String CAST_SHOWPLAYBUTTONARTWORK_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-2:1} data-wp-interactive=\"core/playlist\" class=\"wp-b"
                    + "lock-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unkn"
                    + "own}{play}</ol></figure><figure {figure-context:playlist-3:1} data-wp-interactive=\"core/playlist\" "
                    + "class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {"
                    + "button}{unknown}{play}</ol></figure><figure {figure-context:playlist-4:1} data-wp-interactive=\"core"
                    + "/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-"
                    + "context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-5:1} data-wp-intera"
                    + "ctive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\""
                    + ">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-6:1} da"
                    + "ta-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist_"
                    + "_tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:play"
                    + "list-7:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-blo"
                    + "ck-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-"
                    + "context:playlist-8:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><fig"
                    + "ure data-wp-context=\"{&quot;playlistId&quot;:&quot;playlist-9&quot;,&quot;currentId&quot;:&quot;tra"
                    + "ck-0&quot;,&quot;isPlaying&quot;:false,&quot;tracks&quot;:[&quot;track-0&quot;],&quot;waveformStyle&"
                    + "quot;:&quot;bars&quot;,&quot;showPlayButtonArtwork&quot;:true,&quot;labelPauseTrack&quot;:&quot;Paus"
                    + "e&quot;,&quot;labelSelectTrack&quot;:&quot;Play&quot;}\" data-wp-interactive=\"core/playlist\" class"
                    + "=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {butto"
                    + "n}{unknown}{play}</ol></figure><figure {figure-context:playlist-10:1} data-wp-interactive=\"core/pla"
                    + "ylist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-cont"
                    + "ext:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-11:1} data-wp-interacti"
                    + "ve=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{l"
                    + "i}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-12:1} data"
                    + "-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__t"
                    + "racklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playli"
                    + "st-13:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-bloc"
                    + "k-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-c"
                    + "ontext:playlist-14:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><fig"
                    + "ure {figure-context:playlist-15:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\""
                    + ">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol>"
                    + "</figure><figure {figure-context:playlist-16:1} data-wp-interactive=\"core/playlist\" class=\"wp-blo"
                    + "ck-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknow"
                    + "n}{play}</ol></figure><figure {figure-context:playlist-17:1} data-wp-interactive=\"core/playlist\" c"
                    + "lass=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {b"
                    + "utton}{unknown}{play}</ol></figure><figure {figure-context:playlist-18:1} data-wp-interactive=\"core"
                    + "/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-"
                    + "context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-19:1} data-wp-inter"
                    + "active=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist"
                    + "\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-20:1}"
                    + " data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playli"
                    + "st__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:p"
                    + "laylist-21:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp"
                    + "-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>";

    static final String CAST_SHOWPLAYBUTTONARTWORK_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-3"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-4\":{\"tracks\""
                    + ":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-5\":{\"tracks\":{\"track-0\":"
                    + "{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-6\":{\"tracks\":{\"track-0\":{\"url\":\"htt"
                    + "ps://e.org/a.mp3\",{unknown}}}},\"playlist-7\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.m"
                    + "p3\",{unknown}}}},\"playlist-8\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}"
                    + "}}},\"playlist-9\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist"
                    + "-10\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-11\":{\"trac"
                    + "ks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-12\":{\"tracks\":{\"track"
                    + "-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-13\":{\"tracks\":{\"track-0\":{\"url\""
                    + ":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-14\":{\"tracks\":{\"track-0\":{\"url\":\"https://e."
                    + "org/a.mp3\",{unknown}}}},\"playlist-15\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{"
                    + "unknown}}}},\"playlist-16\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},"
                    + "\"playlist-17\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-18"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-19\":{\"tracks"
                    + "\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-20\":{\"tracks\":{\"track-0"
                    + "\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-21\":{\"tracks\":{\"track-0\":{\"url\":"
                    + "\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> CAST_SHOWPLAYBUTTONARTWORK_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_SHOWPLAYBUTTONARTWORK_STYLES =
            List.of("wp-block-playlist-track", "wp-block-playlist");

    /** showImages casts. */
    static final String CAST_SHOWIMAGES_IN =
            "<!-- wp:playlist {\"showImages\":\"3.7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-bloc"
                    + "k-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":\"1e1\"} --><figure class=\"wp-"
                    + "block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImag"
                    + "es\":\" 7\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}"
                    + "{close}<!-- wp:playlist {\"showImages\":\"7abc\"} --><figure class=\"wp-block-playlist\"><ol class="
                    + "\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":-0} --><figure class="
                    + "\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"sho"
                    + "wImages\":9223372036854775807} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist_"
                    + "_tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":9223372036854775808} --><figure class=\"wp"
                    + "-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showIma"
                    + "ges\":1e400} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}"
                    + "{close}<!-- wp:playlist {\"showImages\":true} --><figure class=\"wp-block-playlist\"><ol class=\"wp-"
                    + "block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":false} --><figure class=\"w"
                    + "p-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showIm"
                    + "ages\":null} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}"
                    + "{close}<!-- wp:playlist {\"showImages\":[1]} --><figure class=\"wp-block-playlist\"><ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":{\"a\":1}} --><figure class="
                    + "\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"sho"
                    + "wImages\":[]} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid"
                    + "}{close}<!-- wp:playlist {\"showImages\":\"a\\u0000b\"} --><figure class=\"wp-block-playlist\"><ol c"
                    + "lass=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":0} --><figure cla"
                    + "ss=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\""
                    + "showImages\":\"0\"} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist"
                    + "\">{tid}{close}<!-- wp:playlist {\"showImages\":\"\"} --><figure class=\"wp-block-playlist\"><ol cla"
                    + "ss=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\"showImages\":1.5} --><figure cla"
                    + "ss=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{tid}{close}<!-- wp:playlist {\""
                    + "showImages\":-3} --><figure class=\"wp-block-playlist\"><ol class=\"wp-block-playlist__tracklist\">{"
                    + "tid}{close}<!-- wp:playlist {\"showImages\":7} --><figure class=\"wp-block-playlist\"><ol class=\"wp"
                    + "-block-playlist__tracklist\">{tid}{close}";

    static final String CAST_SHOWIMAGES_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-2:1} data-wp-interactive=\"core/playlist\" class=\"wp-b"
                    + "lock-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unkn"
                    + "own}{play}</ol></figure><figure {figure-context:playlist-3:1} data-wp-interactive=\"core/playlist\" "
                    + "class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {"
                    + "button}{unknown}{play}</ol></figure><figure {figure-context:playlist-4:1} data-wp-interactive=\"core"
                    + "/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-"
                    + "context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-5:1} data-wp-intera"
                    + "ctive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\""
                    + ">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-6:1} da"
                    + "ta-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist_"
                    + "_tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:play"
                    + "list-7:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-blo"
                    + "ck-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-"
                    + "context:playlist-8:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol cl"
                    + "ass=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><fig"
                    + "ure {figure-context:playlist-9:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">"
                    + "{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol><"
                    + "/figure><figure {figure-context:playlist-10:1} data-wp-interactive=\"core/playlist\" class=\"wp-bloc"
                    + "k-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown"
                    + "}{play}</ol></figure><figure {figure-context:playlist-11:1} data-wp-interactive=\"core/playlist\" cl"
                    + "ass=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {bu"
                    + "tton}{unknown}{play}</ol></figure><figure {figure-context:playlist-12:1} data-wp-interactive=\"core/"
                    + "playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-c"
                    + "ontext:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-13:1} data-wp-intera"
                    + "ctive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\""
                    + ">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-14:1} d"
                    + "ata-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist"
                    + "__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:pla"
                    + "ylist-15:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-b"
                    + "lock-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><figure {figur"
                    + "e-context:playlist-16:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol"
                    + " class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure><"
                    + "figure {figure-context:playlist-17:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unknown}{play}</"
                    + "ol></figure><figure {figure-context:playlist-18:1} data-wp-interactive=\"core/playlist\" class=\"wp-"
                    + "block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}{unk"
                    + "nown}{play}</ol></figure><figure {figure-context:playlist-19:1} data-wp-interactive=\"core/playlist"
                    + "\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0"
                    + "} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-20:1} data-wp-interactive=\""
                    + "core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__tracklist\">{li}{tr"
                    + "ack-context:0} {button}{unknown}{play}</ol></figure><figure {figure-context:playlist-21:1} data-wp-i"
                    + "nteractive=\"core/playlist\" class=\"wp-block-playlist\">{wave}<ol class=\"wp-block-playlist__trackl"
                    + "ist\">{li}{track-context:0} {button}{unknown}{play}</ol></figure>";

    static final String CAST_SHOWIMAGES_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}"
                    + "},\"playlist-2\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-3"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-4\":{\"tracks\""
                    + ":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-5\":{\"tracks\":{\"track-0\":"
                    + "{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-6\":{\"tracks\":{\"track-0\":{\"url\":\"htt"
                    + "ps://e.org/a.mp3\",{unknown}}}},\"playlist-7\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.m"
                    + "p3\",{unknown}}}},\"playlist-8\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}"
                    + "}}},\"playlist-9\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist"
                    + "-10\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-11\":{\"trac"
                    + "ks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-12\":{\"tracks\":{\"track"
                    + "-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-13\":{\"tracks\":{\"track-0\":{\"url\""
                    + ":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-14\":{\"tracks\":{\"track-0\":{\"url\":\"https://e."
                    + "org/a.mp3\",{unknown}}}},\"playlist-15\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{"
                    + "unknown}}}},\"playlist-16\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},"
                    + "\"playlist-17\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-18"
                    + "\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-19\":{\"tracks"
                    + "\":{\"track-0\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-20\":{\"tracks\":{\"track-0"
                    + "\":{\"url\":\"https://e.org/a.mp3\",{unknown}}}},\"playlist-21\":{\"tracks\":{\"track-0\":{\"url\":"
                    + "\"https://e.org/a.mp3\",{unknown}}}}}}";

    static final List<String> CAST_SHOWIMAGES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> CAST_SHOWIMAGES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** breaking values. */
    static final String INJECT_IN =
            "<!-- wp:playlist {\"waveformColor\":\"\\\"><x onerror=y>\",\"waveformGradient\":\"\\u0027 onmouseove"
                    + "r=\\u0027y\",\"waveformBackgroundColor\":\"</div><script>z</script>\"} --><figure class=\"wp-block-p"
                    + "laylist\"><ol class=\"wp-block-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"http"
                    + "s://e.org/a.mp3\\\"><script>x</script>\",\"title\":\"\\\"><script>alert(1)</script>\",\"artist\":\"<"
                    + "img src=x onerror=y>\",\"album\":\"\\u0027><b>\",\"length\":\"\\\"><i>\",\"image\":\"x\\\" onerror="
                    + "\\\"y\",\"imageAlt\":\"\\\"><svg onload=y>\"} /--><!-- wp:playlist-track {\"id\":2,\"src\":\"vbscrip"
                    + "t:x\",\"image\":\"data:text/html,<b>x</b>\"} /-->{close}";

    static final String INJECT_HTML =
            "<figure {figure-context:playlist-1:2} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"&quot;&gt;&lt;x o"
                    + "nerror=y&gt;\" data-waveform-player-gradient=\"&#039; onmouseover=&#039;y\" data-waveform-player-bac"
                    + "kground-color=\"&lt;/div&gt;&lt;script&gt;z&lt;/script&gt;\"{wave-end}<ol class=\"wp-block-playlist_"
                    + "_tracklist\">{li}{track-context:0} {button}<img class=\"wp-block-playlist-track__image\" src=\"http:"
                    + "//x%20onerror=y\" alt=\"&quot;&gt;&lt;svg onload=y&gt;\" />{title}&quot;&gt;&lt;script&gt;alert(1)&l"
                    + "t;/script&gt;</span><span class=\"wp-block-playlist-track__artist\">&lt;img src=x onerror=y&gt;</spa"
                    + "n></span><span class=\"wp-block-playlist-track__length\"><span class=\"screen-reader-text\">Duration"
                    + ": </span>&quot;&gt;&lt;i&gt;</span>{play}{li}{track-context:1} {button}<img class=\"wp-block-playlis"
                    + "t-track__image\" src=\"\" alt=\"\" />{unknown}{play}</ol></figure>";

    static final String INJECT_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/a.mp3scriptx/script"
                    + "\",\"title\":\"\\\">\",\"artist\":\"\",\"album\":\"'>\",\"image\":\"http://x%20onerror=y\",\"imageAl"
                    + "t\":\"\\\">\",\"ariaLabel\":\"\\\"> by  from the album '>\"},\"track-1\":{\"url\":\"\",{unknown}}}}}"
                    + "}";

    static final List<String> INJECT_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> INJECT_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** NULs in every text. */
    static final String NULS_IN =
            "<!-- wp:playlist {\"waveformColor\":\"c\\u0000d\"} --><figure class=\"wp-block-playlist\"><ol class="
                    + "\"wp-block-playlist__tracklist\"><!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a\\u0000b."
                    + "mp3\",\"title\":\"t\\u0000i\",\"artist\":\"a\\u0000r\",\"album\":\"a\\u0000l\",\"length\":\"1\\u0000"
                    + "2\",\"image\":\"https://e.org/i\\u0000j.jpg\",\"imageAlt\":\"a\\u0000t\"} /-->{close}";

    static final String NULS_HTML =
            "<figure {figure-context:playlist-1:1} data-wp-interactive=\"core/playlist\" class=\"wp-block-playlis"
                    + "t\"><div class=\"wp-block-playlist__waveform-player\" data-waveform-player-color=\"c\u0000d\"{wave-e"
                    + "nd}<ol class=\"wp-block-playlist__tracklist\">{li}{track-context:0} {button}<img class=\"wp-block-pl"
                    + "aylist-track__image\" src=\"https://e.org/ij.jpg\" alt=\"a\u0000t\" />{title}t\u0000i</span><span cl"
                    + "ass=\"wp-block-playlist-track__artist\">a\u0000r</span></span><span class=\"wp-block-playlist-track_"
                    + "_length\"><span class=\"screen-reader-text\">Duration: </span>1\u00002</span>{play}</ol></figure>";

    static final String NULS_STATE =
            "{\"playlists\":{\"playlist-1\":{\"tracks\":{\"track-0\":{\"url\":\"https://e.org/ab.mp3\",\"title\":"
                    + "\"ti\",\"artist\":\"ar\",\"album\":\"al\",\"image\":\"https://e.org/ij.jpg\",\"imageAlt\":\"at\",\"a"
                    + "riaLabel\":\"ti by ar from the album al\"}}}}}";

    static final List<String> NULS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> NULS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** a megabyte of each text. */
    static final int MEGABYTE_TEXTS_IN_LENGTH = 10_835_607;

    static final int MEGABYTE_TEXTS_LENGTH = 20_972_955;

    static final String MEGABYTE_TEXTS_MD5 = "886e24b1ca3e86c50de60630949b017d";

    static final String MEGABYTE_TEXTS_STATE_FIELDS =
            "{\"playlist-1.track-0.url\":[2097170,\"67162ae4af7eb48438da010b84a0aa0c\"],\"playlist-1.track-0.titl"
                    + "e\":[655359,\"7237ebfea3cbe897b512c05ddd08fb1e\"],\"playlist-1.track-0.artist\":[655359,\"7237ebfea3"
                    + "cbe897b512c05ddd08fb1e\"],\"playlist-1.track-0.album\":[655359,\"7237ebfea3cbe897b512c05ddd08fb1e\"]"
                    + ",\"playlist-1.track-0.image\":[2097170,\"fb7c774d89073797758c3812b045b973\"],\"playlist-1.track-0.im"
                    + "ageAlt\":[655359,\"7237ebfea3cbe897b512c05ddd08fb1e\"],\"playlist-1.track-0.ariaLabel\":[1966099,\"d"
                    + "9ba98a3caca03638192c7dcfc19094b\"]}";

    static final List<String> MEGABYTE_TEXTS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> MEGABYTE_TEXTS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** 20,000 tracks with every text. */
    static final int MANY_TRACKS_IN_LENGTH = 4_924_584;

    static final int MANY_TRACKS_LENGTH = 15_245_126;

    static final String MANY_TRACKS_MD5 = "d94d9e51e5ae26b516d74fede2b361b8";

    static final String MANY_TRACKS_STATE_FIELDS = "{\"count\":140000,\"md5\":\"cf7b68840939d1be86802990f458adec\"}";

    static final List<String> MANY_TRACKS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> MANY_TRACKS_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** 100,000 figure openings without a closing bracket. */
    static final int MANY_FIGURES_IN_LENGTH = 800_105;

    static final int MANY_FIGURES_LENGTH = 801_062;

    static final String MANY_FIGURES_MD5 = "e2357d70161c9159b4801af8721fd9f9";

    static final String MANY_FIGURES_STATE_FIELDS =
            "{\"playlist-1.track-0.url\":[19,\"fef561e615ae6611f5b258aca64ea7a8\"],\"playlist-1.track-0.title\":["
                    + "13,\"80ba26f176878a8c09fed91eec1847ac\"],\"playlist-1.track-0.artist\":[0,\"d41d8cd98f00b204e9800998"
                    + "ecf8427e\"],\"playlist-1.track-0.album\":[0,\"d41d8cd98f00b204e9800998ecf8427e\"],\"playlist-1.track"
                    + "-0.image\":[0,\"d41d8cd98f00b204e9800998ecf8427e\"],\"playlist-1.track-0.imageAlt\":[0,\"d41d8cd98f0"
                    + "0b204e9800998ecf8427e\"],\"playlist-1.track-0.ariaLabel\":[13,\"80ba26f176878a8c09fed91eec1847ac\"]}";

    static final List<String> MANY_FIGURES_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> MANY_FIGURES_STYLES = List.of("wp-block-playlist-track", "wp-block-playlist");

    /** 100,000 button-class elements and 1,000 tracks. */
    static final int MANY_BUTTONS_IN_LENGTH = 4_746_117;

    static final int MANY_BUTTONS_LENGTH = 5_179_410;

    static final String MANY_BUTTONS_MD5 = "e4d40d08f9ab088f7adadf086e78ef2a";

    static final String MANY_BUTTONS_STATE_FIELDS = "{\"count\":7000,\"md5\":\"0ed589e16253b70aacc9f6b987149950\"}";

    static final List<String> MANY_BUTTONS_MODULES = List.of("@wordpress/block-library/playlist/view");

    static final List<String> MANY_BUTTONS_STYLES =
            List.of("wp-block-html", "wp-block-playlist-track", "wp-block-playlist");

    // ---- the markers: repeated pieces of WordPress's output, written once here

    private static final String WAVE_END =
            "\n\t\tdata-wp-watch=\"callbacks.initWaveformPlayer\"\n\t\tdata-label-play=\"Play\""
                    + "\n\t\tdata-label-pause=\"Pause\"\n\t\tdata-label-seek=\"Seek\"\n\t\tdata-label-seek-value=\"%1$s of %2$s\"\n\t></div>";

    /** WordPress's markup for {@code html}: its markers written out. */
    static String html(String html) {
        String out = html.replace("{li}", "<li class=\"wp-block-playlist-track\"><button ")
                .replace(
                        "{unknown}",
                        "<span class=\"wp-block-playlist-track__content\"><span"
                                + " class=\"wp-block-playlist-track__title\">Unknown title</span></span>")
                .replace(
                        "{title}",
                        "<span class=\"wp-block-playlist-track__content\"><span"
                                + " class=\"wp-block-playlist-track__title\">")
                .replace("{wave}", "<div class=\"wp-block-playlist__waveform-player\"" + WAVE_END)
                .replace("{wave-end}", WAVE_END)
                .replace(
                        "{button}",
                        "data-wp-on--click=\"actions.changeTrack\" data-wp-bind--aria-current="
                                + "\"state.isCurrentTrack\" class=\"wp-block-playlist-track__button\">")
                .replace(
                        "{play}",
                        "<span class=\"screen-reader-text\" data-wp-text=\"state.trackButtonActionLabel\">"
                                + "Play</span></button></li>");
        StringBuilder done = new StringBuilder();
        int at = 0;
        while (true) {
            int figure = out.indexOf("{figure-context:", at);
            int track = out.indexOf("{track-context:", at);
            int next = figure < 0 ? track : track < 0 ? figure : Math.min(figure, track);
            if (next < 0) {
                return done.append(out, at, out.length()).toString();
            }
            int end = out.indexOf('}', next);
            done.append(out, at, next);
            String[] parts = out.substring(next + 1, end).split(":");
            if (parts[0].equals("track-context")) {
                done.append("data-wp-context=\"{&quot;trackId&quot;:&quot;track-")
                        .append(parts[1])
                        .append("&quot;}\"");
            } else {
                done.append("data-wp-context=\"{&quot;playlistId&quot;:&quot;")
                        .append(parts[1])
                        .append("&quot;,&quot;currentId&quot;:&quot;track-0&quot;,&quot;isPlaying&quot;:false,"
                                + "&quot;tracks&quot;:[");
                int count = Integer.parseInt(parts[2]);
                for (int i = 0; i < count; i++) {
                    done.append(i == 0 ? "" : ",")
                            .append("&quot;track-")
                            .append(i)
                            .append("&quot;");
                }
                done.append(
                        "],&quot;waveformStyle&quot;:&quot;bars&quot;,&quot;showPlayButtonArtwork&quot;:false,"
                                + "&quot;labelPauseTrack&quot;:&quot;Pause&quot;,&quot;labelSelectTrack&quot;:&quot;Play&quot;}\"");
            }
            at = end + 1;
        }
    }

    /** The markup given for {@code markup}: its markers written out. */
    static String markup(String markup) {
        return markup.replace("{tid}", "<!-- wp:playlist-track {\"id\":1,\"src\":\"https://e.org/a.mp3\"} /-->")
                .replace(
                        "{open}",
                        "<!-- wp:playlist --><figure class=\"wp-block-playlist\"><ol"
                                + " class=\"wp-block-playlist__tracklist\">")
                .replace("{close}", "</ol></figure><!-- /wp:playlist -->");
    }

    /** WordPress's {@code core/playlist} state for {@code state}: its markers written out. */
    static String state(String state) {
        return state.replace(
                "{unknown}",
                "\"title\":\"Unknown title\",\"artist\":\"\",\"album\":\"\",\"image\":\"\","
                        + "\"imageAlt\":\"\",\"ariaLabel\":\"Unknown title\"");
    }
}
