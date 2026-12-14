package huffman.codec;

import huffman.codec.canonical.CanonicalHuffmanCodec;
import huffman.codec.tree.TreeHuffmanCodec;
import huffman.codec.hybrid.HybridHuffmanCodec;
import huffman.model.DecompressionHeader;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static huffman.codec.SelectedArchiveFormat.*;

public class HuffmanDecompressor {



    private static final HuffmanCodec TREE_CODEC = new TreeHuffmanCodec();
    private static final HuffmanCodec CANONICAL_CODEC = new CanonicalHuffmanCodec();
    private static final HuffmanCodec HYBRID_CODEC = new HybridHuffmanCodec();

    //decompress the file according to the given codec
    public static void decompressSelected(Path input, Path output) throws IOException {

        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //open the input file
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(input)))) {

            //read the archive magic to check that file was compressed by our compressors
            if (in.readInt() != ARCHIVE_MAGIC) {
                throw new IOException("Invalid archive format marker");
            }

            //read the codecId to know which compressor compressed the file
            HuffmanCodec codec = switch (in.readUnsignedByte()) {
                case TREE_CODEC_ID -> TREE_CODEC;
                case CANONICAL_CODEC_ID -> CANONICAL_CODEC;
                case HYBRID_CODEC_ID -> HYBRID_CODEC;
                default -> throw new IOException("Unsupported archive codec ID");
            };

            //create a temp file to store the payload
            Path payload = Files.createTempFile("huffman-payload-", ".hc");
            try {

                //copy the remaining of input file to the payload temp file
                Files.copy(in, payload, StandardCopyOption.REPLACE_EXISTING);

                //decompress the payload
                codec.decompress(payload, output);
            } finally {
                //delete the temp file
                Files.deleteIfExists(payload);
            }
        }
    }

    //open the file with wrappers after making sure that there are no conflicts between input and output paths
    public static DataInputStream openCompressedInput(Path input, Path output) throws IOException {

        //make sure that the output file is different from the input file to prevent overriding the compressed file
        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //open the input compressed file
        return new DataInputStream(new BufferedInputStream(Files.newInputStream(input)));
    }

    //take the input file and read the original file length and group size do checks on them and return a header containing them
    public static DecompressionHeader readHeader(DataInputStream source) throws IOException {

        //read the original file length
        long originalFileLength=source.readLong();

        //read the group bytes size
        int n=source.readInt();

        //length can't be -va and n must be +ve
        if(originalFileLength<0 || n<=0)
            throw new IOException("Invalid Huffman Header");

        return new DecompressionHeader(originalFileLength, n);
    }
}
