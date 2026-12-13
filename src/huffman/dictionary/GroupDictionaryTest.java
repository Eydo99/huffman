package huffman.dictionary;

import huffman.model.ByteGroup;
import java.util.ArrayList;
import java.util.List;

public class GroupDictionaryTest {
    public static void main(String[] args) {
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
