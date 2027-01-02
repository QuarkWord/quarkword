package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * One directive of an element, as WordPress's {@code get_directive_entries} gives it: the parts of its name, the
 * namespace it reads from and its value.
 *
 * @param prefix the directive, such as {@code bind}
 * @param suffix the part after {@code --}, such as {@code aria-label}; null when empty or missing ({@code "0"} is kept)
 * @param uniqueId the part after {@code ---}; null when empty or missing ({@code "0"} is kept)
 * @param namespace the namespace the value names or the current default namespace; null when there is none
 * @param value the value as the directive reads it: the JSON it decodes to, else the text (a null node for an empty or
 *     boolean attribute)
 * @param written the attribute's value as written (decoded as an attribute); null for a boolean attribute
 */
record Directive(String prefix, String suffix, String uniqueId, String namespace, JsonNode value, String written) {

    /**
     * Sorts the entries of one prefix as WordPress's {@code usort} does ({@link #compareParts}): by suffix, and by
     * unique id only when the suffixes are the same string, each compared as PHP 8's {@code <=>} compares two strings
     * ({@link PhpValues#compareStrings}: numeric strings by value, so {@code 9} before {@code 10}; a missing part as
     * {@code ""}, so first), ties kept in their order. That comparison is not always consistent (a cycle such as
     * {@code 9 < 10 < 1a < 9}, or suffixes equal by value but written differently, such as {@code 10} and {@code 010},
     * beside ids), so the order of such a set depends on the algorithm: up to 16 entries the one PHP uses (its sorting
     * networks for two to five and its insertion sort, following PHP 8.4's {@code Zend/zend_sort.c}, Zend Engine
     * License 2.00, step for step), beyond that a stable merge sort, which gives PHP's order whenever the comparison is
     * consistent. Never throws, whatever the entries.
     */
    static void sort(List<Directive> entries) {
        Directive[] a = entries.toArray(new Directive[0]);
        int[] position = new int[a.length];
        for (int i = 0; i < a.length; i++) {
            position[i] = i;
        }
        Sorting sorting = new Sorting(a, position);
        if (a.length <= 16) {
            sorting.insertionSort();
        } else {
            sorting.mergeSort();
        }
        for (int i = 0; i < a.length; i++) {
            entries.set(i, a[i]);
        }
    }

    /**
     * WordPress's comparison of two entries: the suffixes with {@code <=>} when they are not the same string (so
     * {@code 10} and {@code 010} are a tie, whatever their ids), else the unique ids with {@code <=>}.
     */
    static int compareParts(Directive x, Directive y) {
        if (!java.util.Objects.equals(x.suffix(), y.suffix())) {
            return PhpValues.compareStrings(x.suffix(), y.suffix());
        }
        return PhpValues.compareStrings(x.uniqueId(), y.uniqueId());
    }

    /** PHP's {@code usort} of the entries, positions kept beside them as PHP 8 keeps them for a stable sort. */
    private static final class Sorting {
        private final Directive[] a;
        private final int[] position;

        Sorting(Directive[] a, int[] position) {
            this.a = a;
            this.position = position;
        }

        /** The comparison PHP's stable sort makes: suffixes, then unique ids, then the original positions. */
        int compare(int i, int j) {
            int c = compareParts(a[i], a[j]);
            return c != 0 ? c : Integer.compare(position[i], position[j]);
        }

        boolean greater(int i, int j) {
            return compare(i, j) > 0;
        }

        void swap(int i, int j) {
            Directive d = a[i];
            a[i] = a[j];
            a[j] = d;
            int p = position[i];
            position[i] = position[j];
            position[j] = p;
        }

        void sort2(int x, int y) {
            if (greater(x, y)) {
                swap(x, y);
            }
        }

        void sort3(int x, int y, int z) {
            if (!greater(x, y)) {
                if (!greater(y, z)) {
                    return;
                }
                swap(y, z);
                if (greater(x, y)) {
                    swap(x, y);
                }
                return;
            }
            if (!greater(z, y)) {
                swap(x, z);
                return;
            }
            swap(x, y);
            if (greater(y, z)) {
                swap(y, z);
            }
        }

