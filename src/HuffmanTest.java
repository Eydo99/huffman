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
        }
    }
}
