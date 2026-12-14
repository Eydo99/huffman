package huffman.codec.hybrid;

import huffman.model.ByteGroup;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

public class GroupDictionaryTest {
    public static void main(String[] args) throws IOException {
        ByteGroup ab = new ByteGroup(new byte[]{'A', 'B'}, 2);
        ByteGroup cd = new ByteGroup(new byte[]{'C', 'D'}, 2);

        List<ByteGroup> decoded = GroupDictionary.decodeTokens(List.of(
                new GroupDictionary.Literal(ab),
                new GroupDictionary.Literal(cd),
                new GroupDictionary.Match(2, 2)));
        if (!List.of(ab, cd, ab, cd).equals(decoded)) {
            throw new AssertionError("Expected decoded groups AB | CD | AB | CD");
        }
        System.out.println("Dictionary copy: PASS");

        try {
            GroupDictionary.decodeTokens(List.of(
                    new GroupDictionary.Literal(ab),
                    new GroupDictionary.Match(2, 1)));
            throw new AssertionError("Expected an invalid dictionary distance to be rejected");
        } catch (IllegalArgumentException expected) {
            System.out.println("Invalid dictionary distance: PASS");
        }

        ByteGroup a = new ByteGroup(new byte[]{'A'}, 1);
        ByteGroup b = new ByteGroup(new byte[]{'B'}, 1);
        ByteGroup c = new ByteGroup(new byte[]{'C'}, 1);
        ByteGroup d = new ByteGroup(new byte[]{'D'}, 1);

        checkEncoding("One-byte input groups", List.of(a, b, c, d, a, b, c, d), 1,
                List.of(new GroupDictionary.Literal(a), new GroupDictionary.Literal(b),
                        new GroupDictionary.Literal(c), new GroupDictionary.Literal(d),
                        new GroupDictionary.Match(4, 4)));
        checkEncoding("Two-byte input groups", List.of(ab, cd, ab, cd), 2,
                List.of(new GroupDictionary.Literal(ab), new GroupDictionary.Literal(cd),
                        new GroupDictionary.Match(2, 2)));
        checkEncoding("Three-byte repeat stays literal", List.of(a, b, c, a, b, c), 1,
                List.of(new GroupDictionary.Literal(a), new GroupDictionary.Literal(b),
                        new GroupDictionary.Literal(c), new GroupDictionary.Literal(a),
                        new GroupDictionary.Literal(b), new GroupDictionary.Literal(c)));

        List<ByteGroup> block = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            block.add(new ByteGroup(new byte[]{0, 0, (byte) (i >>> 8), (byte) i}, 4));
        }
        List<ByteGroup> repeated = new ArrayList<>(block);
        repeated.addAll(block);
        List<GroupDictionary.Token> capped = GroupDictionary.encodeTokens(repeated, 4);
        int longestMatch = 0;
        for (GroupDictionary.Token token : capped) {
            if (token instanceof GroupDictionary.Match(int distance, int length)) {
                longestMatch = Math.max(longestMatch, length);
            }
        }
        if (longestMatch != 255 || !repeated.equals(GroupDictionary.decodeTokens(capped))) {
            throw new AssertionError("Expected a maximum match of 255 groups and an exact round trip");
        }
        System.out.println("Dictionary match cap: PASS");

