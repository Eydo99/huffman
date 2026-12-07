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
}
