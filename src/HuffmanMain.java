import huffman.codec.HuffmanCompressor;
import huffman.codec.HuffmanDecompressor;
import huffman.codec.HuffmanCodec;
import huffman.codec.canonical.CanonicalHuffmanCodec;
import huffman.codec.hybrid.HybridHuffmanCodec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

public class HuffmanMain {
    private static final long MAX_HYBRID_GROUPS = 12000000L;
    private static final long MAX_HYBRID_INPUT_BYTES = 16L * 1024 * 1024;

    public static void main(String[] args) throws IOException {

        String ACADEMIC_ID="23010312";

        //the command will have args
        if(args.length==0)
        {
            //tell the user the usage of the commands
            System.err.println("Usage:");
            System.err.println("  java -jar huffman_<id>.jar c <absolute-input-path> <n>");
            System.err.println("  java -jar huffman_<id>.jar d <absolute-archive-path>");
            return;
        }

        //get the mode(c or d)
        String mode=args[0];

        switch (mode)
        {
            //compression
            case "c" ->{
                compressionMode(args,ACADEMIC_ID);
            }
            case "d"->{
                decompressionMode(args,ACADEMIC_ID);
            }
            default-> {
                System.err.println("Invalid Mode");
                System.err.println("Usage:");
                System.err.println("  java -jar huffman_<id>.jar c <absolute-input-path> <n>");
                System.err.println("  java -jar huffman_<id>.jar d <absolute-archive-path>");
                return;
            }
        }
    }

    private static void compressionMode(String[] args,String academicId) throws IOException {
        //the compression command has 3 args:1-c 2-input file path 3-group size
        if(args.length!=3) {
            System.err.println("The compression mode needs just 2 extra arguments");
            System.err.println("Usage:");
            System.err.println("  java -jar huffman_<id>.jar c <absolute-input-path> <n>");
            return;
        }

        //get the path of input file
        Path inputFile=Path.of(args[1]);

        //get the group size
        int n;

        //check that n is integer
        try {
            n = Integer.parseInt(args[2]);
        }catch (NumberFormatException e)
        {
            System.err.println("Group size must be an integer");
            return;
        }

        //n must be +ve
        if(n<=0) {
            System.err.println("Group sized must be positive");
            return;
        }

        //build the output path
        String outputName = academicId + "." + n + "." + inputFile.getFileName() + ".hc";
        Path outputFile = inputFile.resolveSibling(outputName);

        //record the start of compression
        long start=System.nanoTime();

        //compress the file
        HuffmanCodec codec = chooseCodec(inputFile, n);
        HuffmanCompressor.compressSelected(inputFile, outputFile, n, codec);

        //record the elapsed time
        double elapsedMs=(System.nanoTime()-start)/1000000.0;

        //print the compression time
        System.out.printf("Compression time: %.2f ms%n", elapsedMs);

        //get tje input file size
        long originalFileSize=Files.size(inputFile);

        //size = 0 means no compression
        if(originalFileSize==0) {
            System.out.println("Compression ratio: N/A (empty input)");
        } else {

            //get the compression ratio
            double compressionRatio = Files.size(outputFile) / (double) Files.size(inputFile);
            System.out.printf("Compression ratio: %.2f%%%n " , compressionRatio*100);
        }
    }

    private static void decompressionMode(String[] args,String academicId) throws IOException {
        //the decompression command has 2 args:1-d 2-input file path
        if(args.length!=2) {
            System.err.println("The decompression mode needs just 1 extra arguments");
            System.err.println("Usage:");
            System.err.println("  java -jar huffman_<id>.jar d <absolute-archive-path>");
            return;
        }

        //get the path of input file
        Path inputFile=Path.of(args[1]);

        //get the file name
        String archiveName = inputFile.getFileName().toString();

        //check that the file name ends with .hc
        if (!archiveName.endsWith(".hc")) {
            System.err.println("Expected a .hc file");
            return;
        }

        //remove the last 3 characters (.hc)
        String originalName = archiveName.substring(0, archiveName.length() - 3);

        //remove the start of the name,the academic id,a dot,positive group size,another dot
        originalName = originalName.replaceFirst("^" + Pattern.quote(academicId) + "\\.[1-9][0-9]*\\.", "");

        //build the output file in the same directory as the archive
        Path outputFile = inputFile.resolveSibling("extracted." + originalName);

        //record the start of compression
        long start=System.nanoTime();

        //compress the file
        HuffmanDecompressor.decompressSelected(inputFile,outputFile);

        //record the elapsed time
        double elapsedMs=(System.nanoTime()-start)/1000000.0;

        //print the compression time
        System.out.printf("Decompression time: %.2f ms%n", elapsedMs);
    }

    //choose the coded according to the number of groups
    private static HuffmanCodec chooseCodec(Path input, int n) throws IOException {

        //get the size of the file
        long bytes = Files.size(input);

        //calculate the number of groups
        long groups = bytes / n + (bytes % n == 0 ? 0 : 1);

        //if group numbers below the cutoff then use the hybrid codec
        if (bytes<=MAX_HYBRID_INPUT_BYTES && groups <= MAX_HYBRID_GROUPS) {
            return new HybridHuffmanCodec();
        }

        //group numbers up the cutoff then use the canonical codec
        return new CanonicalHuffmanCodec();
    }


}
