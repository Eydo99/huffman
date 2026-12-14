package huffman.codec.canonical;

import huffman.codec.HuffmanCodec;
import huffman.codec.HuffmanCompressor;
import huffman.codec.HuffmanDecompressor;
import huffman.model.ByteGroup;
import huffman.model.CompressionPreparation;
import huffman.model.DecodeNode;
import huffman.model.DecompressionHeader;
import huffman.model.HuffmanNode;

import huffman.bits.BitInputStream;
import huffman.bits.BitOutputStream;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class CanonicalHuffmanCodec implements HuffmanCodec {

    //take the input file and the groups length and write the compressed file in the output path using canonical Huffman
    @Override
    public void compress(Path input,Path output, int n) throws IOException {


        //do the checks,build the frequency map,prefix code tree and return the record
        CompressionPreparation preparation = HuffmanCompressor.prepareCompression(input, output, n);
        long originalLength = preparation.originalLength();

        HuffmanNode root = preparation.root();

        //Get the lengths map
        Map<ByteGroup,Integer> byteGroupLengths=CanonicalHuffman.buildCodeLengths(root);

        //open the destination using Files and wrap it with bufferedOutputStream for efficiency and DataOutputStream
        //for WriteLong and WriteInt
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(output)))) {

            HuffmanCompressor.writeHeader(out, originalLength, n);

            //write the codebook
            CanonicalCodebookIO.writeCompactCodeBook(byteGroupLengths,n,out);


            //get the canonical prefix codes
            Map<ByteGroup, String> prefixCodes = CanonicalHuffman.buildCanonicalCodesFromLengths(byteGroupLengths);

            //get an object from the bit writer
            BitOutputStream bits = new BitOutputStream(out);

            //write the prefix code of each group in the correct order
            HuffmanCompressor.writePayload(input,n,prefixCodes,bits);

            //add zero padding at the very end if needed.
            bits.finish();
        }

    }

    //decompress a .hc file compressed using canonical codes back to the original file
    @Override
    public void decompress(Path input,Path output) throws IOException {

        try(var source=HuffmanDecompressor.openCompressedInput(input,output))
        {

            //get the original file length and the group size
            DecompressionHeader header = HuffmanDecompressor.readHeader(source);
            long originalFileLength = header.originalFileLength();
            int n = header.groupSize();

            //read the codebook from the input file
            Map<ByteGroup,Integer> codeBook=CanonicalCodebookIO.readCompactCodeBook(source,n,(int) (originalFileLength%n));

            //write an empty file if the input is empty
            if(originalFileLength == 0)
            {
                if(!codeBook.isEmpty())
                    throw new IOException("Empty input must have an empty codebook");

                Files.write(output, new byte[0]);
                return;
            }

            if(originalFileLength>0 && codeBook.isEmpty())
                throw new  IOException("codebook can't be empty while the file isn't");

            //recalculate the code strings from the lengths
            Map<ByteGroup,String> canonicalGroupCodes=CanonicalHuffman.buildCanonicalCodesFromLengths(codeBook);

            //rebuild the decoding tree using the code strings.
            DecodeNode root=CanonicalHuffman.buildDecodeTree(canonicalGroupCodes);

            //pass the input stream to the bit input stream to read in level of bits
            BitInputStream bits=new BitInputStream(source);

            //open the output file which we are going to write in it
            try(var destination=new BufferedOutputStream(Files.newOutputStream(output)))
            {
                //count decoded bytes including bytes still waiting in the output buffer.
                long bytesWritten=0;

                //the buffer where we are going to accumulate the bytes instead of writing them one by one
                byte[] outputBuffer=new byte[64*1024];

                //bytes inside the buffer
                int bufferedBytes=0;

                //continue till writing the whole file
                while (bytesWritten<originalFileLength) {

                    //get the current byte group
                    ByteGroup group=CanonicalHuffman.decodeGroup(root,bits);

                    //get the length of bytes inside it
                    int length=group.length();

                    //only the final group may be shorter than n.
                    if (length!=Math.min(n,originalFileLength-bytesWritten)) {
                        throw new IOException("Unexpected decoded group length");
                    }

                    //write the buffered bytes before adding a group that will not fit.
                    if (length>outputBuffer.length-bufferedBytes) {
                        destination.write(outputBuffer,0,bufferedBytes);
                        bufferedBytes=0;
                    }

                    //write oversized groups directly
                    if (length>outputBuffer.length) {
                        group.writeTo(destination);
                    }
                    //Append the rest to the reusable buffer.
                    else {
                        group.copyTo(outputBuffer,bufferedBytes);
                        bufferedBytes+=length;
                    }
                    bytesWritten+=length;
                }

                //write any decoded bytes that are still buffered at the end.
                destination.write(outputBuffer, 0, bufferedBytes);

            }

        }
    }
}
