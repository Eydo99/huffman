package huffman.codec.hybrid;

public record HybridArchive(long originalFileLength, int n, int tokenCount,
                             StreamCompression flags, StreamCompression literals,
                             StreamCompression lengths, StreamCompression distances) {}
