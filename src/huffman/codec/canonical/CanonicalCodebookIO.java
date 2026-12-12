package huffman.codec.canonical;

import huffman.model.ByteGroup;

import huffman.bits.BitInputStream;
import huffman.bits.BitOutputStream;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.math.BigInteger;
import java.util.*;

public class CanonicalCodebookIO {

    //write the codebook into the output file in a packed compacted form
    public static void writeCompactCodeBook(Map<ByteGroup,Integer> lengths,int n,DataOutputStream out) throws IOException {
        if (n <= 0)
            throw new IOException("Group size must be positive");

        //Put groups with exactly n bytes in a list.
        List<Map.Entry<ByteGroup, Integer>> fullEntries = new ArrayList<>();

        //Put groups less than n bytes in a list.
        List<Map.Entry<ByteGroup,Integer>> shortEntries=new ArrayList<>();

        //loop over all entries
        for(Map.Entry<ByteGroup,Integer> entry:lengths.entrySet())
        {
            if (entry.getValue() == null || entry.getValue() <= 0)
                throw new IOException("Code length must be positive");

            //get the no of bytes for the group
            int groupLength = entry.getKey().getBytes().length;

            if (groupLength == n) {
                fullEntries.add(entry);
            } else if (groupLength > 0 && groupLength < n) {
                shortEntries.add(entry);
            } else {
                throw new IOException("Invalid codebook group length");
            }
        }

        //At most one short group can come from the end of the input.
        if(shortEntries.size()>1)
            throw new IOException("Codebook can contain at most one short group");


        //Sort fullGroups using the unsigned byte comparator you already wrote.
        fullEntries.sort(Comparator.comparing(entry -> entry.getKey().getBytes(), Arrays::compareUnsigned));


        //Write the entry count
        out.writeInt(lengths.size());

        int width = maxBitWidth(lengths);

        //write the max bit width
        out.writeByte(width);

        //write the difference in bytes of groups
        writeFullGroupDifferences(fullEntries, out);

        //Write the short group’s raw bytes
        if (!shortEntries.isEmpty()) {

            //we don't need to write its byte count because the reader will get it from originalFileLength % n.
            byte[] shortBytes = shortEntries.getFirst().getKey().getBytes();
            out.write(shortBytes);
        }

        //write the code lengths of byte groups into the output file
        writeCompactLengths(fullEntries, shortEntries, width, out);
    }

    public static Map<ByteGroup,Integer> readCompactCodeBook(DataInputStream in, int n,int shortLength) throws IOException
    {
        if (shortLength < 0 || shortLength >= n)
            throw new IOException("Invalid group size or short group length");

        //Read the entry count.Reject a negative count.
        int entryCount=in.readInt();
        if (entryCount < 0)
            throw new IOException("Invalid codebook entry count");

        //read the max bit width
        int maxBitWidth=in.readUnsignedByte();
        if(entryCount==0 && maxBitWidth!=0)
            throw new IOException("max bit width must be 0 for empty codebook");

        if (entryCount > 0 && (maxBitWidth == 0 || maxBitWidth > 31))
            throw new IOException("Nonempty codebook width must be between 1 and 31");

        //Calculate the full-group count
        int fullGroupCount=entryCount-(shortLength>0?1:0);
        if (fullGroupCount < 0)
            throw new IOException("Codebook is missing the short group");


        //get the full groups with no of bytes = n
        List<ByteGroup> groups = readFullGroups(in, n, fullGroupCount);

        //if a short group exists
        if(shortLength>0)
        {
            //read exactly that many raw bytes
            byte[] shortByteGroup=new byte[shortLength];
            in.readFully(shortByteGroup);

            //append the short group to the list
            groups.add(new ByteGroup(shortByteGroup,shortLength));
        }

        //read the code lengths of the groups from the input file and return the dict
        return readCompactLengths(groups, maxBitWidth, in);
    }

    //helper that  write the difference between bytes of groups
    private static void writeFullGroupDifferences(List<Map.Entry<ByteGroup, Integer>> fullEntries, DataOutputStream out) throws IOException {
        //we start previous with 0 to write the reference that the other will add to
        BigInteger previous = BigInteger.ZERO;

        //write the full entries bytes first
        for (Map.Entry<ByteGroup, Integer> entry : fullEntries) {

            //Convert the group's bytes to an unsigned BigInteger.
            byte[] groupBytes=entry.getKey().getBytes();
            BigInteger current=new BigInteger(1,groupBytes);

            // Subtract previous and write the difference as a varint.
            writeUnsignedVarInt(current.subtract(previous),out);

            // Set previous to the current group's value.
            previous=current;
        }
    }

    //helper that write the code lengths of the byte groups into the output file
    private static void writeCompactLengths(List<Map.Entry<ByteGroup, Integer>> fullEntries,
            List<Map.Entry<ByteGroup, Integer>> shortEntries, int width, DataOutputStream out)
            throws IOException {
        //get an object from the bit output stream
        BitOutputStream bits = new BitOutputStream(out);


        //Write the packed lengths for fullEntries in their sorted order
        for (Map.Entry<ByteGroup, Integer> entry : fullEntries) {

            //write the code length for the groups packed together
            writePackedLength(bits, entry.getValue(), width);
        }

        //write the short group’s packed length if it exists
        if (!shortEntries.isEmpty()) {
            writePackedLength(bits,shortEntries.getFirst().getValue(),width);
        }

        //write any remaining uncompleted byte
        bits.finish();
    }

