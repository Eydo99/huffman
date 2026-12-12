package huffman.codec.canonical;

import huffman.model.ByteGroup;
import huffman.model.DecodeNode;
import huffman.model.HuffmanNode;

import huffman.bits.BitInputStream;

import java.io.EOFException;
import java.io.IOException;
import java.math.BigInteger;
import java.util.*;

public class CanonicalHuffman {

    //accept a tree and get its lengths
    public static Map<ByteGroup, String> buildCanonicalCodes(HuffmanNode root) {
        return buildCanonicalCodesFromLengths(buildCodeLengths(root));
    }


    //build the tree used for decoding byte groups using the group to code map
    public static DecodeNode buildDecodeTree(Map<ByteGroup,String > codes) throws IOException {
        //create one empty root
        DecodeNode root=new DecodeNode();

        //Loop through rhe codes entrySet
        for(Map.Entry<ByteGroup,String> entry:codes.entrySet())
        {
            //always start from the root
            DecodeNode current=root;

            //get the current group canonical code string
            String code = entry.getValue();

            //walk through its code string one character at a time.
            for (int i=0;i<code.length();i++) {

                //get the current bit in the code string
                char bit = code.charAt(i);

                if (current.getGroup() != null) {
                    throw new IOException("An existing code is a prefix of the new code");
                }

                //go left
                if (bit == '0') {

                    //create current.left if it’s null
                    if(current.getLeft()==null)
                    {
                        current.setLeft(new DecodeNode());
                    }

                    //move current to that child.
                    current=current.getLeft();

                }
                //go right
                else if (bit=='1') {

                    //create current.right if it’s null
                    if(current.getRight()==null)
                    {
                        current.setRight(new DecodeNode());
                    }
                    //move current to that child.
                    current=current.getRight();
                }
                //invalid move
                else
                    throw new IOException("bits must be either 1 or 0");
            }

            if (current.getLeft() != null || current.getRight() != null) {
                throw new IOException("The new code is a prefix of an existing code");
            }
            if (current.getGroup() != null) {
                throw new IOException("Duplicate code");
            }

            //store the byte group in current.group
            current.setGroup(entry.getKey());
        }

        //return the root of the tree
        return root;
    }

    //uses the decode tree built to read one group from the payload
    public static ByteGroup decodeGroup(DecodeNode root,BitInputStream bits) throws IOException {

        //variable to traverse with
        DecodeNode current=root;

        //continue till reaching a leaf where the group is saved
        while(current.getGroup()==null)
        {
            //get the current bit
            int bit =bits.readBit();

            switch (bit){

                //go left
                case 0-> current=current.getLeft();

                //go right
                case 1-> current=current.getRight();

                //file ended suddenly
                case -1 -> throw new EOFException();
            }

            if (current == null) {
                throw new IOException("Payload bit leads to a missing branch");
            }
        }

        //return the reached group
        return current.getGroup();

    }

    //build the canonical codes for the byte groups lengths
    public static Map<ByteGroup,String> buildCanonicalCodesFromLengths(Map<ByteGroup,Integer> lengths)
    {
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
    public static Map<ByteGroup,Integer> buildCodeLengths(HuffmanNode root)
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
