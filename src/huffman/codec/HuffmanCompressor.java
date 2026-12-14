package huffman.codec;

import huffman.codec.canonical.CanonicalHuffmanCodec;
import huffman.codec.tree.TreeHuffmanCodec;
import huffman.codec.hybrid.HybridHuffmanCodec;
import huffman.model.*;
import huffman.bits.BitOutputStream;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static huffman.codec.SelectedArchiveFormat.*;

public class HuffmanCompressor {

    private static final int GROUP_READ_BLOCK_BYTES = 64 * 1024;

    //compress the file using the selected codec
    public static void compressSelected(Path input, Path output, int n, HuffmanCodec codec) throws IOException {

        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //choose the compressor according to the codecId
        int codecId =switch(codec){
            case TreeHuffmanCodec tee->TREE_CODEC_ID;
            case CanonicalHuffmanCodec canonical->CANONICAL_CODEC_ID;
            case HybridHuffmanCodec hybrid->HYBRID_CODEC_ID;
            default->throw new IllegalArgumentException("Unsupported archive codec");
        };

        //create a temp file to store the payload
        Path payload = Files.createTempFile("huffman-payload-", ".hc");

        try {

            //compress the input file and store it in temp payload
            codec.compress(input, payload, n);

            //open the output file
            try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output)))) {

                //write the outer headers
                out.writeInt(ARCHIVE_MAGIC);
                out.writeByte(codecId);

                //write the compressed input
                Files.copy(payload, out);
            }
        } finally {

            //delete the temp file
            Files.deleteIfExists(payload);
        }
    }

    public static void writeHeader(DataOutputStream out, long originalLength, int n) throws IOException {
        //write the basic information header at start of file(12 byte)
        //write the original file length
        out.writeLong(originalLength);

        //write the length of groups
        out.writeInt(n);
    }

    //check the original file length, group size,build the frequency dict,build the tree and return that original length and the tree
    public static CompressionPreparation prepareCompression(Path input, Path output, int n) throws IOException {
        if(n<=0)
            throw new IllegalArgumentException("Group size must be positive");


        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //get the size of the file
        long originalLength=Files.size(input);

        //build the frequency dict for each group
        Map<ByteGroup,Long> groupsFrequencies=countFrequencies(input,n);

        //build the prefixCode Tree from the frequency dict
        HuffmanNode root=buildTree(groupsFrequencies);

        return new CompressionPreparation(originalLength, root);
    }

    //read a file,count different byte groups in it and return frequency for each group
    private static  Map<ByteGroup,Long> countFrequencies(Path path,int n) throws IOException
    {
        if(n<=0) throw new IllegalArgumentException("Group size must be positive");

        //for small groups use the array counter
        if (n==1||n==2||n==3) {
            return countSmallGroups(path, n);
        }

        //create the dictionary that will store the frequencies for each group
        HashMap<ByteGroup,Long> groupsFrequencies=new HashMap<>();

        //create the buffer that will store the stream
        int blockSize=Math.max(n,alignedBlockSize(n));
        int bufferSize=(int) Math.min((long) blockSize,Files.size(path));
        byte[] buffer=new byte[bufferSize];

        try(var input=new BufferedInputStream(Files.newInputStream(path))) {
            int count;

            //continue until the file is completely read
            while ((count=input.readNBytes(buffer,0,buffer.length))>0)
            {
                //read group by group
                for (int start=0;start<count;) {

                    //get the current group size
                    int groupSize = Math.min(n,count-start);

                    //create a byte group with bytes copying from the start
                    ByteGroup group = new ByteGroup(buffer, start, groupSize);

                    //add it to the Map
                    groupsFrequencies.merge(group, 1L, Long::sum);

                    //go to the next group
                    start += groupSize;
                }
            }
        }
        return groupsFrequencies;
    }

    //read a file,count different byte groups in it,return frequency for each group but just for small group sizes(1,2,3)
    private static Map<ByteGroup, Long> countSmallGroups(Path path, int n) throws IOException
    {

        //the array counter that will store the frequency for the bytes
        long[] counts=new long[1<<(8*n)];


        //Choose a buffer size that fits whole groups.
        int blockSize = alignedBlockSize(n);

        //create the buffer that will store the stream
        byte[] buffer = new byte[blockSize];

        //variable that will store the final short group if exits
        ByteGroup shortGroup = null;


        //open the input file
        try(var input=Files.newInputStream(path)) {
            int count;

            //continue until the file is completely read
            while ((count=input.readNBytes(buffer,0,buffer.length))>0)
            {

                //Read a block and find where the last full group ends
                int fullBytes=count-(count % n);

                //Count each full group.
                for (int start=0;start<fullBytes;start+=n)
                {
                    int index = packGroup(buffer, start, n);

                    //increment the counter of that byte combination
                    counts[index]++;
                }

                //there are leftover bytes
                if (fullBytes < count) {

                    //save them in the trailing short group
                    byte[] tail = Arrays.copyOfRange(buffer, fullBytes, count);
                    shortGroup = new ByteGroup(tail, tail.length);
                }
            }
        }

        //create the dictionary that will store the frequencies for each group
        HashMap<ByteGroup,Long> groupsFrequencies=new HashMap<>();

        //loop over the counts array
        for(int i=0;i<counts.length;i++)
        {
            //skip the non-occured bytes
            if(counts[i]==0)
                continue;

            //variable to store the bytes
            byte[] groupBytes=new byte[n];

            int packed = i;
            for(int j=n-1;j>=0;j--)
            {
                //reverses the packing loop
                groupBytes[j]=(byte) packed;
                packed>>>=8;
            }

            //add the byte group to the map with its frequency
            groupsFrequencies.put(new ByteGroup(groupBytes,groupBytes.length),counts[i]);
        }

        //if exist a trailing short group
        if(shortGroup!=null)
        {
            //add it as a byte group to the map with frequency =1
            groupsFrequencies.put(shortGroup, 1L);
        }

        //return the frequency map
        return groupsFrequencies;
    }

    //take the frequency for each group,build the prefix code Tree and return its root
    private static HuffmanNode buildTree(Map<ByteGroup,Long> groupsFrequencies)
    {

        //pq is used for the minimum frequencies extractions and insertions
        PriorityQueue<HuffmanNode> pq=new PriorityQueue<>(Comparator.comparingLong(HuffmanNode::getFrequency));

        //add all groups to the pq
        for(Map.Entry<ByteGroup, Long> entry: groupsFrequencies.entrySet())
        {
            ByteGroup group=entry.getKey();
            long frequency=entry.getValue();

            pq.add(new HuffmanNode(group,frequency,null,null));
        }


        while (pq.size()>1)
        {
            //remove the 2 trees with the min frequency
            HuffmanNode left=pq.poll();
            HuffmanNode right=pq.poll();

            //merge them into a new tree whose frequency is the sum of the 2 trees
            pq.add(new HuffmanNode(null, left.getFrequency()+ right.getFrequency(),left,right));
        }

        //return root
        return pq.poll();
    }

    //take the input file,group length,prefix codes,and the bit output stream and write the code for each byte group into the output file
    public static void writePayload(Path input,int n,Map<ByteGroup,String> prefixCodes,BitOutputStream bits) throws IOException
    {
        //use the optimized lookup for small group sizes
        if(n==1||n==2||n==3)
        {
            writeSmallGroupPayload(input,n,prefixCodes,bits);
            return;
        }

        //Open a new BufferedInputStream on input
        try(BufferedInputStream source=new BufferedInputStream((Files.newInputStream(input))))
        {
            int bufferSize = (int) Math.min((long) n, Files.size(input));
            byte[] buffer=new byte[bufferSize];
            int count;

            //continue until the file is completely read
            while ((count=source.readNBytes(buffer,0,buffer.length))>0)
            {

                //create a new byte group object using the buffer and count
                ByteGroup currentByteGroup=new ByteGroup(buffer,count);

                //get the prefix code for that group
                String prefixCode=prefixCodes.get((currentByteGroup));

                //write the code into the output
                writeCode(bits, prefixCode);
            }

        }
    }

    //method that writes the payload using array lookups instead of hashmaps for small group sizes(1,2,3)
    private static void writeSmallGroupPayload(Path input, int n, Map<ByteGroup, String> prefixCodes, BitOutputStream bits) throws IOException
    {
        //get the lookup table for prefix codes of full groups and short group
        SmallGroupCodes codes = buildSmallGroupCodes(prefixCodes, n);
        String[] table = codes.fullGroupCodes();
        String shortGroupCode = codes.shortGroupCode();

        //get the packed arrays of values and lengths for valid codes in table
        PackedCodes packed=buildPackedCodes(table);

        //Choose a buffer size that fits whole groups.
        int blockSize = alignedBlockSize(n);

        //create the buffer that will store the stream
        byte[] buffer = new byte[blockSize];

        //open the input file
        try(var source=Files.newInputStream(input)) {

            int count;

            //continue until the file is completely read
            while ((count=source.readNBytes(buffer, 0, buffer.length)) > 0) {

                //Read a block and find where the last full group ends
                int fullBytes = count - (count % n);

                //loop over the full groups
                for (int start = 0; start < fullBytes; start += n) {

                    //get the index where the code is stored for that group
                    int index = packGroup(buffer, start, n);

                    //get the code stored at that index
                    String prefixCode = table[index];

                    if (prefixCode == null) {
                        throw new IOException("Missing Huffman code for a full group");
                    }

                    //get the length for the code at that index
                    int length=packed.lengths()[index];

                    //if code exists in the packed codes write it packed
                    if (length>0) {
                        bits.writeBits(packed.values()[index], length);
                    }

                    //if code doesn't exist or longer than 656 bits write bit by bit
                    else {
                        writeCode(bits, prefixCode);
                    }
                }

                //see if a short group exists or not
                if (fullBytes<count) {

                    if (shortGroupCode==null) {
                        throw new IOException("Missing Huffman code for the short final group");
                    }

                    //write the code into the output
                    writeCode(bits, shortGroupCode);
                }
            }
        }
    }

    //Build the full-group table and save any short final group’s code.
    private static SmallGroupCodes buildSmallGroupCodes(Map<ByteGroup, String> prefixCodes, int n) {

        //the table to store the codes for indexes
        String[] table = new String[1 << (8 * n)];

        //var to store the code for short group if exist
        String shortGroupCode = null;

        //loop over groups
        for (Map.Entry<ByteGroup, String> entry : prefixCodes.entrySet()) {

            //get the key's bytes
            byte[] groupBytes = entry.getKey().getBytes();

            //full group
            if (groupBytes.length == n) {

                //store at the index equivalent for that group its code
                table[packGroup(groupBytes, 0, n)] = entry.getValue();

                //short group
            } else if (shortGroupCode == null) {

                //store its code
                shortGroupCode = entry.getValue();
            }
        }

        return new SmallGroupCodes(table, shortGroupCode);
    }

    //method that calculates the block size for the buffer 
    private static int alignedBlockSize(int n) {
        return (GROUP_READ_BLOCK_BYTES / n) * n;
    }

    //take an array of bytes,how much bytes to read,where to start and return the index for that group
    private static int packGroup(byte[] bytes, int offset, int length) {

        int index = 0;

        for (int j = 0; j < length; j++) {
            //Shift the packed bytes left to make room for the next byte.
            index = (index << 8) | (bytes[offset + j] & 0xFF);
        }
        return index;
    }

    //Write each character of the code as a bit.
    private static void writeCode(BitOutputStream bits, String code) throws IOException {
        for (int i = 0; i < code.length(); i++) {
            bits.writeBit(code.charAt(i) - '0');
        }
    }

    //method that takes the table lookup for codes and convert it to 2 arrays of values and lengths
    private static PackedCodes buildPackedCodes(String[] table)
    {
        //array to store the values of codes
        long[] packedCodes=new long[table.length];

        //array to store the lengths of those codes
        byte[] packedLengths=new byte[table.length];

            //visit each slot in the lookup table
            for (int index=0;index<table.length;index++) {

                //get the code in that slot
                String code=table[index];

                //if no code in that slot or the length is bigger than 56 bits supported by the writeBits skip
                if (code==null||code.length()>56) {
                    continue;
                }

                long value=0;

                //read the code from left to right
                for (int i=0;i<code.length();i++) {

                    //accumulate the bits in value one by one
                    value=(value << 1)|(code.charAt(i) - '0');
                }

                //store the value of the code
                packedCodes[index]=value;

                //store the length of code corresponding to that index
                packedLengths[index]=(byte)code.length();
        }

            return new PackedCodes(packedCodes,packedLengths);
    }
}
