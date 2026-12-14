package huffman.codec.hybrid;

import huffman.model.ByteGroup;

import java.util.List;

public record InputGroups(long originalFileLength, List<ByteGroup> groups) {}
