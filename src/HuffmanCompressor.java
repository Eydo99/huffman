import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class HuffmanCompressor {

    public static Map<ByteGroup,Long> countFrequencies(Path path,int n) throws IOException
    {
        if(n<=0) throw new IllegalArgumentException("Group size must be positive");

        //create the dictionary that will store the frequencies for each group
        HashMap<ByteGroup,Long> groupsFrequency=new HashMap<>();

        //create the buffer that will store the stream
        byte[] buffer=new byte[n];

        try(var input=new BufferedInputStream(Files.newInputStream(path))) {
            int count;

            //continue until the file is completely read
            while ((count=input.readNBytes(buffer,0,buffer.length))>0)
            {
                //copy the buffer contents into a new byteGroup object
                ByteGroup currentByteGroup=new ByteGroup(buffer,count);

                //add the group to the dict
                groupsFrequency.merge(currentByteGroup,1L,Long::sum);
            }
        }
        return groupsFrequency;
    }
}
