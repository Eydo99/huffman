import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

public class HuffmanCompressor {

    //read a file,count different byte groups in it and return frequency for each group
    public static Map<ByteGroup,Long> countFrequencies(Path path,int n) throws IOException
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
    public static HuffmanNode buildTree(Map<ByteGroup,Long> groupsFrequencies)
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

    //use the prefixCode tree to buil the prefix codes for each group
    public Map<ByteGroup,String> buildCodeWordsTable(HuffmanNode root)
    {
        Map<ByteGroup,String> codes=new HashMap<>();

        //if no tree exists then no codes
        if(root !=null)
            collectCodes(root,"",codes);

        //return the prefix code for each group
        return codes;
    }

    //helper function to traverse the tree
    private void collectCodes(HuffmanNode node,String path,Map<ByteGroup,String> codes)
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
}
