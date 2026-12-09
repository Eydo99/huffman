import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

public class HuffmanCompressor {


    //take the input file and the groups length and write the compressed file in the output path
    public static void compress(Path input,Path output,int n) throws IOException
    {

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

        //open the destination using Files and wrap it with bufferedOutputStream for efficiency and DataOutputStream
        //for WriteLong and WriteInt
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output))))
        {
            //write the basic information header at start of file(12 byte)
            //write the original file length
            out.writeLong(originalLength);

            //write the length of groups
            out.writeInt(n);

            //get an object from the bit writer
            BitOutputStream bits=new BitOutputStream(out);

            //the file is empty then no compression
            if(root==null)
                return;

            //write the tree into the output file
            HuffmanTreeIO.writeTree(root,bits,n,originalLength%n!=0);


            //Build the code table
            Map<ByteGroup,String> prefixCodes=buildCodeWordsTable(root);

            //write the prefix code of each group in the correct order
            writePayload(input,n,prefixCodes,bits);

            //add zero padding at the very end if needed.
            bits.finish();
        }
    }

    //read a file,count different byte groups in it and return frequency for each group
    private static   Map<ByteGroup,Long> countFrequencies(Path path,int n) throws IOException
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

    //use the prefixCode tree to build the prefix codes for each group
    private static Map<ByteGroup,String> buildCodeWordsTable(HuffmanNode root)
    {
        Map<ByteGroup,String> codes=new HashMap<>();

        //if no tree exists then no codes
        if(root !=null)
            collectCodes(root,"",codes);

        //return the prefix code for each group
        return codes;
    }

    //helper function to traverse the tree
    private static void collectCodes(HuffmanNode node,String path,Map<ByteGroup,String> codes)
    {
        //if node is leaf,then add the group inside it and its prefix code
        //if the tree is only the root,then its path will be just 0
        if(node.getLeft()==null && node.getRight()==null) {
            codes.put(node.getGroup(), path.isEmpty() ? "0" : path);
            return;
        }

        //traverse left with added code 0
        collectCodes(node.getLeft(),path+"0",codes);

        //traverse right with added code 1
        collectCodes(node.getRight(),path+"1",codes);
    }


    //take the input file,group length,prefix codes,and the bit output stream and write the code for each byte group into the output file
    private static void writePayload(Path input,int n,Map<ByteGroup,String> prefixCodes,BitOutputStream bits) throws IOException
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
