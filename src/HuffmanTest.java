import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public class HuffmanTest {

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory("huffman-payload-test");
        Path input = dir.resolve("input.txt");
        Path archive = dir.resolve("input.hc");

        Files.write(input, new byte[]{'A', 'B', 'A', 'B', 'A'});
        HuffmanCompressor.compress(input, archive, 2);

        try (DataInputStream in = new DataInputStream(Files.newInputStream(archive))) {
            long originalLength = in.readLong();
            int n = in.readInt();

            if (originalLength != 5 || n != 2) {
                throw new AssertionError("Unexpected header");
            }

            BitInputStream bits = new BitInputStream(in);
            HuffmanTreeIO.readTree(bits, n, (int) (originalLength % n));

            String payload = "" + bits.readBit() + bits.readBit() + bits.readBit();
            if (!payload.equals("110")) {
                throw new AssertionError("Expected payload 110, got " + payload);
            }

            System.out.println("Payload order: PASS");

            testDecompression();
        }

        testCanonicalCodes();
    }

    private static void testCanonicalCodes() {
        ByteGroup a = new ByteGroup(new byte[]{'A'}, 1);
        ByteGroup b = new ByteGroup(new byte[]{'B'}, 1);
        ByteGroup c = new ByteGroup(new byte[]{'C'}, 1);

        HuffmanNode leafA = new HuffmanNode(a, 1L, null, null);
        HuffmanNode leafB = new HuffmanNode(b, 2L, null, null);
        HuffmanNode leafC = new HuffmanNode(c, 5L, null, null);
        HuffmanNode parent = new HuffmanNode(null, 3L, leafB, leafA);
        HuffmanNode root = new HuffmanNode(null, 8L, parent, leafC);

        CanonicalHuffman canonical = new CanonicalHuffman();
        checkCanonicalCodes("Canonical codes with a tie",
                Map.of(a, "10", b, "11", c, "0"), canonical.buildCanonicalCodes(root));
        checkCanonicalCodes("Canonical single leaf",
                Map.of(a, "0"), canonical.buildCanonicalCodes(leafA));
        checkCanonicalCodes("Canonical empty tree",
                Map.of(), canonical.buildCanonicalCodes(null));
    }

    private static void checkCanonicalCodes(String name, Map<ByteGroup, String> expected,
            Map<ByteGroup, String> actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError(name + ": unexpected code table");
        }
        System.out.println(name + ": PASS");
    }

    private static void testDecompression() throws IOException {
        testRoundTrip("Short final group", new byte[]{'A', 'B', 'A', 'B', 'A'}, 2);
        testRoundTrip("Single-leaf tree", new byte[]{'A', 'B', 'A', 'B', 'A', 'B'}, 2);
        testRoundTrip("Empty file", new byte[0], 2);
    }

    private static void testRoundTrip(String name, byte[] data, int n)
            throws IOException {
        Path dir = Files.createTempDirectory("huffman-round-trip");
        Path original = dir.resolve("original.bin");
        Path archive = dir.resolve("compressed.hc");
        Path restored = dir.resolve("restored.bin");

        try {
            Files.write(original, data);
            HuffmanCompressor.compress(original, archive, n);
            HuffmanDecompressor.decompress(archive, restored);

            long mismatch = Files.mismatch(original, restored);
            if (mismatch != -1) {
                throw new AssertionError(name + " differs at byte " + mismatch);
            }

            System.out.println(name + ": PASS");
        } finally {
            Files.deleteIfExists(restored);
            Files.deleteIfExists(archive);
            Files.deleteIfExists(original);
            Files.deleteIfExists(dir);
        }
    }
}
