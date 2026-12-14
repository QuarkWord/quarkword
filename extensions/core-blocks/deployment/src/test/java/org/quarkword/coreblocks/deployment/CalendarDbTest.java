package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;

/**
 * {@code core/calendar} on both databases, on the list blocks' site (the cast of WordPress 7.1.3's php runs: same
 * titles, dates and statuses), with what WordPress writes for the same blocks on MySQL, its clock pinned to the second
 * each php run started. The links are this application's plain links: WordPress's pretty date links are written here
 * as the plain ones they stand for.
 */
class CalendarDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            CalendarDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            PinnedClock.class,
            Jdbc.class);

    static final String CAL = "<!-- wp:calendar /-->";

    static final String PRETTY = "/%year%/%monthnum%/%postname%/";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    Posts posts;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    PinnedClock clock;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    PostFixtures.ListSite site;

    String home;

    private final List<Runnable> undo = new ArrayList<>();

    private final Set<String> remembered = new HashSet<>();

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        option("date_format", TextNode.valueOf("F j, Y"));
        option("start_of_week", IntNode.valueOf(1));
        rawOption("permalink_structure", "");
        option("timezone_string", TextNode.valueOf("UTC"));
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        for (Runnable step : undo) {
            step.run();
        }
        undo.clear();
        remembered.clear();
        clock.set(PinnedClock.START);
        fixtures.cleanUp();
    }

    @Test
    void theCurrentMonthWhereTheRequestNamesNone() {
        // php: the current month in the site's zone, today marked, the days with posts linked, the nearest earlier
        // month with posts linked; on a single post, a category, a search, a page and a missing post too
        // php month from the request / (/)
        check(
                "",
                CAL,
                1797177066L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?year=2025 (/?year=2025)
        check(
                "year=2025",
                CAL,
                1797177080L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?monthnum=3 (/?monthnum=3)
        check(
                "monthnum=3",
                CAL,
                1797177083L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=2025&monthnum=0 (/?year=2025&monthnum=0)
        check(
                "year=2025&monthnum=0",
                CAL,
                1797177164L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=2025&w=0 (/?year=2025&w=0)
        check(
                "year=2025&w=0",
                CAL,
                1797177173L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=2025&w=1e400 (/?year=2025&w=1e400)
        check(
                "year=2025&w=1e400",
                CAL,
                1797177183L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=2025&w=abc (/?year=2025&w=abc)
        check(
                "year=2025&w=abc",
                CAL,
                1797177190L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?m[]=2025 (/?m[]=2025)
        check(
                "m[]=2025",
                CAL,
                1797177158L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?p={P:alpha} (/?p=4)
        check(
                "p=1",
                CAL,
                1797177105L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?cat={C:news} (/?cat=2)
        check(
                "cat=2",
                CAL,
                1797177109L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?s=Alpha (/?s=Alpha)
        check(
                "s=Alpha",
                CAL,
                1797177112L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?page_id={G:parent} (/?page_id=18)
        check(
                "page_id=18",
                CAL,
                1797177115L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month from the request /?p=99999 (/?p=99999)
        check(
                "p=99999",
                CAL,
                1797177117L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
    }

    @Test
    void theMonthTheRequestNames() {
        // php: monthnum and year when both are set, else the week w of m's year, else m
        // php month from the request /?m=2025 (/?m=2025)
        check(
                "m=2025",
                CAL,
                1797177069L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?m=202501 (/?m=202501)
        check(
                "m=202501",
                CAL,
                1797177071L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?m=20250120 (/?m=20250120)
        check(
                "m=20250120",
                CAL,
                1797177074L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?m=202503 (/?m=202503)
        check(
                "m=202503",
                CAL,
                1797177076L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?year=2025&monthnum=3 (/?year=2025&monthnum=3)
        check(
                "year=2025&monthnum=3",
                CAL,
                1797177086L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?year=2025&monthnum=3&day=15 (/?year=2025&monthnum=3&day=15)
        check(
                "year=2025&monthnum=3&day=15",
                CAL,
                1797177091L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?year=2025&w=10 (/?year=2025&w=10)
        check(
                "year=2025&w=10",
                CAL,
                1797177094L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?m=2025&w=10 (/?m=2025&w=10)
        check(
                "m=2025&w=10",
                CAL,
                1797177096L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?w=10 (/?w=10)
        check(
                "w=10",
                CAL,
                1797177100L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month from the request /?m=202501&w=1 (/?m=202501&w=1)
        check(
                "m=202501&w=1",
                CAL,
                1797177102L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=2025013 (/?m=2025013)
        check(
                "m=2025013",
                CAL,
                1797177143L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=2025x01 (/?m=2025x01)
        check(
                "m=2025x01",
                CAL,
                1797177156L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?year=02025&monthnum=03 (/?year=02025&monthnum=03)
        check(
                "year=02025&monthnum=03",
                CAL,
                1797177166L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=2025&w=3abc (/?m=2025&w=3abc)
        check(
                "m=2025&w=3abc",
                CAL,
                1797177193L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=2025&w=1 (/?m=2025&w=1)
        check(
                "m=2025&w=1",
                CAL,
                1797177420L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=2025&w=52 (/?m=2025&w=52)
        check(
                "m=2025&w=52",
                CAL,
                1797177422L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=2025&w=53 (/?m=2025&w=53)
        check(
                "m=2025&w=53",
                CAL,
                1797177426L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=2026&w=1 (/?m=2026&w=1)
        check(
                "m=2026&w=1",
                CAL,
                1797177428L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=1999&w=9 (/?m=1999&w=9)
        check(
                "m=1999&w=9",
                CAL,
                1797177431L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=0050&w=9 (/?m=0050&w=9)
        check(
                "m=0050&w=9",
                CAL,
                1797177433L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2050</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202612\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?m=0080&w=9 (/?m=0080&w=9)
        check(
                "m=0080&w=9",
                CAL,
                1797177436L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1980</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=0005&w=9 (/?m=0005&w=9)
        check(
                "m=0005&w=9",
                CAL,
                1797177440L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2005</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=0500&w=9 (/?m=0500&w=9)
        check(
                "m=0500&w=9",
                CAL,
                1797177449L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 0499</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?m=9999&w=60 (/?m=9999&w=60)
        check(
                "m=9999&w=60",
                CAL,
                1797177451L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 9998</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?m=9999&w=52 (/?m=9999&w=52)
        check(
                "m=9999&w=52",
                CAL,
                1797177455L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 9999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202612\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?m=2025&w=-3 (/?m=2025&w=-3)
        check(
                "m=2025&w=-3",
                CAL,
                1797177458L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=2025&w= 7 (/?m=2025&w= 7)
        check(
                "m=2025&w= 7",
                CAL,
                1797177460L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>February 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250210\" aria-label=\"Posts published on February 10, 2025\">10</a></td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202501\">&laquo; Jan</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202503\">Mar &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=1000&w=-1 (/?m=1000&w=-1)
        check(
                "m=1000&w=-1",
                CAL,
                1797177464L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 1000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=202503&w=1 (/?m=202503&w=1)
        check(
                "m=202503&w=1",
                CAL,
                1797177467L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php request /?year=2025&monthnum=3&w=1 (/?year=2025&monthnum=3&w=1)
        check(
                "year=2025&monthnum=3&w=1",
                CAL,
                1797177471L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=0000 (/?m=0000)
        check(
                "m=0000",
                CAL,
                1797177474L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=0 (/?m=0)
        check(
                "m=0",
                CAL,
                1797177477L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?m=00 (/?m=00)
        check(
                "m=00",
                CAL,
                1797177479L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?m=000000 (/?m=000000)
        check(
                "m=000000",
                CAL,
                1797177482L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 1999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
    }

    @Test
    void oddRequestValues() {
        // php: PHP's mktime lays the month out; dates the database cannot read find no day and no neighbour
        // php odd request /?m=0025 (/?m=0025)
        check(
                "m=0025",
                CAL,
                1797177120L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=0001 (/?m=0001)
        check(
                "m=0001",
                CAL,
                1797177122L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2001</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=0099 (/?m=0099)
        check(
                "m=0099",
                CAL,
                1797177127L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 1999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=0100 (/?m=0100)
        check(
                "m=0100",
                CAL,
                1797177130L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=0999 (/?m=0999)
        check(
                "m=0999",
                CAL,
                1797177132L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 0999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=1000 (/?m=1000)
        check(
                "m=1000",
                CAL,
                1797177135L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 1000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=202500 (/?m=202500)
        check(
                "m=202500",
                CAL,
                1797177138L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?m=202513 (/?m=202513)
        check(
                "m=202513",
                CAL,
                1797177141L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?m=99999999 (/?m=99999999)
        check(
                "m=99999999",
                CAL,
                1797177147L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 10007</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?m=9999 (/?m=9999)
        check(
                "m=9999",
                CAL,
                1797177149L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 9999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202612\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?m=99991231 (/?m=99991231)
        check(
                "m=99991231",
                CAL,
                1797177151L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 9999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202612\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=2025&monthnum=13 (/?year=2025&monthnum=13)
        check(
                "year=2025&monthnum=13",
                CAL,
                1797177161L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=10000&monthnum=1 (/?year=10000&monthnum=1)
        check(
                "year=10000&monthnum=1",
                CAL,
                1797177169L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 10000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php odd request /?year=2025&w=-1 (/?year=2025&w=-1)
        check(
                "year=2025&w=-1",
                CAL,
                1797177176L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>September 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?year=2025&w=53 (/?year=2025&w=53)
        check(
                "year=2025&w=53",
                CAL,
                1797177178L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?year=2025&w=54 (/?year=2025&w=54)
        check(
                "year=2025&w=54",
                CAL,
                1797177181L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?year=2025&w[]=1 (/?year=2025&w[]=1)
        check(
                "year=2025&w[]=1",
                CAL,
                1797177188L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php odd request /?m=2025&w=99999999999999999999 (/?m=2025&w=99999999999999999999)
        check(
                "m=2025&w=99999999999999999999",
                CAL,
                1797177196L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?year=99999999999&monthnum=3 (/?year=99999999999&monthnum=3)
        check(
                "year=99999999999&monthnum=3",
                CAL,
                1797177484L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 99999999999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?year=999999999&monthnum=3 (/?year=999999999&monthnum=3)
        check(
                "year=999999999&monthnum=3",
                CAL,
                1797177486L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 999999999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?year=2025&monthnum=99999999999 (/?year=2025&monthnum=99999999999)
        check(
                "year=2025&monthnum=99999999999",
                CAL,
                1797177488L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 8333335358</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php request /?year=25&monthnum=3 (/?year=25&monthnum=3)
        check(
                "year=25&monthnum=3",
                CAL,
                1797177490L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php request /?year=70&monthnum=3 (/?year=70&monthnum=3)
        check(
                "year=70&monthnum=3",
                CAL,
                1797177493L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1970</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request /?year=100&monthnum=3 (/?year=100&monthnum=3)
        check(
                "year=100&monthnum=3",
                CAL,
                1797177496L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php small year /?m=002503 (/?m=002503)
        check(
                "m=002503",
                CAL,
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php small year /?year=25&monthnum=3 (/?year=25&monthnum=3)
        check(
                "year=25&monthnum=3",
                CAL,
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php small year /?m=000501 (/?m=000501)
        check(
                "m=000501",
                CAL,
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2005</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php request monthnum=-3 (/?year=2025&monthnum=-3)
        check(
                "year=2025&monthnum=-3",
                CAL,
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php request year=-2025 (/?year=-2025&monthnum=3)
        check(
                "year=-2025&monthnum=3",
                CAL,
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void attributesOnlyUnderAYearAndMonthStructure() throws Exception {
        // php: with plain permalinks the attributes are ignored
        // php attributes under '' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1,\"year\":2025} /-->",
                1797177198L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3} /-->",
                1797177198L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '' (/)
        check(
                "",
                "<!-- wp:calendar {\"year\":2025} /-->",
                1797177198L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2025} /-->",
                1797177198L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        rawOption("permalink_structure", "/%year%/%postname%/");
        // php attributes under '/%year%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1,\"year\":2025} /-->",
                1797177205L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%year%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3} /-->",
                1797177205L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%year%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"year\":2025} /-->",
                1797177205L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%year%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2025} /-->",
                1797177205L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        rawOption("permalink_structure", "/%monthnum%/%postname%/");
        // php attributes under '/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1,\"year\":2025} /-->",
                1797177208L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3} /-->",
                1797177208L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"year\":2025} /-->",
                1797177208L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2025} /-->",
                1797177208L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php: under /%year%/%monthnum%/%postname%/ both attributes replace the request's month
        rawOption("permalink_structure", PRETTY);
        // php attributes under '/%year%/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1,\"year\":2025} /-->",
                1797177202L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php attributes under '/%year%/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3} /-->",
                1797177202L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%year%/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"year\":2025} /-->",
                1797177202L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php attributes under '/%year%/%monthnum%/%postname%/' (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2025} /-->",
                1797177202L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php attributes on a month archive, pretty (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar /-->",
                1797177219L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php attributes on a month archive, pretty (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar {\"month\":1,\"year\":2025} /-->",
                1797177219L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php attributes on a month archive, pretty (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar /-->",
                1797177219L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php cache keys: attribute pair equal to the request (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar {} /-->",
                1797177410L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php cache keys: attribute pair equal to the request (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar {\"month\":3,\"year\":2025} /-->",
                1797177410L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php cache keys: attribute pair equal to the request (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar {\"month\":\"3\",\"year\":2025} /-->",
                1797177410L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php cache keys: attribute pair equal to the request (/2025/03/)
        check(
                "year=2025&monthnum=3",
                "<!-- wp:calendar {\"month\":\"03\",\"year\":2025} /-->",
                1797177410L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void attributeValues() throws Exception {
        // php: the values the block type keeps, read with PHP's integer cast; a negative month is not used (D66)
        rawOption("permalink_structure", PRETTY);
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"3\",\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":0,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-1,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td><a href=\""
                        + home
                        + "/?m=2025-105\" aria-label=\"Posts published on January 1, 1970\">5</a></td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td><a href=\""
                        + home
                        + "/?m=2025-120\" aria-label=\"Posts published on January 1, 1970\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":13,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":2.5,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3.0,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1e1,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":true,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":null,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":[],\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":{},\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":9223372036854775807,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":9223372036854775808,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1e400,\"year\":2025} /-->",
                1797177214L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\" 3\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"3 \",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"03\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"0.0\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"1e1\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"3abc\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"-3\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=2025-303\" aria-label=\"Posts published on January 1, 1970\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=2025-315\" aria-label=\"Posts published on January 1, 1970\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"+3\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"0x1A\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\" \",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php month attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":\"3.5\",\"year\":2025} /-->",
                1797177413L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":1} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2001</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"3\"} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2003</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":0} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":-1} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March -0001</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":13} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2013</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2.5} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":3.0} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2003</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":1e1} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2010</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":true} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":null} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":[]} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":{}} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":9223372036854775807} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":9223372036854775808} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":1e400} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":25} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":999} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 0999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":1000} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":9999} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 9999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202612\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":10000} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 10000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute values, pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2026} /-->",
                1797177217L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"2025\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\" 2025\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"02025\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"2025abc\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"1e3\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"-1\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March -0001</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"99\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"70\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1970</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"69\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2069</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202612\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php year attribute texts (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":\"100\"} /-->",
                1797177416L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php: years and months far out, drawn as PHP's mktime draws them
        // php big attributes (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":999999999} /-->",
                1797177418L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 999999999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php big attributes (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":-999999999} /-->",
                1797177418L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March -999999999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php big attributes (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":999999999,\"year\":2025} /-->",
                1797177418L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 83335358</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php big attributes (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-999999999,\"year\":2025} /-->",
                1797177418L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> -83331309</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php big attributes (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":1000000000} /-->",
                1797177418L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1000000000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php big attributes (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1000000000,\"year\":2025} /-->",
                1797177418L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 83335358</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php cache keys of attribute pairs that read alike (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":1,\"year\":12} /-->",
                1797177406L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2012</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php cache keys of attribute pairs that read alike (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":11,\"year\":2} /-->",
                1797177406L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>November 2002</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php cache keys of attribute pairs that read alike (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":2025} /-->",
                1797177406L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php cache keys of attribute pairs that read alike (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":32,\"year\":\"025\"} /-->",
                1797177406L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2027</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php: negative months (MySQL reads 2025--3-01 as March; the labels are the Unix epoch's), far years, a
        // two-digit year linked as written
        // php negative month attribute -3 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-3,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=2025-303\" aria-label=\"Posts published on January 1, 1970\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=2025-315\" aria-label=\"Posts published on January 1, 1970\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php negative month attribute -1 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-1,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td><a href=\""
                        + home
                        + "/?m=2025-105\" aria-label=\"Posts published on January 1, 1970\">5</a></td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td><a href=\""
                        + home
                        + "/?m=2025-120\" aria-label=\"Posts published on January 1, 1970\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php negative month attribute -12 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-12,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2023</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php negative month attribute -13 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-13,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2023</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php negative month -2 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-2,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202501\">&laquo; Jan</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php negative month -5 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-5,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=2025-505\" aria-label=\"Posts published on January 1, 1970\">5</a></td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td><a href=\""
                        + home
                        + "/?m=2025-520\" aria-label=\"Posts published on January 1, 1970\">20</a></td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202503\">&laquo; Mar</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202506\">Jun &raquo;</a></span>\n\t</nav></div>");
        // php negative month -7 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":-7,\"year\":2025} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td><a href=\""
                        + home
                        + "/?m=2025-707\" aria-label=\"Posts published on January 1, 1970\">7</a></td><td><a href=\""
                        + home
                        + "/?m=2025-708\" aria-label=\"Posts published on January 1, 1970\">8</a></td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202506\">&laquo; Jun</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php big year attribute 1000000000 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":1000000000} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 1000000000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php big year attribute 99999999999 (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":99999999999} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 99999999999</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        // php small year attribute pretty (/)
        check(
                "",
                "<!-- wp:calendar {\"month\":3,\"year\":25} /-->",
                0L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php: in one request, attribute pairs whose texts run together are each their own month
        check(
                "",
                "[1/12]<!-- wp:calendar {\"month\":1,\"year\":12} /-->[11/2]<!-- wp:calendar {\"month\":11,\"year\":2} /-->"
                        + "[3/2025]<!-- wp:calendar {\"month\":3,\"year\":2025} /-->"
                        + "[32/025]<!-- wp:calendar {\"month\":32,\"year\":\"025\"} /-->",
                1797177406L,
                "[1/12]<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2012</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home
                        + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>[11/2]<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>November 2002</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home
                        + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>[3/2025]<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home
                        + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>[32/025]<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2027</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
    }

    @Test
    void weekStarts() throws Exception {
        // php: the header and the padding follow PHP's (int) of start_of_week; a negative start names no weekday
        // php start_of_week 0
        week(
                "0",
                1797177231L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 2
        week(
                "2",
                1797177235L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 3
        week(
                "3",
                1797177237L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 4
        week(
                "4",
                1797177240L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 5
        week(
                "5",
                1797177243L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 6
        week(
                "6",
                1797177246L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 7
        week(
                "7",
                1797177250L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week -1
        week(
                "-1",
                1797177253L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"\"></th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 8
        week(
                "8",
                1797177255L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 13
        week(
                "13",
                1797177258L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t<tr>\n\t\t<td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week 'x'
        week(
                "x",
                1797177260L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week ''
        week(
                "",
                1797177264L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week '1.5'
        week(
                "1.5",
                1797177266L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week ' 2'
        week(
                " 2",
                1797177269L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week '2abc'
        week(
                "2abc",
                1797177273L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php start_of_week '-0'
        week(
                "-0",
                1797177275L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // D63: WordPress's header breaks; the week starts on Sunday
        week(
                "9223372036854775807",
                1797177231L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // D63: WordPress's header breaks; the week starts on Sunday
        week(
                "9223372036854775808",
                1797177231L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void monthLayouts() {
        // php: each weekday a month can start on, leap years and centuries
        // php month layout 202409 (/?m=202409)
        check(
                "m=202409",
                CAL,
                1797177284L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>September 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202410 (/?m=202410)
        check(
                "m=202410",
                CAL,
                1797177286L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202411 (/?m=202411)
        check(
                "m=202411",
                CAL,
                1797177289L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>November 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202412 (/?m=202412)
        check(
                "m=202412",
                CAL,
                1797177291L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202501 (/?m=202501)
        check(
                "m=202501",
                CAL,
                1797177295L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202502 (/?m=202502)
        check(
                "m=202502",
                CAL,
                1797177297L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>February 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250210\" aria-label=\"Posts published on February 10, 2025\">10</a></td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202501\">&laquo; Jan</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202503\">Mar &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202503 (/?m=202503)
        check(
                "m=202503",
                CAL,
                1797177299L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>March 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"5\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250303\" aria-label=\"Posts published on March 3, 2025\">3</a></td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td>9</td>\n\t</tr>\n\t<tr>\n\t\t<td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td><a href=\""
                        + home
                        + "/?m=20250315\" aria-label=\"Posts published on March 15, 2025\">15</a></td><td>16</td>\n\t</tr>\n\t<tr>\n\t\t<td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td>\n\t</tr>\n\t<tr>\n\t\t<td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td>\n\t</tr>\n\t<tr>\n\t\t<td>31</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202502\">&laquo; Feb</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202506 (/?m=202506)
        check(
                "m=202506",
                CAL,
                1797177301L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>June 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td><a href=\""
                        + home
                        + "/?m=20250606\" aria-label=\"Posts published on June 6, 2025\">6</a></td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td>\n\t\t<td class=\"pad\" colspan=\"6\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202505\">&laquo; May</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202507\">Jul &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202602 (/?m=202602)
        check(
                "m=202602",
                CAL,
                1797177306L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>February 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        // php month layout 202102 (/?m=202102)
        check(
                "m=202102",
                CAL,
                1797177309L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>February 2021</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td>\n\t</tr>\n\t<tr>\n\t\t<td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td>\n\t</tr>\n\t<tr>\n\t\t<td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td>\n\t</tr>\n\t<tr>\n\t\t<td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month layout 200002 (/?m=200002)
        check(
                "m=200002",
                CAL,
                1797177312L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>February 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        // php month layout 190002 (/?m=190002)
        check(
                "m=190002",
                CAL,
                1797177314L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>February 1900</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void onlyPublishedPostsMarkDaysAndMonths() throws Exception {
        // php: a pending, a scheduled and a private post and a page mark no day and link no month; a protected post
        // counts; an administrator sees the same
        posted("Pending", "2025-04-10T10:00:00Z", "pending");
        fixtures.create(PostFixtures.post("Prot", "<p>x</p>")
                .author(site.alice().id())
                .password("pw")
                .dateGmt(Instant.parse("2025-06-10T10:00:00Z")));
        fixtures.create(PostFixtures.page("Pg", "<p>x</p>").dateGmt(Instant.parse("2025-04-11T10:00:00Z")));
        posted("Fut", "2030-04-14T10:00:00Z", "future");
        posted("Priv2", "2024-04-14T10:00:00Z", "private");
        // php: the two calendars (the attributes are not read under plain permalinks)
        String expected =
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>April 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202503\">&laquo; Mar</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home
                        + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div><div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>April 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202503\">&laquo; Mar</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>";
        check("m=202504", CAL + "<!-- wp:calendar {\"month\":4,\"year\":2025} /-->", 1797177317L, expected);
        assertThat(as(site.alice().id(), "m=202504", CAL))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>April 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td>13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td>\n\t\t<td class=\"pad\" colspan=\"4\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                                + home
                                + "/?m=202503\">&laquo; Mar</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202505\">May &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void daysAndNeighbours() throws Exception {
        // php: a day of several posts is linked once, its label the date; the first and last seconds of a month
        // count; neighbours across years
        posted("A <b>b</b> & \"c\"", "2025-08-09T01:00:00Z", "publish");
        posted("Second", "2025-08-09T23:59:59Z", "publish");
        posted("Third", "2025-08-31T00:00:00Z", "publish");
        posted("Fourth", "2025-08-01T00:00:00Z", "publish");
        check(
                "m=202508",
                CAL,
                1797177326L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>August 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"4\" class=\"pad\">&nbsp;</td><td><a href=\""
                        + home
                        + "/?m=20250801\" aria-label=\"Posts published on August 1, 2025\">1</a></td><td>2</td><td>3</td>\n\t</tr>\n\t<tr>\n\t\t<td>4</td><td>5</td><td>6</td><td>7</td><td>8</td><td><a href=\""
                        + home
                        + "/?m=20250809\" aria-label=\"Posts published on August 9, 2025\">9</a></td><td>10</td>\n\t</tr>\n\t<tr>\n\t\t<td>11</td><td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td>\n\t</tr>\n\t<tr>\n\t\t<td>18</td><td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td>\n\t</tr>\n\t<tr>\n\t\t<td>25</td><td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td><a href=\""
                        + home
                        + "/?m=20250831\" aria-label=\"Posts published on August 31, 2025\">31</a></td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202612\">Dec &raquo;</a></span>\n\t</nav></div>");
        posted("Old", "1999-12-31T23:59:59Z", "publish");
        posted("Edge", "2024-12-31T23:59:59Z", "publish");
        check(
                "m=202501",
                CAL,
                1797177335L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                        + home
                        + "/?m=202412\">&laquo; Dec</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        posted("Ny", "2026-01-01T00:00:00Z", "publish");
        posted("First", "2025-09-01T00:00:00Z", "publish");
        posted("Last", "2025-09-30T23:59:59Z", "publish");
        posted("Before", "2025-10-01T00:00:00Z", "publish");
        // php: month 00 and month 13 find no neighbour though posts lie before them
        check(
                "m=202500",
                CAL,
                1797177498L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2024</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        check(
                "year=2025&monthnum=13",
                CAL,
                1797177500L,
                "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption> 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td>5</td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
    }

    @Test
    void colours() {
        // php: presets as classes on the table, a custom value in its style right after <table, the link colour as
        // a class; the wrapper gets the elements class only
        String reader = "<!-- wp:calendar {\"textColor\":\"x\\\" onclick\",\"backgroundColor\":\"base\",\"style\":"
                + "{\"color\":{\"text\":\"#123456\"},\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} /-->";
        check(
                "m=202501",
                reader,
                1797177340L,
                "<div class=\"wp-elements-1 wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table has-text-color has-x-onclick-color has-background has-base-background-color has-link-color\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // a custom value that adds a declaration counts as absent (D58): WordPress writes
        // style="color:#fff;background-color:red;x:y;" and has-background
        check(
                "m=202501",
                "<!-- wp:calendar {\"style\":{\"color\":{\"background\":\"red;x:y\",\"text\":\"#fff\"}}} /-->",
                1797177340L,
                "<div class=\"wp-block-calendar\"><table style=\"color:#fff;\" id=\"wp-calendar\" class=\"wp-calendar-table has-text-color\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                        + home
                        + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                        + home
                        + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                        + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void nothingWithoutAPublishedPost() throws Exception {
        // php: no published post (drafts, a private post, pages): nothing for a visitor, the sentence for a logged-in
        // user, whatever the block's classes
        for (String key : site.posts().keySet()) {
            PostSnapshot post = site.post(key);
            if (post.type().equals("post") && post.status().equals("publish")) {
                Jdbc.update(
                        dataSource,
                        "update qw_post set status = 'draft' where id = ?",
                        post.id().value());
            }
        }
        assertThat(as(null, "", CAL)).isEmpty();
        assertThat(as(site.carol().id(), "", CAL + "<!-- wp:calendar {\"className\":\"x\"} /-->"))
                .isEqualTo(NO_POSTS + NO_POSTS);
        // an option saying there are published posts changes nothing: the posts are read (D57; WordPress writes an
        // empty <div class="wp-block-calendar"></div> while its option is stale)
        rawOption("wp_calendar_block_has_published_posts", "1");
        assertThat(as(null, "", CAL)).isEmpty();
    }

    @Test
    void theTableIsKeptForTheRequest() throws Exception {
        // php: a post published in the request shows in the next calendar (save_post empties WordPress's cache)
        clock.set(Instant.ofEpochSecond(1797177371L));
        PostSnapshot[] made = new PostSnapshot[1];
        List<String> seen = inOneRequest("m=202501", () -> made[0] = posted("New", "2025-01-25T10:00:00Z", "publish"));
        assertThat(seen.get(0))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                                + home
                                + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                                + home
                                + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        assertThat(seen.get(1))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                                + home
                                + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                                + home
                                + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td><a href=\""
                                + home
                                + "/?m=20250125\" aria-label=\"Posts published on January 25, 2025\">25</a></td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // back to a draft for the rest of the test (the clean-up deletes it)
        Jdbc.update(
                dataSource,
                "update qw_post set status = 'draft' where id = ?",
                made[0].id().value());
        // php: a draft saved in the request empties the cache too; the calendar is the same
        seen = inOneRequest("m=202501", () -> posted("Draft", "2025-01-26T10:00:00Z", "draft"));
        assertThat(seen.get(1)).isEqualTo(seen.get(0));
        // php: a new start of the week is seen by the next calendar
        clock.set(Instant.ofEpochSecond(1797177376L));
        seen = inOneRequest("m=202501", () -> {
            option("start_of_week", IntNode.valueOf(0));
            return null;
        });
        assertThat(seen.get(1))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                                + home
                                + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td><a href=\""
                                + home
                                + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        option("start_of_week", IntNode.valueOf(1));
        // php: a post deleted or trashed in the request is gone from the next calendar
        PostSnapshot bravo = site.post("bravo");
        seen = inOneRequest("m=202501", () -> {
            sites.call(PostFixtures.MAIN, () -> system.call(() -> posts.trash(bravo.id())));
            return null;
        });
        assertThat(seen.get(1))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                                + home
                                + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td>20</td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
    }

    @Test
    void writesWordPressDoesNotWatchLeaveTheTable() throws Exception {
        // php: a new time zone (no hook empties the cache) and a new permalink structure leave the table as it was
        clock.set(Instant.ofEpochSecond(1797177378L));
        List<String> seen = inOneRequest("", () -> {
            option("timezone_string", TextNode.valueOf("Pacific/Kiritimati"));
            return null;
        });
        assertThat(seen.get(1)).isEqualTo(seen.get(0));
        seen = inOneRequest("m=202501", () -> {
            rawOption("permalink_structure", PRETTY);
            return null;
        });
        assertThat(seen.get(1)).isEqualTo(seen.get(0));
        // php: a new gmt_offset empties it (a start of the week written past the hooks then shows)
        option("timezone_string", TextNode.valueOf("UTC"));
        rawOption("permalink_structure", "");
        seen = inOneRequest("m=202501", () -> {
            rawOption("start_of_week", "0");
            option("gmt_offset", IntNode.valueOf(3));
            return null;
        });
        assertThat(seen.get(0))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"2\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td><td><a href=\""
                                + home
                                + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td>\n\t</tr>\n\t<tr>\n\t\t<td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td>\n\t</tr>\n\t<tr>\n\t\t<td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                                + home
                                + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td>\n\t</tr>\n\t<tr>\n\t\t<td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"2\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        assertThat(seen.get(1))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>January 2025</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"3\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td>3</td><td>4</td>\n\t</tr>\n\t<tr>\n\t\t<td><a href=\""
                                + home
                                + "/?m=20250105\" aria-label=\"Posts published on January 5, 2025\">5</a></td><td>6</td><td>7</td><td>8</td><td>9</td><td>10</td><td>11</td>\n\t</tr>\n\t<tr>\n\t\t<td>12</td><td>13</td><td>14</td><td>15</td><td>16</td><td>17</td><td>18</td>\n\t</tr>\n\t<tr>\n\t\t<td>19</td><td><a href=\""
                                + home
                                + "/?m=20250120\" aria-label=\"Posts published on January 20, 2025\">20</a></td><td>21</td><td>22</td><td>23</td><td>24</td><td>25</td>\n\t</tr>\n\t<tr>\n\t\t<td>26</td><td>27</td><td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"1\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202502\">Feb &raquo;</a></span>\n\t</nav></div>");
        // the same calendar again runs no statement
        rawOption("start_of_week", "1");
        option("gmt_offset", IntNode.valueOf(0));
        List<Long> counts = new ArrayList<>();
        CoreRenders.inRequest(scope -> {
            queries.set(main("m=202501"));
            counts.add(statements(() -> pipeline.doBlocks(CAL, context())));
            counts.add(statements(() -> pipeline.doBlocks(CAL + CAL, context())));
            return "";
        });
        // php: WordPress reads 4 statements; here whether there is a published post, the days, each neighbour and
        // the options the request had not read yet
        assertThat(counts.get(0)).isBetween(1L, 5L);
        assertThat(counts.get(1)).isZero();
    }

    @Test
    void todayIsTheSiteZonesDay() throws Exception {
        // php: with the site in another zone, a post written at the current local time marks today, linked
        for (String[] zone : new String[][] {
            {"Pacific/Kiritimati", "1797177391L", "Pacific/Kiritimati"},
            {"Etc/GMT+12", "1797177394L", "Etc/GMT+12"},
            {"America/New_York", "1797177396L", "America/New_York"},
            {"Asia/Kolkata", "1797177400L", "Asia/Kolkata"}
        }) {
            Instant now = Instant.ofEpochSecond(Long.parseLong(zone[1].replace("L", "")));
            clock.set(now);
            option("timezone_string", TextNode.valueOf(zone[0]));
            fixtures.create(PostFixtures.post("Today " + zone[0], "<p>x</p>")
                    .author(site.alice().id())
                    .dateGmt(now));
            assertThat(as(null, "", CAL)).as(zone[0]).contains(today().get(zone[2]));
        }
        // php: an offset of 5.5 hours
        option("timezone_string", TextNode.valueOf(""));
        option("gmt_offset", TextNode.valueOf("5.5"));
        clock.set(Instant.ofEpochSecond(1797177402L));
        fixtures.create(PostFixtures.post("Offset", "<p>x</p>")
                .author(site.alice().id())
                .dateGmt(Instant.ofEpochSecond(1797177402L)));
        assertThat(as(null, "", CAL))
                .contains("<td id=\"today\"><a href=\"" + home
                        + "/?m=20261213\" aria-label=\"Posts published on December 13, 2026\">13</a></td>");
    }

    /** The today cell each zone's php run wrote. */
    private Map<String, String> today() {
        return Map.of(
                "Pacific/Kiritimati",
                        "<td id=\"today\"><a href=\"" + home
                                + "/?m=20261214\" aria-label=\"Posts published on December 14, 2026\">14</a></td>",
                "Etc/GMT+12",
                        "<td id=\"today\"><a href=\"" + home
                                + "/?m=20261213\" aria-label=\"Posts published on December 13, 2026\">13</a></td>",
                "America/New_York",
                        "<td id=\"today\"><a href=\"" + home
                                + "/?m=20261213\" aria-label=\"Posts published on December 13, 2026\">13</a></td>",
                "Asia/Kolkata",
                        "<td id=\"today\"><a href=\"" + home
                                + "/?m=20261213\" aria-label=\"Posts published on December 13, 2026\">13</a></td>");
    }

    @Test
    void theRestBlockRendererShowsTheCurrentMonth() throws Exception {
        // php: the block renderer endpoint, for an administrator, has no main query: the current month, the block's
        // month and year ignored under plain permalinks; the REST request's w read as $_GET['w'] (with the year 0:
        // October 2000 for w=3); without a published post, the sentence
        clock.set(Instant.ofEpochSecond(1797178992L));
        assertThat(restRender(CAL))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                                + home
                                + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                                + home
                                + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        assertThat(restRender("<!-- wp:calendar {\"month\":1,\"year\":2025} /-->"))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>December 2026</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"1\" class=\"pad\">&nbsp;</td><td>1</td><td>2</td><td><a href=\""
                                + home
                                + "/?m=20261203\" aria-label=\"Posts published on December 3, 2026\">3</a></td><td>4</td><td>5</td><td>6</td>\n\t</tr>\n\t<tr>\n\t\t<td>7</td><td>8</td><td>9</td><td>10</td><td>11</td><td>12</td><td id=\"today\">13</td>\n\t</tr>\n\t<tr>\n\t\t<td>14</td><td>15</td><td>16</td><td>17</td><td>18</td><td>19</td><td>20</td>\n\t</tr>\n\t<tr>\n\t\t<td>21</td><td>22</td><td>23</td><td>24</td><td>25</td><td>26</td><td>27</td>\n\t</tr>\n\t<tr>\n\t\t<td>28</td><td>29</td><td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"3\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\"><a href=\""
                                + home
                                + "/?m=202507\">&laquo; Jul</a></span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\">&nbsp;</span>\n\t</nav></div>");
        assertThat(restRender(CAL, Map.of("w", "3", "m", "202503")))
                .isEqualTo(
                        "<div class=\"wp-block-calendar\"><table id=\"wp-calendar\" class=\"wp-calendar-table\">\n\t<caption>October 2000</caption>\n\t<thead>\n\t<tr>\n\t\t<th scope=\"col\" aria-label=\"Monday\">M</th>\n\t\t<th scope=\"col\" aria-label=\"Tuesday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Wednesday\">W</th>\n\t\t<th scope=\"col\" aria-label=\"Thursday\">T</th>\n\t\t<th scope=\"col\" aria-label=\"Friday\">F</th>\n\t\t<th scope=\"col\" aria-label=\"Saturday\">S</th>\n\t\t<th scope=\"col\" aria-label=\"Sunday\">S</th>\n\t</tr>\n\t</thead>\n\t<tbody>\n\t<tr>\n\t\t<td colspan=\"6\" class=\"pad\">&nbsp;</td><td>1</td>\n\t</tr>\n\t<tr>\n\t\t<td>2</td><td>3</td><td>4</td><td>5</td><td>6</td><td>7</td><td>8</td>\n\t</tr>\n\t<tr>\n\t\t<td>9</td><td>10</td><td>11</td><td>12</td><td>13</td><td>14</td><td>15</td>\n\t</tr>\n\t<tr>\n\t\t<td>16</td><td>17</td><td>18</td><td>19</td><td>20</td><td>21</td><td>22</td>\n\t</tr>\n\t<tr>\n\t\t<td>23</td><td>24</td><td>25</td><td>26</td><td>27</td><td>28</td><td>29</td>\n\t</tr>\n\t<tr>\n\t\t<td>30</td><td>31</td>\n\t\t<td class=\"pad\" colspan=\"5\">&nbsp;</td>\n\t</tr>\n\t</tbody>\n\t</table><nav aria-label=\"Previous and next months\" class=\"wp-calendar-nav\">\n\t\t<span class=\"wp-calendar-nav-prev\">&nbsp;</span>\n\t\t<span class=\"pad\">&nbsp;</span>\n\t\t<span class=\"wp-calendar-nav-next\"><a href=\""
                                + home + "/?m=202501\">Jan &raquo;</a></span>\n\t</nav></div>");
        for (String key : site.posts().keySet()) {
            PostSnapshot post = site.post(key);
            if (post.type().equals("post") && post.status().equals("publish")) {
                Jdbc.update(
                        dataSource,
                        "update qw_post set status = 'draft' where id = ?",
                        post.id().value());
            }
        }
        assertThat(restRender(CAL))
                .isEqualTo("<div>The calendar block is hidden because there are no published posts.</div>");
    }

    /** The one block of {@code markup} through the block renderer endpoint's render, for Alice, as one request. */
    private String restRender(String markup) {
        return restRender(markup, Map.of());
    }

    /** {@link #restRender(String)} with the REST request's query string {@code query}. */
    private String restRender(String markup, Map<String, Object> query) {
        return CoreRenders.inRequest(scope -> {
                    Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(site.alice().id()));
                    return rendering.renderServingRest(WpBlocks.parse(markup).get(0), OptionalLong.empty(), query);
                })
                .html();
    }

    static final String NO_POSTS = "<div>The calendar block is hidden because there are no published posts.</div>";

    // ---- helpers ----------------------------------------------------------------------------------------------

    /** Renders {@code markup} for a visitor on the request {@code query} at {@code now}, as one request. */
    private void check(String query, String markup, long now, String expected) {
        clock.set(Instant.ofEpochSecond(now));
        assertThat(as(null, query, markup)).as("%s %s", query, markup).isEqualTo(expected);
    }

    /** Sets start_of_week to {@code value} as stored, then renders the calendar of ?m=202503. */
    private void week(String value, long now, String expected) {
        rawOption("start_of_week", value);
        check("m=202503", CAL, now, expected);
    }

    /** {@code markup} rendered in one request for {@code user} (a visitor when null) on the request {@code query}. */
    String as(UserId user, String query, String markup) {
        MainQuery main = main(query);
        return CoreRenders.inRequest(scope -> {
                    if (user != null) {
                        Arc.container()
                                .instance(CurrentIdentityAssociation.class)
                                .get()
                                .setIdentity(identity(user));
                    }
                    queries.set(main);
                    return pipeline.doBlocks(markup, context());
                })
                .html();
    }

    /**
     * The main query of the request {@code query} as WordPress parses it for the calendar: {@code year},
     * {@code monthnum}, {@code day} and {@code w} as {@code absint}, {@code m} as its digits, and {@code $_GET} as
     * given ({@code x[]=1} a list).
     */
    static MainQuery main(String query) {
        Map<String, String> vars = new LinkedHashMap<>();
        Map<String, Object> get = new LinkedHashMap<>();
        for (String pair : query.isEmpty() ? new String[0] : query.split("&")) {
            int eq = pair.indexOf('=');
            String name = pair.substring(0, eq);
            String value = pair.substring(eq + 1);
            if (name.endsWith("[]")) {
                get.put(name.substring(0, name.length() - 2), Map.of("0", value));
                continue;
            }
            get.put(name, value);
            switch (name) {
                case "year", "monthnum", "day", "w" ->
                    vars.put(name, Long.toString(Math.abs(PhpValues.toLong(TextNode.valueOf(value)))));
                case "m" -> vars.put(name, digits(value));
                default -> vars.put(name, value);
            }
        }
        return new MainQuery(
                List.of(), 0, 0, 0, 0, Set.of(), Optional.empty(), vars, Optional.empty(), "/?" + query, get);
    }

    private static String digits(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c >= '0' && c <= '9') {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static RenderContext context() {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return Optional.empty();
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }
        };
    }

    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    /** A post by Alice at {@code date} (UTC) with {@code status}. */
    private PostSnapshot posted(String title, String date, String status) throws Exception {
        return fixtures.create(PostFixtures.post(title, "<p>x</p>")
                .author(site.alice().id())
                .status(status)
                .dateGmt(Instant.parse(date)));
    }

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, TextNode.valueOf(value).toString());
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
        if (!remembered.add(name)) {
            return;
        }
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                insertOption(name, row.get(0));
            }
        });
    }

    private void insertOption(String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                name,
                json);
    }

    /** The write a test makes between two renders. */
    @FunctionalInterface
    interface Write {
        Object run() throws Exception;
    }

    /** Two calendars for a visitor in one request on {@code query}, {@code write} made between them. */
    private List<String> inOneRequest(String query, Write write) {
        List<String> seen = new ArrayList<>();
        CoreRenders.inRequest(scope -> {
            queries.set(main(query));
            seen.add(pipeline.doBlocks(CAL, context()));
            try {
                write.run();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            seen.add(pipeline.doBlocks(CAL, context()));
            return "";
        });
        return seen;
    }

    long statements(java.util.function.Supplier<String> work) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            work.get();
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
