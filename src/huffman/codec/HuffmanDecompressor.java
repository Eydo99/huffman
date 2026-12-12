package huffman.codec;

import huffman.codec.canonical.CanonicalHuffmanCodec;
import huffman.codec.tree.TreeHuffmanCodec;
import huffman.model.DecompressionHeader;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

public class HuffmanDecompressor {



    private static final HuffmanCodec TREE_CODEC = new TreeHuffmanCodec();
    private static final HuffmanCodec CANONICAL_CODEC = new CanonicalHuffmanCodec();

    public static void canonicalDecompress(Path input, Path output) throws IOException {
        CANONICAL_CODEC.decompress(input, output);
    }

    public static void decompress(Path input, Path output) throws IOException {
        TREE_CODEC.decompress(input, output);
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
