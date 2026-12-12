package huffman.codec;

import java.io.IOException;
import java.nio.file.Path;

public interface HuffmanCodec {
    void compress(Path input, Path output, int n) throws IOException;

    void decompress(Path input, Path output) throws IOException;
}
