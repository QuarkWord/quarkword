package org.quarkword.lib.wxr;

/**
 * Entry point for {@link BoundedMemoryTest}: reads a generated huge value, or deep nesting of long names, and prints
 * what happened.
 */
public final class BoundedMemoryMain {

    private BoundedMemoryMain() {}

    public static void main(String[] args) {
        if (args[0].startsWith("names-")) {
            names(Integer.parseInt(args[0].substring("names-".length())));
            return;
        }
        if (!args[0].equals("cdata") && !args[0].equals("text")) {
            throw new IllegalArgumentException(args[0]);
        }
        WxrReadOptions options = WxrReadOptions.LENIENT.withMaxCharsPerValue(1 << 20);
        try (WxrReader reader =
                WxrReader.open(GeneratedWxr.oneHugeValue(200_000_000L, args[0].equals("cdata")), options)) {
            while (reader.hasNext()) {
                reader.next();
            }
            System.out.println("no error");
        } catch (WxrException e) {
            System.out.println(e.kind());
        }
    }

    /**
     * An item holding 9,990 nested elements, each with a distinct name of {@code length} chars, written as a stream:
     * about 20 MB of names at 1,000 chars, 100 MB at 5,000.
     */
    private static void names(int length) {
        int depth = 9_990;
        String head = "<?xml version=\"1.0\"?>\n<rss version=\"2.0\" xmlns:wp=\"http://wordpress.org/export/1.2/\">"
                + "<channel><wp:wxr_version>1.2</wp:wxr_version>\n<item><title>Deep</title>";
        java.util.Iterator<byte[]> chunks = new java.util.Iterator<>() {
            private int step = -1;

            @Override
            public boolean hasNext() {
                return step <= 2 * depth;
            }

            @Override
            public byte[] next() {
                step++;
                String text;
                if (step == 0) {
                    text = head;
                } else if (step <= depth) {
                    text = "<" + name(step, length) + ">";
                } else if (step <= 2 * depth) {
                    text = "</" + name(2 * depth + 1 - step, length) + ">";
                } else {
                    text = "</item>\n<item><title>After</title></item></channel></rss>\n";
                }
                return text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            }
        };
        java.io.InputStream in = new java.io.InputStream() {
            private byte[] chunk = new byte[0];
            private int at;

            @Override
            public int read() {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xFF;
            }

            @Override
            public int read(byte[] buffer, int offset, int length) {
                while (at == chunk.length) {
                    if (!chunks.hasNext()) {
                        return -1;
                    }
                    chunk = chunks.next();
                    at = 0;
                }
                int n = Math.min(length, chunk.length - at);
                System.arraycopy(chunk, at, buffer, offset, n);
                at += n;
                return n;
            }
        };
        StringBuilder seen = new StringBuilder();
        try (WxrReader reader = WxrReader.open(in, WxrReadOptions.LENIENT)) {
            while (reader.hasNext()) {
                WxrEntry entry = reader.next();
                seen.append(entry instanceof WxrItem item ? item.title() : "?").append(' ');
            }
            System.out.println("entries " + seen
                    + reader.problems().stream().map(p -> p.kind().name()).toList());
        } catch (WxrException e) {
            System.out.println(e.kind());
        }
    }

    private static String name(int i, int length) {
        String number = "n" + i + "-";
        return number + "x".repeat(Math.max(0, length - number.length()));
    }
}
