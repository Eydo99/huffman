package huffman.codec.hybrid;

import huffman.bits.BitInputStream;
import huffman.bits.BitOutputStream;
import huffman.model.ByteGroup;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

public class DictionaryTokenIO {

    //method that writes the flag stream for a list of tokens
    static byte[] writeFlags(List<GroupDictionary.Token> tokens) throws IOException {

        //Create a ByteArrayOutputStream to collect the bytes in memory.
        ByteArrayOutputStream outputStream=new ByteArrayOutputStream();

        //pass the output stream to the custom bitOutputStream to allow writing single bits
        BitOutputStream bits=new BitOutputStream(outputStream);

        //Loop through the tokens and Each token contributes one bit
        for(GroupDictionary.Token token:tokens)
        {

            //Write 0 for a Literal
            if(token instanceof GroupDictionary.Literal)
                bits.writeBit(0);

            //write 1 for a Match
            else if(token instanceof GroupDictionary.Match)
                bits.writeBit(1);
            else
                throw new IOException("Unknown token type");
        }

        //write any remaining uncompleted byte
        bits.finish();

        //return the byte array
        return outputStream.toByteArray();
    }

    //method that write the literals stream for a list of tokens
    static byte[] writeLiterals(List<GroupDictionary.Token> tokens) throws IOException {

        //Create a ByteArrayOutputStream to collect the bytes in memory.
        ByteArrayOutputStream outputStream=new ByteArrayOutputStream();

        //Loop through the tokens and Append the raw bytes of each literal in token order
        for(GroupDictionary.Token token:tokens)
        {

            //if token is a literal,write its raw group bytes into the output stream
            if(token instanceof GroupDictionary.Literal(huffman.model.ByteGroup group))
                outputStream.writeBytes(group.getBytes());

            //if token is a match,skip it
            else if(token instanceof GroupDictionary.Match)
                continue;
            else
                throw new IOException("Unknown token type");
        }

        //return the byte array
        return outputStream.toByteArray();
    }

    //method that write the lengths stream for the matches tokens in a list of tokens
    static byte[] writeLengths(List<GroupDictionary.Token> tokens) throws IOException {

        //Create a ByteArrayOutputStream to collect the bytes in memory.
        ByteArrayOutputStream outputStream=new ByteArrayOutputStream();

        //Loop through the tokens and Append Write each match length in token order
        for(GroupDictionary.Token token:tokens)
        {

            //if token is a literal,skip it
            if(token instanceof GroupDictionary.Literal)
                continue;

            //if token is a match,write the length inside that match(number of groups to copy)
            else if(token instanceof GroupDictionary.Match match)
                //make sure that length can be written in exactly one byte
                if(match.length()>=1 && match.length()<=255)
                    outputStream.write(match.length());
                else
                    throw new IOException("length to copy must be between 1 and 255");
            else
                throw new IOException("Unknown token type");
        }

        //return the byte array
        return outputStream.toByteArray();
    }

    //method that write the distance stream for the matches tokens in a list of tokens
    static byte[] writeDistances(List<GroupDictionary.Token> tokens) throws IOException {
        //create ByteArrayOutputStream to collect the bytes in memory.
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        //Create a DataOutputStream to allow writing shorts(2 bytes)
        DataOutputStream outputStream = new DataOutputStream(buffer);

        //Loop through the tokens and Append Write each match distance in token order
        for(GroupDictionary.Token token:tokens)
        {

            //if token is a literal,skip it
            if(token instanceof GroupDictionary.Literal)
                continue;

            //if token is a match,write the distance inside that match(how far back to go)
            else if(token instanceof GroupDictionary.Match(int distance, int length))
                //make sure that distance can be written in exactly two bytes
                if(distance >=1 && distance <=65535)
                    outputStream.writeShort(distance);
                else
                    throw new IOException("distance to go back must be between 1 and 65535");
            else
                throw new IOException("Unknown token type");
        }

        return buffer.toByteArray();
    }

