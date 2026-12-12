package huffman.model;

public final class DecodeNode {
    private DecodeNode left;
    private DecodeNode right;
    private ByteGroup group;

    public DecodeNode getLeft() {
        return left;
    }

    public DecodeNode getRight() {
        return right;
    }

    public ByteGroup getGroup() {
        return group;
    }

    public void setLeft(DecodeNode left) {
        this.left = left;
    }

    public void setRight(DecodeNode right) {
        this.right = right;
    }

    public void setGroup(ByteGroup group) {
        this.group = group;
    }
}
