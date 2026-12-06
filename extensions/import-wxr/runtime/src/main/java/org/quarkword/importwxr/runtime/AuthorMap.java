package org.quarkword.importwxr.runtime;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.UserId;
import org.quarkword.lib.wxr.WxrAuthor;
import org.quarkword.security.UserLookups;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfiles;

/**
 * Who gets the content of each author of an export, as the authors phase left it in the map. Later phases load it
 * inside a batch and ask it for an item's creator and for the author ids its meta names.
 *
 * <p>A creator is looked up as the export writes it; a creator no author block has under that login is compared in
 * the strict form of logins on both sides, as WordPress compares every creator. A creator nobody is mapped for, an
 * author no user could be found or made for, an author beyond the number of authors the import handles, and an author
 * whose user has since been deleted all go to the default author: the user the import's options name, or else the
 * importing user.
 */
public final class AuthorMap {

    /** A creator longer than this is nobody's login: it is not compared in the strict form. */
    private static final int MAX_COMPARED = AuthorNames.MAX_KEY;

    private final Map<String, UserId> byKey;

    private final Map<String, UserId> byStrictLogin;

    private final Map<Long, UserId> byOldId;

    private final UserId fallback;

    private AuthorMap(
            Map<String, UserId> byKey, Map<String, UserId> byStrictLogin, Map<Long, UserId> byOldId, UserId fallback) {
        this.byKey = byKey;
        this.byStrictLogin = byStrictLogin;
        this.byOldId = Collections.unmodifiableMap(byOldId);
        this.fallback = fallback;
    }

    /**
     * Reads the authors' rows of the job's export on its site. Call it inside a batch, after the authors phase: the
     * rows no longer change then, so one load serves a whole run of a later phase.
     */
    public static AuthorMap load(ImportContext context, ImportMap map, UserProfiles profiles) {
        UserId fallback = fallback(context, profiles);
        List<ImportMapEntity> rows = map.list(context.site(), context.source(), ImportMap.Kind.AUTHOR);
        Set<UserId> named = new HashSet<>();
        for (ImportMapEntity row : rows) {
            named.add(UserId.of(row.newId));
        }
        Set<UserId> existing = new HashSet<>();
        for (UserProfile profile : profiles.findAll(named)) {
            existing.add(profile.id());
        }
        Map<String, UserId> byKey = new HashMap<>();
        for (ImportMapEntity row : rows) {
            UserId user = UserId.of(row.newId);
            byKey.put(row.oldKey, unmapped(row) || !existing.contains(user) ? fallback : user);
        }
        Map<String, UserId> byStrictLogin = new HashMap<>();
        Map<Long, UserId> byOldId = new LinkedHashMap<>();
        for (WxrAuthor author : context.firstPass().authors()) {
            String login = author.login() == null ? "" : author.login();
            UserId user = byKey.get(AuthorNames.key(login));
            if (author.id() != null) {
                // an author without a row (one beyond the number of authors an import handles) is nobody's
                byOldId.put(author.id(), user == null ? fallback : user);
            }
            if (user != null && login.length() <= MAX_COMPARED) {
                String strict = UserLookups.sanitizeLoginStrict(login);
                if (!strict.isEmpty()) {
                    // of two authors with one strict form the later wins, as in WordPress
                    byStrictLogin.put(strict, user);
                }
            }
        }
        return new AuthorMap(byKey, byStrictLogin, byOldId, fallback);
    }

    /** The user who gets the content of the item's {@code creator} (its {@code dc:creator}); never null. */
    public UserId userOf(String creator) {
        if (creator == null) {
            return fallback;
        }
        UserId exact = byKey.get(AuthorNames.key(creator));
        if (exact != null) {
            return exact;
        }
        if (creator.length() > MAX_COMPARED) {
            return fallback;
        }
        String strict = UserLookups.sanitizeLoginStrict(creator);
        return strict.isEmpty() ? fallback : byStrictLogin.getOrDefault(strict, fallback);
    }

    /** The user of the author whose id in the export is {@code authorId}; empty when the export lists no such author. */
    public Optional<UserId> byOldId(long authorId) {
        return Optional.ofNullable(byOldId.get(authorId));
    }

    /** The user of each author id the export lists. */
    public Map<Long, UserId> byOldId() {
        return byOldId;
    }

    /** The default author: who gets what no author is mapped for. */
    public UserId fallback() {
        return fallback;
    }

    /** The default author of the job: the user its options name, while that user exists, else the importing user. */
    static UserId fallback(ImportContext context, UserProfiles profiles) {
        return context.options()
                .defaultAuthor()
                .filter(user -> profiles.find(user).isPresent())
                .orElse(context.user());
    }

    /** Whether the row is of an author no user could be found or made for. */
    static boolean unmapped(ImportMapEntity row) {
        return row.data != null && row.data.path(UNMAPPED).asBoolean(false);
    }

    /** The field of a row's data that marks an author no user could be found or made for. */
    static final String UNMAPPED = "unmapped";
}
