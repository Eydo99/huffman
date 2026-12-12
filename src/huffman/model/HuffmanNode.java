package huffman.model;

public class HuffmanNode {
    private final ByteGroup group;
    private final long frequency;
    private final HuffmanNode left;
    private final HuffmanNode right;

    public HuffmanNode(ByteGroup group,long frequency,HuffmanNode left,HuffmanNode right)
    {
        this.group=group;
        this.frequency=frequency;
        this.left=left;
        this.right=right;
    }

    public ByteGroup getGroup() {
        return group;
    }

    public long getFrequency() {
        return frequency;
    }

    public HuffmanNode getLeft() {
        return left;
    }

    public HuffmanNode getRight() {
        return right;
    }
}
