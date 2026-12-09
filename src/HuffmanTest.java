import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

public class HuffmanTest {

    public static void main(String[] args) throws IOException {
        Path dir = Files.createTempDirectory("huffman-payload-test");
        Path input = dir.resolve("input.txt");
        Path archive = dir.resolve("input.hc");

        Files.write(input, new byte[]{'A', 'B', 'A', 'B', 'A'});
        new HuffmanCompressor().compress(input, archive, 2);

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
            new HuffmanCompressor().compress(original, archive, n);
            new HuffmanDecompressor().decompress(archive, restored);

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
