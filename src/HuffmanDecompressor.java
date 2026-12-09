import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;

public class HuffmanDecompressor {

    //decompress a .hc file back to the original file
    public static void decompress(Path input,Path output) throws IOException
    {
        //make sure that the output file is different from the input file to prevent overriding the compressed file
        if (Files.exists(output) && Files.isSameFile(input, output)) {
            throw new IOException("Input and output must be different files");
        }

        //open the input compressed file
        try(var source=new DataInputStream(new BufferedInputStream(Files.newInputStream(input))))
        {

            //read the original file length
            long originalFileLength=source.readLong();

            //read the group bytes size
            int n=source.readInt();

            //length can't be -va and n must be +ve
            if(originalFileLength<0 || n<=0)
                throw new IOException("Invalid Huffman Header");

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
}
