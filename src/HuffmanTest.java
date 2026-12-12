import java.io.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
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
        testPackedLengths();
        testByteGroupDifference();
        testUnsignedVarInts();
        testCompactCodebookChecks();
    }

    private static void testCompactCodebookChecks() throws IOException {
        Map<ByteGroup, Integer> expected = Map.of(
                new ByteGroup(new byte[]{0, 10}, 2), 2,
                new ByteGroup(new byte[]{0, 11}, 2), 2,
                new ByteGroup(new byte[]{(byte) 0xFF, 0}, 2), 3,
                new ByteGroup(new byte[]{'A'}, 1), 1);
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            CanonicalCodebookIO.writeCompactCodeBook(expected, 2, out);
            out.writeByte(0xA5);
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            Map<ByteGroup, Integer> actual = CanonicalCodebookIO.readCompactCodeBook(in, 2, 1);
            if (!expected.equals(actual) || in.readUnsignedByte() != 0xA5 || in.read() != -1) {
                throw new AssertionError("Compact codebook round trip failed");
            }
        }
        System.out.println("Compact codebook round trip: PASS");

        checkInvalidCompactCodebook(new byte[]{0, 0, 0, 0, 0}, 2, 1,
                "Codebook is missing the short group");
        checkInvalidCompactCodebook(new byte[]{0, 0, 0, 2, 1, 0, 0}, 2, 0,
                "Duplicate full group in codebook");
        checkInvalidCompactCodebook(new byte[]{0, 0, 0, 1, 1, (byte) 0x80, (byte) 0x80},
                1, 0, "Variable-length integer exceeds the group size");
        System.out.println("Invalid compact codebooks: PASS");
    }

    private static void checkInvalidCompactCodebook(byte[] encoded, int n, int shortLength,
            String expectedMessage) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(encoded))) {
            try {
                CanonicalCodebookIO.readCompactCodeBook(in, n, shortLength);
                throw new AssertionError("Expected IOException: " + expectedMessage);
            } catch (IOException error) {
                if (!expectedMessage.equals(error.getMessage())) {
                    throw error;
                }
            }
        }
    }

    private static void testUnsignedVarInts() throws IOException {
        int[] values = {0, 1, 127, 128, 300};
        byte[] expectedBytes = {0, 1, 0x7F, (byte) 0x80, 1, (byte) 0xAC, 2};
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        try (DataOutputStream out = new DataOutputStream(buffer)) {
            for (int value : values) {
                CanonicalCodebookIO.writeUnsignedVarInt(BigInteger.valueOf(value), out);
            }
        }
        if (!Arrays.equals(expectedBytes, buffer.toByteArray())) {
            throw new AssertionError("Unexpected varint bytes");
        }

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(expectedBytes))) {
            for (int value : values) {
                BigInteger actual = CanonicalCodebookIO.readUnsignedVarInt(in);
                if (!BigInteger.valueOf(value).equals(actual)) {
                    throw new AssertionError("Expected varint " + value + ", got " + actual);
                }
            }
            if (in.read() != -1) {
                throw new AssertionError("Unexpected bytes after varints");
            }
        }
        System.out.println("Unsigned varint round trip: PASS");

        try (DataInputStream in = new DataInputStream(
                new ByteArrayInputStream(new byte[]{(byte) 0x80}))) {
            try {
                CanonicalCodebookIO.readUnsignedVarInt(in);
                throw new AssertionError("Expected EOFException for truncated varint");
            } catch (EOFException expected) {
                System.out.println("Truncated varint: PASS");
            }
        }
    }

    private static void testByteGroupDifference() {
        BigInteger previous = new BigInteger(1, new byte[]{'A', 'B'});
        BigInteger current = new BigInteger(1, new byte[]{'A', 'C'});

        BigInteger difference = current.subtract(previous);
        BigInteger recovered = previous.add(difference);
        if (!BigInteger.ONE.equals(difference) || !current.equals(recovered)) {
            throw new AssertionError("Expected a difference of one from AB to AC");
        }

        System.out.println("Byte-group difference: PASS");
    }



    private static void testPackedLengths() throws IOException {
        int[] lengths = {2, 2, 1, 5};
        int width = 3;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        BitOutputStream writer = new BitOutputStream(buffer);
        for (int length : lengths) {
            CanonicalCodebookIO.writePackedLength(writer, length, width);
        }
        writer.finish();

        byte[] packed = buffer.toByteArray();
        if (!Arrays.equals(packed, new byte[]{72, (byte) 208})) {
            throw new AssertionError("Unexpected packed length bytes");
        }

        BitInputStream reader = new BitInputStream(new ByteArrayInputStream(packed));
        for (int expected : lengths) {
            int actual = CanonicalCodebookIO.readPackedLength(reader, width);
            if (actual != expected) {
                throw new AssertionError("Expected packed length " + expected + ", got " + actual);
            }
        }
        System.out.println("Packed lengths: PASS");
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
