package huffman.bits;

import java.io.IOException;
import java.io.OutputStream;

public class BitOutputStream {


    //destination for the packed bytes
    private final OutputStream stream;

    //hold the current bits collected so far
    private int currentByte;

    //count how many bits in the current byte
    private int bitCount;

    public BitOutputStream(OutputStream stream)
    {
        this.stream=stream;
    }

    //write a byte(8 bits) when completed into destination given by the stream in constructor
    public void writeBit(int bit) throws IOException
    {
        //write the given bit into current byte
        this.currentByte=(this.currentByte<<1) | bit;

        //increment the no of bits inside the current byte
        bitCount++;

        //if a full byte is complete
        if(bitCount==8)
        {
            //write the byte to the output
            stream.write(this.currentByte);

            //reset the byte and the counter
            this.currentByte=0;
            bitCount=0;
        }
    }

    //write the remaining bits in current byte after finishing the whole file
    public void finish() throws IOException
    {

        //if no bits remaining then do nothing
        if (bitCount==0) return;

        //shift the remaining bits by the offset so we have trailing zeros at right
        this.currentByte=(this.currentByte << (8-bitCount));

        //write the current byte into its destination
        stream.write(this.currentByte);

        //reset everything
        this.currentByte=0;
        this.bitCount=0;
    }

    //write a whole byte into the output stream
    public void writeByte(int value) throws IOException {

        for(int position=7;position>=0;position--)
        {
            //read each bit of the value in the correct order
            int currentBit=(value >>> position) & 1;

            //write that bit
            writeBit(currentBit);
        }
    }
}
