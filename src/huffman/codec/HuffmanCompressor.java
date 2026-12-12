package huffman.codec;

import huffman.codec.canonical.CanonicalHuffmanCodec;
import huffman.codec.tree.TreeHuffmanCodec;
import huffman.model.ByteGroup;
import huffman.model.CompressionPreparation;
import huffman.model.HuffmanNode;

import huffman.bits.BitOutputStream;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

public class HuffmanCompressor {


    private static final HuffmanCodec TREE_CODEC = new TreeHuffmanCodec();
    private static final HuffmanCodec CANONICAL_CODEC = new CanonicalHuffmanCodec();

    public static void canonicalCompress(Path input, Path output, int n) throws IOException {
        CANONICAL_CODEC.compress(input, output, n);
    }

    public static void compress(Path input, Path output, int n) throws IOException {
        TREE_CODEC.compress(input, output, n);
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

        //create the dictionary that will store the frequencies for each group
        HashMap<ByteGroup,Long> groupsFrequencies=new HashMap<>();

        //create the buffer that will store the stream
        byte[] buffer=new byte[n];

        try(var input=new BufferedInputStream(Files.newInputStream(path))) {
            int count;

            //continue until the file is completely read
            while ((count=input.readNBytes(buffer,0,buffer.length))>0)
            {
                //copy the buffer contents into a new byteGroup object
                ByteGroup currentByteGroup=new ByteGroup(buffer,count);

                //add the group to the dict
                groupsFrequencies.merge(currentByteGroup,1L,Long::sum);
            }
        }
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
        //Open a new BufferedInputStream on input
        try(BufferedInputStream source=new BufferedInputStream((Files.newInputStream(input))))
        {
            byte[] buffer=new byte[n];
            int count;

            //continue until the file is completely read
            while ((count=source.readNBytes(buffer,0,buffer.length))>0)
            {

                //create a new byte group object using the buffer and count
                ByteGroup currentByteGroup=new ByteGroup(buffer,count);

                //get the prefix code for that group
                String prefixCode=prefixCodes.get((currentByteGroup));

                //write each character of the code as a bit
                for(int i=0;i<prefixCode.length();i++)
                {
                    int bit= prefixCode.charAt(i)-'0';
                    bits.writeBit(bit);
                }
            }

        }
    }
}
