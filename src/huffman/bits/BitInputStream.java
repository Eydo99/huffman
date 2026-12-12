package huffman.bits;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

public class BitInputStream {

    //source of packed bytes
    private final InputStream stream;

    //hold the current byte read from input stream
    private int currentByte;

    //tell you how far to shift the next bit to the right.
    private int bitsRemaining;


    public BitInputStream(InputStream stream) {
        this.stream = stream;
    }

    //read a byte (8 bits) from a destination input given by the stream in constructor
    public int readBit() throws IOException
    {
        //if the current byte is fully read
        if (bitsRemaining==0)
        {

            //read the next byte and if stream ends return -1
            if((this.currentByte=stream.read())==-1)
                return -1;

            //reset the bits remaining if the file still has bytes
            this.bitsRemaining=8;
        }

        bitsRemaining--;

        //shift the desired bit into the rightmost position and & 1 keeps only that bit.
        return (this.currentByte>>bitsRemaining) & 1;
    }

    //read a whole byte from the input stream
    public int readByte() throws IOException
    {
        //variable to store the bits being read
        int value=0;

        for(int i=0;i<8;i++)
        {
            //read the byte bit by bit
            int bit=readBit();

            //it couldn't read a whole byte
            if(bit ==-1)
                throw new EOFException();

            //collect that bit with previous ones
            value=(value<<1)|bit;
        }

        //return the whole byte
        return value;
    }
}