        void sort4(int x, int y, int z, int w) {
            sort3(x, y, z);
            if (greater(z, w)) {
                swap(z, w);
                if (greater(y, z)) {
                    swap(y, z);
                    if (greater(x, y)) {
                        swap(x, y);
                    }
                }
            }
        }

        void sort5(int x, int y, int z, int w, int v) {
            sort4(x, y, z, w);
            if (greater(w, v)) {
                swap(w, v);
                if (greater(z, w)) {
                    swap(z, w);
                    if (greater(y, z)) {
                        swap(y, z);
                        if (greater(x, y)) {
                            swap(x, y);
                        }
                    }
                }
            }
        }

        /** PHP's insertion sort for small arrays: networks up to five, then a linear and a two-step backward search. */
        void insertionSort() {
            int n = a.length;
            switch (n) {
                case 0, 1 -> {}
                case 2 -> sort2(0, 1);
                case 3 -> sort3(0, 1, 2);
                case 4 -> sort4(0, 1, 2, 3);
                case 5 -> sort5(0, 1, 2, 3, 4);
                default -> {
                    int firstSteps = Math.min(6, n);
                    for (int i = 1; i < firstSteps; i++) {
                        int j = i - 1;
                        if (!greater(j, i)) {
                            continue;
                        }
                        while (j != 0) {
                            j--;
                            if (!greater(j, i)) {
                                j++;
                                break;
                            }
                        }
                        moveBack(i, j);
                    }
                    for (int i = firstSteps; i < n; i++) {
                        int j = i - 1;
                        if (!greater(j, i)) {
                            continue;
                        }
                        while (true) {
                            j -= 2;
                            if (!greater(j, i)) {
                                j++;
                                if (!greater(j, i)) {
                                    j++;
                                }
                                break;
                            }
                            if (j == 0) {
                                break;
                            }
                            if (j == 1) {
                                j--;
                                if (greater(i, j)) {
                                    j++;
                                }
                                break;
                            }
                        }
                        moveBack(i, j);
                    }
                }
            }
        }

        /** Moves the entry at {@code i} back to {@code j}, shifting the ones between up by one. */
        private void moveBack(int i, int j) {
            for (int k = i; k > j; k--) {
                swap(k, k - 1);
            }
        }

        /** A stable bottom-up merge sort: linearithmic, and it never throws on a comparison that is not transitive. */
        void mergeSort() {
            int n = a.length;
            Directive[] from = a.clone();
            int[] fromPosition = position.clone();
            Directive[] to = new Directive[n];
            int[] toPosition = new int[n];
            for (int width = 1; width < n; width *= 2) {
                for (int lo = 0; lo < n; lo += 2 * width) {
                    int mid = Math.min(lo + width, n);
                    int hi = Math.min(lo + 2 * width, n);
                    int l = lo;
                    int r = mid;
                    for (int k = lo; k < hi; k++) {
                        boolean takeRight = l >= mid || (r < hi && compareTo(from, fromPosition, r, l) < 0);
                        if (takeRight) {
                            to[k] = from[r];
                            toPosition[k] = fromPosition[r++];
                        } else {
                            to[k] = from[l];
                            toPosition[k] = fromPosition[l++];
                        }
                    }
                }
                Directive[] t = from;
                from = to;
                to = t;
                int[] tp = fromPosition;
                fromPosition = toPosition;
                toPosition = tp;
            }
            System.arraycopy(from, 0, a, 0, n);
            System.arraycopy(fromPosition, 0, position, 0, n);
        }

        private static int compareTo(Directive[] d, int[] p, int i, int j) {
            int c = compareParts(d[i], d[j]);
            return c != 0 ? c : Integer.compare(p[i], p[j]);
        }
    }

    /** Whether the suffix is empty as PHP's {@code empty} sees it: missing or {@code "0"}. */
    boolean suffixEmpty() {
        return suffix == null || suffix.equals("0");
    }
}
