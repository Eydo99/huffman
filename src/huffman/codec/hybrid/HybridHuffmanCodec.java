package huffman.codec.hybrid;

import huffman.codec.HuffmanCodec;
import huffman.codec.canonical.CanonicalHuffmanCodec;
import huffman.codec.tree.TreeHuffmanCodec;
import huffman.model.ByteGroup;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class HybridHuffmanCodec implements HuffmanCodec {

    @Override
    public void compress(Path input,Path output,int n) throws IOException {

        if(n<=0)
            throw new IllegalArgumentException("Group size must be positive");

        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //read the input file and get its groups and length
        InputGroups inputGroups = readInputGroups(input, n);

        //convert the byteGroups into tokens
        List<GroupDictionary.Token> tokens=GroupDictionary.encodeTokens(inputGroups.groups(),n);

        int tokenCount=tokens.size();

        //write the 4 streams using tokens array into byte arrays
        byte[] flagBytes=DictionaryTokenIO.writeFlags(tokens);
        byte[] literalBytes=DictionaryTokenIO.writeLiterals(tokens);
        byte[] LengthBytes=DictionaryTokenIO.writeLengths(tokens);
        byte[] distanceBytes=DictionaryTokenIO.writeDistances(tokens);

        //compress the byte arrays
        StreamCompression flags = chooseBestCompression(flagBytes, 1, 2, 3, 4, 5);

        //Each literal contains one original n-byte group with a possible short group at the end.
        StreamCompression literals = chooseBestCompression(literalBytes, n);

        //writeLengths stores each match length in one byte.
        StreamCompression lengths = chooseBestCompression(LengthBytes, 1);

        //writeDistances stores each match distance in two bytes so Huffman sees the whole distance as one symbol.
        StreamCompression distances = chooseBestCompression(distanceBytes, 2);

        //write the contents into the output file
        writeArchive(output, new HybridArchive(inputGroups.originalFileLength(), n, tokenCount, flags, literals, lengths, distances));
    }

    @Override
    public void decompress(Path input,Path output) throws IOException
    {
        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //read the contents inside the input file
        HybridArchive archive = readArchive(input);

        //decompress the streams into original Bytes and decode them back to tokens
        List<GroupDictionary.Token> decodedTokens = DictionaryTokenIO.readTokens(decompressStream(archive.flags()),
                decompressStream(archive.literals()), decompressStream(archive.lengths()),
                decompressStream(archive.distances()), archive.tokenCount(), archive.n(), archive.originalFileLength());

        //convert those tokens back to byte groups
        List<ByteGroup> decodedGroups = GroupDictionary.decodeTokens(decodedTokens);

        //write the groups to the output fi;e
        writeDecodedGroups(output, decodedGroups);
    }




    //take the input file,read its groups and return them along with the file size
    private static InputGroups readInputGroups(Path input, int n) throws IOException {

        //variable to store the length of input file
        long originalFileLength=0;

        //list to store the read group bytes from the input file
        ArrayList<ByteGroup> groups=new ArrayList<>();

        //open the input file for reading in level of bytes
        try(var source=new BufferedInputStream(Files.newInputStream(input))) {

            //create the buffer that will store the stream
            int bufferSize = (int) Math.min((long) n, Files.size(input));
            byte[] buffer=new byte[bufferSize];

            int count;

            //continue until the file is completely read
            while ((count=source.readNBytes(buffer,0,buffer.length))>0)
            {
                //add the written bytes to the file length
                originalFileLength+=count;

                //copy the buffer contents into a new byteGroup object
                ByteGroup currentByteGroup=new ByteGroup(buffer,count);

                //add the group to the list in file order
                groups.add(currentByteGroup);
            }
        }

        return new InputGroups(originalFileLength, groups);
    }

    //take the output file and write the decoded groups to it
    private static void writeDecodedGroups(Path output, List<ByteGroup> decodedGroups) throws IOException {
        //open destination file to write in
        try(var destination =new BufferedOutputStream(Files.newOutputStream(output))) {
            //write the decoded groups back to the output file
            for (ByteGroup group : decodedGroups)
                destination.write(group.getBytes());
        }
    }

    //take the output file and the archive contents and write them
    private static void writeArchive(Path output, HybridArchive archive) throws IOException {

        //open the destination file
        try(var destination=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output))))
        {
            //write the header-bytes (16 bytes)
            destination.writeLong(archive.originalFileLength());
            destination.writeInt(archive.n());
            destination.writeInt(archive.tokenCount());

            //write the 4 streams
            writeStream(destination, archive.flags());
            writeStream(destination, archive.literals());
            writeStream(destination, archive.lengths());
            writeStream(destination, archive.distances());

        }
    }

    //take the input path and read and validate its contents then return them
    private static HybridArchive readArchive(Path input) throws IOException {

        //open the input file
        try(var source=new DataInputStream(new BufferedInputStream(Files.newInputStream(input))))
        {
            //read the file length
            long originalFileLength=source.readLong();

            if(originalFileLength<0)
                throw new IOException("File length cant be negative");

            //read the group size
            int n=source.readInt();

            if(n<=0)
                throw new IOException("group size must be positive");

            //read the token count
            int tokenCount=source.readInt();

            if(tokenCount<0)
                throw new IOException("tokens can't be negative");

            //read the 4 streams
            StreamCompression flags=readStream(source);
            StreamCompression literals=readStream(source);
            StreamCompression lengths=readStream(source);
            StreamCompression distances=readStream(source);

            return new HybridArchive(originalFileLength, n, tokenCount, flags, literals, lengths, distances);
        }
    }


    //method that takes the output file and the stream and write it into it
    private static void writeStream(DataOutputStream out,StreamCompression stream) throws IOException {

        //tell the reader which Huffman decoder to use.
        out.writeByte(stream.codecId());
        //tell it how many compressed bytes to read.
        out.writeInt(stream.bytes().length);

        //writes the compressed bytes.
        out.write(stream.bytes());
    }
    //method that takes the input file  and reads the Stream inside it
    private static StreamCompression readStream(DataInputStream in) throws IOException {

        //Read the codec ID
        int codecId=in.readUnsignedByte();

        if(codecId!=0 && codecId!=1)
            throw new IOException("codec ID must be either 0 or 1");

        //Read the compressed byte count
        int bytesCount=in.readInt();

        if(bytesCount<=0)
            throw new IOException("Bytes count must be positive");

        //Read the compressed bytes
        byte[] groupBytes=in.readNBytes(bytesCount);

        if(groupBytes.length<bytesCount)
            throw new EOFException();

        //return a StreamCompression object with the read codecId and compressed bytes
        return new StreamCompression(codecId,groupBytes);
    }


    //try different compression algorithms on the bytes to compress and return the best compression algorithm with its compressed bytes
    private static StreamCompression chooseBestCompression(byte[] bytes,int... groupSizes) throws IOException {

        //an array that holds two compression algorithms and use the indexes as coded ids
        HuffmanCodec[] codecs={new TreeHuffmanCodec(),new CanonicalHuffmanCodec()};

        //variable to store the best compression object
        StreamCompression best=null;

        //loop over the available codecs
        for(int codecId=0;codecId<codecs.length;codecId++)
        {
            //try different group sizes from 1 to 5
            for(int groupSize:groupSizes)
            {
                //get the compressed bytes using the codec and group size combination
                byte[] compressedBytes= compressStream(bytes,codecs[codecId],groupSize);

                //update the best if the compressed bytes are less for the same bytes
                if(best==null||compressedBytes.length<best.bytes().length)
                    best=new StreamCompression(codecId,compressedBytes);
            }
        }

        //return the best algorithm with the compressed bytes
        return best;
    }

    //takes the packed Bytes,compresses them with one Huffman codec and group size and give back the compressed bytes.
    private static byte[] compressStream(byte[] Bytes, HuffmanCodec codec, int groupSize) throws IOException {

        //creates a directory with a unique name
        Path tempDir = Files.createTempDirectory("huffman-stream-");

        //builds the paths
        Path rawPath = tempDir.resolve("stream.bin");
        Path compressedPath = tempDir.resolve("stream.hc");



        try {

            //write the raw flagBytes into the raw path
            Files.write(rawPath,Bytes);

            //compress the flag file using flag group size
            codec.compress(rawPath, compressedPath, groupSize);

            //return the compressed bytes
            return Files.readAllBytes(compressedPath);
        }finally {

            //Clean up both files and the directory
            Files.deleteIfExists(rawPath);
            Files.deleteIfExists(compressedPath);
            Files.deleteIfExists(tempDir);
        }
    }

    //helper method that decompress one stream
    private static byte[] decompressStream(StreamCompression stream) throws IOException {

        HuffmanCodec codec= stream.codecId()==0? new TreeHuffmanCodec():new CanonicalHuffmanCodec();

        //creates a directory with a unique name
        Path tempDir = Files.createTempDirectory("huffman-stream-");

        //builds the paths
        Path decodedPath = tempDir.resolve("stream.bin");
        Path compressedPath = tempDir.resolve("stream.hc");

        try{

            //write the compressed bytes to the compressed file
            Files.write(compressedPath,stream.bytes());

            //decompress the compressed file to the temp output decoded file
            codec.decompress(compressedPath,decodedPath);

            //return the decompressed bytes
            return Files.readAllBytes(decodedPath);
        }finally {

            //Clean up both files and the directory
            Files.deleteIfExists(decodedPath);
            Files.deleteIfExists(compressedPath);
            Files.deleteIfExists(tempDir);
        }
    }

}