    //helper that read from input file the groups with size n
    private static List<ByteGroup> readFullGroups(DataInputStream in, int n, int fullGroupCount) throws IOException {
        //list to store the read byte groups
        List<ByteGroup> groups=new ArrayList<>();

        BigInteger previous = BigInteger.ZERO;


        //for each full group
        for(int i=0;i<fullGroupCount;i++)
        {
            //read a difference
            BigInteger difference=readUnsignedVarInt(in, (8L * n + 6) / 7);
            if (i > 0 && difference.signum() == 0)
                throw new IOException("Duplicate full group in codebook");

            //recover the current value
            BigInteger current=previous.add(difference);

            //make sure that the current bytes doesn't exceed the maximum allowed group size
            if (current.bitLength() > 8L * n) {
                throw new IOException("Codebook group does not fit in n bytes");
            }

            //BigInteger's byte array
            byte[] raw = current.toByteArray();

            //Java fills a new byte array with zeroes
            byte[] groupBytes = new byte[n];

            //how many bytes will be copied from raw to group bytes
            int copyLength = Math.min(raw.length, n);

            //copy the raw byte array into group bytes array
            System.arraycopy(raw, raw.length - copyLength, groupBytes, n - copyLength, copyLength);

            //save the reconstructed group
            groups.add(new ByteGroup(groupBytes, n));

            previous=current;
        }

        return groups;
    }

    //helper that read the code lengths of the byte groups from the input file
    private static Map<ByteGroup, Integer> readCompactLengths(List<ByteGroup> groups, int maxBitWidth, DataInputStream in) throws IOException {
        //the result map
        Map<ByteGroup,Integer> codeBook=new HashMap<>();

        //get an object from custom bit input stream
        BitInputStream bits=new BitInputStream(in);


        for(ByteGroup group:groups)
        {
            //read the written code length of the group
            int codeLength=readPackedLength(bits,maxBitWidth);
            if(codeLength<=0)
                throw new IOException("code lengths must be +ve");

            //add the group with its code length to the map
            codeBook.put(group,codeLength);
        }

        //return the dict
        return codeBook;
    }

    //write the packed codelengths into the output file
    public static void writePackedLength(BitOutputStream bits,int length,int width) throws IOException {

        //loop for each bit positon
        for(int position = width-1; position >=0; position--)
        {

            //get the bit stored at this position
            int bit=(length>>>position) & 1;

            //write that bit
            bits.writeBit(bit);
        }
    }

    //read the packed codelengths from the input file
    public static int readPackedLength(BitInputStream bits,int width) throws IOException {

        //var to hold the read bits till now
        int length=0;

        //the length is exactly width bits
        for(int i=1;i<=width;i++)
        {
            //read the current bit
            int readBit=bits.readBit();

            //file ended suddenly
            if(readBit==-1)
                throw new EOFException();

            //add that bit to the previous read bit in order
            length=(length << 1)|readBit;
        }

        return length;
    }

    //get the number of bits needed to represent max number in an array
    private static int maxBitWidth(Map<ByteGroup,Integer> lengths)
    {
        int maxLength=0;

        for(int length : lengths.values())
        {
            maxLength=Math.max(maxLength,length);
        }

        //how many bits are needed to store that length
        return Integer.SIZE-Integer.numberOfLeadingZeros(maxLength);
    }

    //write a nonnegative BigInteger using one byte for small differences and more bytes for larger ones.
    public static void writeUnsignedVarInt(BigInteger value,DataOutputStream out) throws IOException {

        if(value.signum()<0)
            throw new IllegalArgumentException();

        do {
            //Take the lowest seven bits
            int chunk = value.intValue() & 0x7F;

            //Shift value right by seven
            value = value.shiftRight(7);

            //If the remaining value is zero,write the seven bits as they are and finish.
            if (value.equals(BigInteger.ZERO))
                out.write(chunk);

            //write chunk | 0x80 and repeat
            //0x80 sets the top bit to signal that another byte follows.
            else
                out.write(chunk | 0x80);
        }while(value.signum()!=0);
    }


    //read a nonnegative BigInteger from input file
    public static BigInteger readUnsignedVarInt(DataInputStream in) throws IOException {
        return readUnsignedVarInt(in, Long.MAX_VALUE);
    }

    private static BigInteger readUnsignedVarInt(DataInputStream in, long maxBytes) throws IOException {
        //variable to hold read chunks
        BigInteger value=BigInteger.ZERO;
        int shift=0;

        for (long bytesRead = 0; bytesRead < maxBytes; bytesRead++) {
            //read the current byte
            int currentByte = in.readUnsignedByte();

            //extract current byte seven data bits.
            int chunk = currentByte & 0X7F;

            //Convert the chunk to big integer and shift it left
            BigInteger shiftedChunk = BigInteger.valueOf(chunk).shiftLeft(shift);

            //combine the shifted chunk with value
            value = value.or(shiftedChunk);

            //if first bit from left is 0 then we finished
            if ((currentByte & 0x80) == 0)
                return value;

            //add 7 to shift and read another byte.
            if (shift > Integer.MAX_VALUE - 7)
                throw new IOException("Variable-length integer is too large");
            shift += 7;
        }
        throw new IOException("Variable-length integer exceeds the group size");
    }
}



