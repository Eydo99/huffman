package huffman.model;

import java.util.Arrays;

//lets the frequency map recognize the same sequence of bytes each time it appears in the file.
public class ByteGroup {

    private final byte[] bytes;

    public ByteGroup(byte[] buffer,int count)
    {
        this.bytes= Arrays.copyOf(buffer,count);
    }

    public ByteGroup(byte[] buffer, int offset, int count) {
        this.bytes = Arrays.copyOfRange(buffer, offset, offset + count);
    }


    //return true when both groups contain the same bytes in the same order and false otherwise.
    @Override
    public  boolean equals(Object other)
    {
        //check that the other is instance from the byte group
        if(!(other instanceof ByteGroup))
            return false;

        return Arrays.equals(this.bytes,((ByteGroup) other).bytes);
    }

    //groups with equal contents get the same hash code.
    @Override
    public int hashCode()
    {
        return Arrays.hashCode(this.bytes);
    }

    //return copy of bytes inside the array
    public byte[] getBytes() {
        return Arrays.copyOf(this.bytes,bytes.length);
    }


    //check the length of the byte group without needing to copy it
    public int length() {
        return bytes.length;
    }


    //Copies the group’s bytes into an existing array
    public void copyTo(byte[] destination, int offset) {

        //append the group to the reusable output buffer
        System.arraycopy(bytes, 0, destination, offset, bytes.length);
    }

    //Write the stored bytes directly to an output stream.
    //Handle a single group that is larger than the output buffer.
    public void writeTo(java.io.OutputStream destination) throws java.io.IOException {
        destination.write(bytes);
    }

}
