package huffman.codec.tree;

import huffman.codec.HuffmanCodec;
import huffman.codec.HuffmanCompressor;
import huffman.codec.HuffmanDecompressor;
import huffman.model.ByteGroup;
import huffman.model.CompressionPreparation;
import huffman.model.DecompressionHeader;
import huffman.model.HuffmanNode;

import huffman.bits.BitInputStream;
import huffman.bits.BitOutputStream;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class TreeHuffmanCodec implements HuffmanCodec {

    //take the input file and the groups length and write the compressed file in the output path using normal Huffman
    @Override
    public void compress(Path input,Path output,int n) throws IOException
    {
        //do the checks,build the frequency map,prefix code tree and return the record
        CompressionPreparation preparation = HuffmanCompressor.prepareCompression(input, output, n);
        long originalLength = preparation.originalLength();
        HuffmanNode root = preparation.root();

        //open the destination using Files and wrap it with bufferedOutputStream for efficiency and DataOutputStream
        //for WriteLong and WriteInt
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output))))
        {
            HuffmanCompressor.writeHeader(out, originalLength, n);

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
            HuffmanCompressor.writePayload(input,n,prefixCodes,bits);

            //add zero padding at the very end if needed.
            bits.finish();
        }
    }

    //decompress a .hc file back to the original file
    @Override
    public void decompress(Path input,Path output) throws IOException
    {

        try(var source=HuffmanDecompressor.openCompressedInput(input,output))
        {
            //get the original file length and group size
            DecompressionHeader header = HuffmanDecompressor.readHeader(source);
            long originalFileLength = header.originalFileLength();
            int n = header.groupSize();

            //write an empty file if the input is empty
            if(originalFileLength == 0)
            {
                Files.write(output, new byte[0]);
                return;
            }

            //pass the input stream to the bit input stream to read in level of bits
            BitInputStream bits=new BitInputStream(source);

            //read the bit-packed tree return its root
            HuffmanNode root=HuffmanTreeIO.readTree(bits,n,(int)(originalFileLength%n));

            //check if tree is only a single leaf
            boolean singleLeaf = root.getLeft() == null && root.getRight() == null;

            //open the output file which we are going to write in it
            try(var destination=new BufferedOutputStream(Files.newOutputStream(output))) {

                //track the bytes written till now
                long bytesWritten=0;

                //write as long as we don't exceed the original file length
                while(bytesWritten < originalFileLength) {

                    //start at the root
                    HuffmanNode current = root;

                    //a single leaf tree must have its moveBit 0
                    if(singleLeaf)
                    {
                        int moveBit=bits.readBit();

                        switch (moveBit) {
                            case 1 -> throw new IOException();
                            case -1 -> throw new EOFException();
                        }
                    }

                    //traverse the tree as long as we don't reach the leaf
                    while (current.getLeft() != null && current.getRight() != null) {

                        //read the moveBit
                        int moveBit = bits.readBit();

                        switch (moveBit) {

                            //traverse left
                            case 0 -> current = current.getLeft();

                            //traverse right
                            case 1 -> current = current.getRight();

                            //the file ended while traversing
                            case -1 -> throw new EOFException();
                        }
                    }

                    //read the group bytes inside the leaf
                    byte[] readBytes = current.getGroup().getBytes();

                    //check that the remaining length can take the current bytes
                    if(readBytes.length>originalFileLength-bytesWritten)
                        throw new IOException();

                    //write the group bytes into the output file
                    destination.write(readBytes);

                    //add the current group bytes to the written bytes
                    bytesWritten+=readBytes.length;
                }
            }
        }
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
}
