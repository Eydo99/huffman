package huffman.bits;

import java.io.IOException;
import java.io.OutputStream;

public class BitOutputStream {


    //destination for the packed bytes
    private final OutputStream stream;

    //Batch completed bytes before writing them to the destination.(64kb)
    private final byte[] completedBytes=new byte[64*1024];
    private int completedCount;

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
            //buffer the completed byte
            writeCompletedByte(this.currentByte);

            //reset the byte and the counter
            this.currentByte=0;
            bitCount=0;
        }
    }

    //write up to 56 packed bits in order
    public void writeBits(long value, int length) throws IOException {

        //append the new code to the bits already in currentByte
        long pending=((long)currentByte<<length)|value;

        //check the number of bits inside pendingCount
        int pendingCount=bitCount+length;

        //if we have any complete bytes
        while (pendingCount>=8) {

            //buffer each completed byte
            pendingCount-=8;
            writeCompletedByte((int)(pending>>>pendingCount));
        }

        //keep any leftover  bits for the next call or finish()
        currentByte=(int) pending&((1<<pendingCount)-1);
        bitCount=pendingCount;
    }

    //takes a completed byte and adds it to a buffer that saves bytes and write it at one time
    private void writeCompletedByte(int value) throws IOException {

        //save the completed byte into the buffer
        completedBytes[completedCount++] = (byte) value;

        //if the buffer is full write it to the stream and flush it
        if (completedCount == completedBytes.length) {
            flushCompletedBytes();
        }
    }

    //write the buffer into the output stream and reset the buffer
    private void flushCompletedBytes() throws IOException {

        if (completedCount > 0) {

            //write the entire batch
            stream.write(completedBytes, 0, completedCount);

            //reset the counter
            completedCount = 0;
        }
    }

    //Pad any partial byte and write all remaining completed bytes.
    public void finish() throws IOException {
        if (bitCount!=0) {

            //if a partial byte exist pad it and add it to the buffer
            writeCompletedByte(currentByte<<(8-bitCount));

            //reset everything
            currentByte = 0;
            bitCount = 0;
        }

        //flush the remaining completed byte in the buffer even if there's no partial bytes
        flushCompletedBytes();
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
