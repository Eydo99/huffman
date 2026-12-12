import java.math.BigInteger;
import java.util.*;

public class CanonicalHuffman {



    //build the canonical codes for the byte groups
    Map<ByteGroup, String> buildCanonicalCodes(HuffmanNode root) {

        //get the code lengths from the tree
        Map<ByteGroup, Integer> lengths = buildCodeLengths(root);

        //sort the groups by length and use the group bytes to break ties
        List<Map.Entry<ByteGroup, Integer>> entries = new ArrayList<>(lengths.entrySet());
        Comparator<Map.Entry<ByteGroup, Integer>> order = Comparator
                .comparingInt((Map.Entry<ByteGroup, Integer> entry) -> entry.getValue())
                .thenComparing(entry -> entry.getKey().getBytes(), Arrays::compareUnsigned);
        entries.sort(order);


        Map<ByteGroup,String> canonicalCodes=new HashMap<>();

        BigInteger code=BigInteger.ZERO;

        int previousLength=0;

        for(Map.Entry<ByteGroup,Integer> entry: entries)
        {
            //get the length of the current group
            int codeLength=entry.getValue();

            //shif it by the difference
            code=code.shiftLeft(codeLength-previousLength);
            String binary = code.toString(2);

            //pad the code to match the code length
            String padded = "0".repeat(codeLength - binary.length()) + binary;
            canonicalCodes.put(entry.getKey(), padded);

            //advance to the next available number
            code=code.add(BigInteger.ONE);

            //remember the length just used
            previousLength=codeLength;

        }

        //return the dict
        return canonicalCodes;
    }

    //take the tree and get the code length for its leaves
    private static Map<ByteGroup,Integer> buildCodeLengths(HuffmanNode root)
    {
        HashMap<ByteGroup,Integer> lengths=new HashMap<>();

        if(root!=null)
            collectCodeLengths(root,0,lengths);

        return lengths;
    }

    //helper to traverse the tree and assign each leaf its depth(length)
    private static void collectCodeLengths(HuffmanNode node, int depth, Map<ByteGroup,Integer> lengths)
    {
        //node is a leaf
        if(node.getLeft()==null && node.getRight()==null) {

            //save its group and code length
            lengths.put(node.getGroup(),depth==0? 1:depth);
            return;
        }

        //visit both children with depth+1
        collectCodeLengths(node.getLeft(),depth+1,lengths);
        collectCodeLengths(node.getRight(),depth+1,lengths);
    }


}
