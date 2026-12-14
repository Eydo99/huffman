package huffman.codec;

final class SelectedArchiveFormat {
    static final int ARCHIVE_MAGIC =0xC8434601;
    static final int TREE_CODEC_ID=0;
    static final int CANONICAL_CODEC_ID=1;
    static final int HYBRID_CODEC_ID=2;
    private SelectedArchiveFormat() {}
}
