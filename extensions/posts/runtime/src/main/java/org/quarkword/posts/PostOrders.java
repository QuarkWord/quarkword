package org.quarkword.posts;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.phpurl.PhpUrls;

/**
 * WordPress's reading of {@code orderby} and {@code order} into ordering keys, shared by every caller that takes them
 * from a request or from saved content.
 *
 * <p>A key is mapped as WordPress maps it: the post fields with or without {@code post_} ({@code date}, {@code
 * modified}, {@code title}, {@code name}, {@code author}, {@code parent}, {@code type}), {@code ID} (in that case
 * only), {@code menu_order}, {@code comment_count}, {@code rand}, the list keys {@code post__in}, {@code
 * post_name__in} and {@code post_parent__in}, and a seeded {@code RAND(n)} (digits only, anywhere in the key, in any
 * case), which orders at random in QuarkWord. Any other key is dropped, {@code relevance} and {@code none} included:
 * the caller ranks a search itself.
 *
 * <p>A direction is ascending when its text is {@code ASC} in any ASCII case, and descending otherwise.
 */
public final class PostOrders {

    private PostOrders() {}

    /**
     * The text form, with one direction for every key. Exactly {@code rand} orders at random and exactly {@code none}
     * orders nothing. Exactly one list key orders by its list's position and then by the date ascending, which is what
     * WordPress orders by when the list is absent. Otherwise the text is URL-decoded once more, split on single spaces,
     * and each piece is mapped (unknown ones dropped); when nothing is left, the date in the given direction. Never
     * empty. A null text counts as empty.
     */
    public static List<PostOrder> parse(String orderby, String order) {
        String text = orderby == null ? "" : orderby;
        boolean ascending = ascending(order);
        switch (text) {
            case "rand" -> {
                return List.of(new PostOrder(OrderKey.RAND, true));
            }
            case "none" -> {
                return List.of(new PostOrder(OrderKey.NONE, true));
            }
            case "post__in", "post_name__in", "post_parent__in" -> {
                return List.of(new PostOrder(key(text), true), new PostOrder(OrderKey.DATE, true));
            }
            default -> {
                // fall through to the token reading
            }
        }
        String decoded = PhpUrls.urldecode(text);
        List<PostOrder> orders = new ArrayList<>();
        int start = 0;
        for (int i = 0; i <= decoded.length(); i++) {
            if (i == decoded.length() || decoded.charAt(i) == ' ') {
                if (i > start) {
                    OrderKey key = key(decoded.substring(start, i));
                    if (key != null) {
                        orders.add(new PostOrder(key, ascending));
                    }
                }
                start = i + 1;
            }
        }
        if (orders.isEmpty()) {
            orders.add(new PostOrder(OrderKey.DATE, ascending));
        }
        return orders;
    }

    /**
     * The array form: each key URL-decoded once and in its own direction (a caller gives {@code DESC} for a direction that is not text),
     * keys in the map's order. When no key is known, nothing is ordered ({@link OrderKey#NONE}). Never empty.
     */
    public static List<PostOrder> parse(Map<String, String> orderby) {
        List<PostOrder> orders = new ArrayList<>();
        if (orderby != null) {
            orderby.forEach((name, order) -> {
                OrderKey key = name == null ? null : key(PhpUrls.urldecode(name));
                if (key != null) {
                    orders.add(new PostOrder(key, ascending(order)));
                }
            });
        }
        if (orders.isEmpty()) {
            orders.add(new PostOrder(OrderKey.NONE, true));
        }
        return orders;
    }

    /** Whether a direction's text is {@code ASC} in any ASCII case, as PHP's {@code strtoupper} compares it. */
    private static boolean ascending(String order) {
        if (order == null || order.length() != 3) {
            return false;
        }
        return upper(order.charAt(0)) == 'A' && upper(order.charAt(1)) == 'S' && upper(order.charAt(2)) == 'C';
    }

    private static char upper(char c) {
        return c >= 'a' && c <= 'z' ? (char) (c - 32) : c;
    }

    /** The key WordPress maps a piece to, or null when it drops it. */
    private static OrderKey key(String piece) {
        OrderKey key = switch (piece) {
            case "ID" -> OrderKey.ID;
            case "author", "post_author" -> OrderKey.AUTHOR;
            case "title", "post_title" -> OrderKey.TITLE;
            case "name", "post_name" -> OrderKey.NAME;
            case "type", "post_type" -> OrderKey.TYPE;
            case "date", "post_date" -> OrderKey.DATE;
            case "modified", "post_modified" -> OrderKey.MODIFIED;
            case "parent", "post_parent" -> OrderKey.PARENT;
            case "menu_order" -> OrderKey.MENU_ORDER;
            case "comment_count" -> OrderKey.COMMENT_COUNT;
            case "rand" -> OrderKey.RAND;
            case "post__in" -> OrderKey.POST_IN;
            case "post_name__in" -> OrderKey.NAME_IN;
            case "post_parent__in" -> OrderKey.PARENT_IN;
            default -> null;
        };
        return key != null || !seeded(piece) ? key : OrderKey.RAND;
    }

    /** Whether {@code RAND(} followed by one or more ASCII digits and {@code )} appears in the piece, in any case. */
    private static boolean seeded(String piece) {
        int i = 0;
        int last = piece.length() - 7;
        while (i <= last) {
            if (upper(piece.charAt(i)) == 'R'
                    && upper(piece.charAt(i + 1)) == 'A'
                    && upper(piece.charAt(i + 2)) == 'N'
                    && upper(piece.charAt(i + 3)) == 'D'
                    && piece.charAt(i + 4) == '(') {
                int j = i + 5;
                while (j < piece.length() && piece.charAt(j) >= '0' && piece.charAt(j) <= '9') {
                    j++;
                }
                if (j > i + 5 && j < piece.length() && piece.charAt(j) == ')') {
                    return true;
                }
                // no letter of "RAND(" is a digit, so no match can start inside the digits just read
                i = Math.max(i + 1, j);
            } else {
                i++;
            }
        }
        return false;
    }
}