        for (int invalidSize : new int[]{0, -1}) {
            try {
                GroupDictionary.encodeTokens(List.of(a), invalidSize);
                throw new AssertionError("Expected invalid group size to be rejected");
            } catch (IllegalArgumentException expected) {
                // Expected.
            }
        }
        System.out.println("Invalid dictionary group size: PASS");
        checkCandidateLimit();
        checkWindowBoundary();
        checkTokenStreams(ab, cd);
        checkTokenRoundTrip(ab, cd);
        checkHybridRoundTrip("match and short final literal", "ABCDABCDE", 2);
        checkHybridRoundTrip("literals only", "ABCDE", 2);
        checkHybridRoundTrip("empty input", "", 2);
    }

    private static void checkHybridRoundTrip(String name, String content, int n) throws IOException {
        Path directory = Files.createTempDirectory("huffman-hybrid-test-");
        Path input = directory.resolve("input.bin");
        Path archive = directory.resolve("archive.hc");
        Path decoded = directory.resolve("decoded.bin");
        try {
            Files.write(input, content.getBytes(StandardCharsets.US_ASCII));
            HybridHuffmanCodec codec = new HybridHuffmanCodec();
            codec.compress(input, archive, n);
            codec.decompress(archive, decoded);
            if (Files.mismatch(input, decoded) != -1) {
                throw new AssertionError("Hybrid round trip changed the input: " + name);
            }
            System.out.println("Hybrid round trip (" + name + "): PASS");
        } finally {
            Files.deleteIfExists(decoded);
            Files.deleteIfExists(archive);
            Files.deleteIfExists(input);
            Files.deleteIfExists(directory);
        }
    }

    private static void checkTokenRoundTrip(ByteGroup ab, ByteGroup cd) throws IOException {
        ByteGroup e = new ByteGroup(new byte[]{'E'}, 1);
        List<GroupDictionary.Token> expected = List.of(
                new GroupDictionary.Literal(ab),
                new GroupDictionary.Literal(cd),
                new GroupDictionary.Match(2, 2),
                new GroupDictionary.Literal(e));

        byte[] flags = DictionaryTokenIO.writeFlags(expected);
        byte[] literals = DictionaryTokenIO.writeLiterals(expected);
        byte[] lengths = DictionaryTokenIO.writeLengths(expected);
        byte[] distances = DictionaryTokenIO.writeDistances(expected);

        List<GroupDictionary.Token> actual = DictionaryTokenIO.readTokens(
                flags, literals, lengths, distances, expected.size(), 2, 9);
        if (!expected.equals(actual) || !List.of(ab, cd, ab, cd, e).equals(GroupDictionary.decodeTokens(actual))) {
            throw new AssertionError("Expected decoded groups AB | CD | AB | CD | E");
        }
        System.out.println("Dictionary token round trip with short final literal: PASS");

        try {
            DictionaryTokenIO.readTokens(flags, literals, lengths,
                    Arrays.copyOf(distances, distances.length - 1), expected.size(), 2, 9);
            throw new AssertionError("Expected EOFException for a truncated distance");
        } catch (EOFException expectedException) {
            System.out.println("Truncated dictionary distance stream: PASS");
        }
    }

    private static void checkTokenStreams(ByteGroup ab, ByteGroup cd) throws IOException {
        List<GroupDictionary.Token> tokens = List.of(
                new GroupDictionary.Literal(ab),
                new GroupDictionary.Literal(cd),
                new GroupDictionary.Match(2, 2));

        checkBytes("Flags", new byte[]{0x20}, DictionaryTokenIO.writeFlags(tokens));
        checkBytes("Literals", new byte[]{'A', 'B', 'C', 'D'}, DictionaryTokenIO.writeLiterals(tokens));
        checkBytes("Lengths", new byte[]{0x02}, DictionaryTokenIO.writeLengths(tokens));
        checkBytes("Distances", new byte[]{0x00, 0x02}, DictionaryTokenIO.writeDistances(tokens));
        System.out.println("Dictionary token streams: PASS");
    }

    private static void checkBytes(String stream, byte[] expected, byte[] actual) {
        if (!Arrays.equals(expected, actual)) {
            HexFormat hex = HexFormat.ofDelimiter(" ");
            throw new AssertionError(stream + " expected " + hex.formatHex(expected)
                    + " but got " + hex.formatHex(actual));
        }
    }

    private static void checkWindowBoundary() {
        int n = 4;
        int windowGroups = 32_768 / n;
        ByteGroup first = new ByteGroup(new byte[n], n);
        for (int distance : new int[]{windowGroups, windowGroups + 1}) {
            List<ByteGroup> groups = new ArrayList<>(distance + 1);
            groups.add(first);
            for (int i = 1; i < distance; i++) {
                groups.add(new ByteGroup(new byte[]{0, 0, (byte) (i >>> 8), (byte) i}, n));
            }
            groups.add(first);

            List<GroupDictionary.Token> tokens = GroupDictionary.encodeTokens(groups, n);
            GroupDictionary.Token expected = distance == windowGroups
                    ? new GroupDictionary.Match(distance, 1)
                    : new GroupDictionary.Literal(first);
            if (!expected.equals(tokens.getLast()) || !groups.equals(GroupDictionary.decodeTokens(tokens))) {
                throw new AssertionError("Unexpected token at dictionary distance " + distance);
            }
        }
        System.out.println("Dictionary window boundary: PASS");
    }

    private static void checkCandidateLimit() {
        ByteGroup prefix = new ByteGroup(new byte[]{0, 0, 0, 0}, 4);
        ByteGroup suffix = new ByteGroup(new byte[]{0, 0, 0, 1}, 4);
        List<ByteGroup> groups = new ArrayList<>(List.of(prefix, suffix));
        for (int i = 0; i < 64; i++) {
            groups.add(prefix);
            groups.add(new ByteGroup(new byte[]{0, 0, 0, (byte) (i + 2)}, 4));
        }
        groups.add(prefix);
        groups.add(suffix);

        List<GroupDictionary.Token> tokens = GroupDictionary.encodeTokens(groups, 4);
        List<GroupDictionary.Token> tail = tokens.subList(tokens.size() - 2, tokens.size());
        // The 65th candidate would combine these last two groups into one match.
        if (!tail.equals(List.of(new GroupDictionary.Match(2, 1), new GroupDictionary.Match(130, 1)))
                || !groups.equals(GroupDictionary.decodeTokens(tokens))) {
            throw new AssertionError("Expected the matcher to skip its 65th candidate");
        }
        System.out.println("Dictionary candidate limit: PASS");
    }

    private static void checkEncoding(String name, List<ByteGroup> groups, int n,
            List<GroupDictionary.Token> expected) {
        List<GroupDictionary.Token> actual = GroupDictionary.encodeTokens(groups, n);
        if (!expected.equals(actual) || !groups.equals(GroupDictionary.decodeTokens(actual))) {
            throw new AssertionError(name + ": unexpected tokens or decoded groups");
        }
        System.out.println(name + ": PASS");
    }
}
