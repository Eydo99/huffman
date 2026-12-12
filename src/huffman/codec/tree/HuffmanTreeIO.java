package huffman.codec.tree;

import huffman.model.ByteGroup;
import huffman.model.HuffmanNode;

import huffman.bits.BitInputStream;
import huffman.bits.BitOutputStream;

import java.io.*;

public final class HuffmanTreeIO {

    //write the node and its subtree into the compressed file using tiny markers
    static void writeTree(HuffmanNode node,BitOutputStream bits,int n,boolean hasShorterGroup) throws IOException {

        //leaf node
        if(node.getRight()==null && node.getLeft()==null)
        {
            //write its marker
            bits.writeBit(1);

            //get the stored bytes inside this leaf node
            byte[] groupBytes=node.getGroup().getBytes();

            //if the file has shorter groups then we add another marker
            if(hasShorterGroup)
                bits.writeBit(groupBytes.length==n? 0:1);

            //write the bytes into the file
            for(byte value:groupBytes)
                bits.writeByte(value);

            return;
        }

        //parent node
        //write its marker
        bits.writeBit(0);

        //recurse on left subtree
        writeTree(node.getLeft(),bits,n,hasShorterGroup);

        //recurse on right subtree
        writeTree(node.getRight(),bits,n,hasShorterGroup);
    }

    //read the tree in the same order as it was written and return the tree's shape and original bytegroup at each leaf
    public static HuffmanNode readTree(BitInputStream bits,int n,int shortLength) throws IOException
    {

        //read the node marker
        int bit=bits.readBit();

        //another node was still expected, but it returned -1 which means file is finished
        if(bit==-1)
            throw new EOFException();

        //parent node
        if(bit==0)
        {
            //read the left subtree
            HuffmanNode left = readTree(bits,n,shortLength);

            //read the right subtree
            HuffmanNode right = readTree(bits,n,shortLength);

            //create the parent node with left and right subtrees as its chidren
            return new  HuffmanNode(null,0L,left,right);
        }

        //leaf node
        //get the number of bytes in group to be read
        int groupLength =n;

        //this means that the group is not full
        if(shortLength>0)
        {
            //read the size flag
            int sizeBit=bits.readBit();

            //byte was expected but the file ended
            if(sizeBit==-1)
                throw new EOFException();

            //flag of 1 means use short length
            //flag of 0 means use the full group length
            if(sizeBit==1)
                groupLength=shortLength;
        }

        //allocate the byte array to save the bytes that form the group
        byte[] groupBytes=new byte[groupLength];

        //fill the byte array with the bytes
        for(int i=0;i<groupLength;i++)
        {
            groupBytes[i]=(byte) bits.readByte();
        }

        //create the byte group from those bytes
        ByteGroup group=new ByteGroup(groupBytes,groupLength);

        //create a leaf that stores the group bytes
        return new HuffmanNode(group,0L,null,null);

    }
}