    //method that takes the flag stream and decode it back to original flags
    static boolean[] readFlags(byte[] flagBytes, int tokenCount) throws IOException
    {
        //reject a negative token count
        if(tokenCount<0)
            throw new IllegalArgumentException("token counts can't be -ve");

        //buffer holds enough bits before allocating the boolean array.
        if (tokenCount > 8L * flagBytes.length) {
            throw new EOFException("Flag stream ended before all tokens could be read");
        }

        //Wrap flagBytes in a ByteArrayInputStream to allow reading the byte array in bytes
        ByteArrayInputStream inputStream =new ByteArrayInputStream(flagBytes);

        //pass that stream to BitInputStream to allow reading in bits.
        BitInputStream bits=new BitInputStream(inputStream);

        //output array to store the decoded bits
        boolean[] flags=new boolean[tokenCount];

        //Read exactly tokenCount bits.
        for(int i=0;i<tokenCount;i++)
        {
            //read the current bit
            int bit=bits.readBit();

            switch (bit){

                //Store false for a literal (0)
                case 0->flags[i]=false;
                //store true for a match (1)
                case 1-> flags[i]=true;

                //file ended suddenly
                case -1->throw new EOFException();
            }
        }

        //return the decoded flags
        return flags;
    }

    //method that takes all 4 streams,tokens count,group size,original file length
    static List<GroupDictionary.Token> readTokens(byte[] flagBytes,byte[] literalBytes,byte[] lengthBytes,
                                                  byte[] distanceBytes,int tokenCount, int n, long originalLength) throws IOException {

        if(n<=0 || originalLength<0)
            throw new IllegalArgumentException("n must be +ve or the file size can't be negative");

        //Wrap lengthBytes and distanceBytes and literalBytes in separate DataInputStreams each backed by its own ByteArrayInputStream.
        DataInputStream lengthInput=new DataInputStream(new ByteArrayInputStream(lengthBytes));
        DataInputStream distanceInput=new DataInputStream(new ByteArrayInputStream(distanceBytes));
        DataInputStream literalInput=new DataInputStream(new ByteArrayInputStream(literalBytes));

        //decode the flagBytes array to flags
        boolean[] flags=readFlags(flagBytes,tokenCount);

        //output list to store the decoded tokens
        ArrayList<GroupDictionary.Token> tokens=new ArrayList<>();

        //track how many original bytes the tokens would reconstruct
        long bytesDecoded = 0;

        for(boolean flag:flags)
        {
            //the remaining bytes that could be added to the file
            long remainingBytes = originalLength - bytesDecoded;

            //flag is true,then it's a match token
            if(flag)
            {
                //create a match token using the length and distance streams
                GroupDictionary.Match match = readMatch(lengthInput, distanceInput, n, bytesDecoded, remainingBytes);

                //add the match bytes to the decoded bytes
                bytesDecoded += (long) match.length() * n;

                //add a match token to the tokens list
                tokens.add(match);
            }
            //flag is false,it's a literal token
            else
            {
                //get the group length it doesn't have to be n
                int groupLength=(int) Math.min(n,remainingBytes);

                //Add a Literal containing those bytes
                tokens.add(readLiteral(literalInput, groupLength));

                //add the decoded liter bytes to bytesDecoded
                bytesDecoded+=groupLength;
            }
        }

        //check the final byte count is equal to the original file length
        if (bytesDecoded != originalLength) {
            throw new IOException("Decoded byte count does not match the original file length");
        }

        return tokens;
    }

    //method that takes the input stream for length and distance ,check them and then create a match token
    private static GroupDictionary.Match readMatch(DataInputStream lengthInput, DataInputStream distanceInput,
                                                   int n, long bytesDecoded, long remainingBytes) throws IOException {
        //read the length and distance
        int length=lengthInput.readUnsignedByte();
        int distance=distanceInput.readUnsignedShort();

        //check that both aren't zero
        if(length==0||distance==0)
            throw new IOException("distance and length must be +ve");

        //make sure the match can copy from groups already reconstructed
        if (distance > bytesDecoded / n || length > distance) {
            throw new IOException("Invalid dictionary match");
        }

        //bytes that match will add
        long matchBytes = (long) length * n;

        //Check that this many bytes fit
        if (matchBytes > remainingBytes) {
            throw new IOException("Match exceeds the original file length");
        }

        return new GroupDictionary.Match(distance,length);
    }

    //method that takes the input stream for literal ,read the bytes and return a literal token
    private static GroupDictionary.Literal readLiteral(DataInputStream literalInput, int groupLength)
            throws IOException {
        //Reject a length of zero or less
        if(groupLength<=0)
            throw new IOException("group size must be positive");


        byte[] groupBytes=new byte[groupLength];

        //read exactly groupLength bytes and put it in the griup bytes array
        literalInput.readFully(groupBytes);

        return new GroupDictionary.Literal(new ByteGroup(groupBytes,groupBytes.length));
    }

}
