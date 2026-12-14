# Assignment 2 — Huffman Compression

A Java command-line tool for lossless file compression with configurable byte groups. The project includes tree Huffman, canonical Huffman, and a dictionary–Huffman hybrid, along with the benchmark report and both assignment JARs.

**Course:** CSE321 — Analysis and Design of Algorithms  
**Author:** Eyad Amr Asaad Abdo Saeed · **Academic ID:** 23010312  
**Build:** Java 21 target, Java standard library

## Contents

- [Run the program](#run-the-program)
- [Repository layout](#repository-layout)
- [How compression and decompression work](#how-compression-and-decompression-work)
- [The three codecs](#the-three-codecs)
- [Performance optimizations](#performance-optimizations)
- [Benchmark results](#benchmark-results)
- [Build and test](#build-and-test)
- [Submission files](#submission-files)

## Run the program

Use Java 21 or newer. Run these commands from the repository root, substituting the absolute path of your input file.

```bash
java -jar submissions/huffman_23010312.jar c /absolute/path/abc.exe 2
java -jar submissions/huffman_23010312.jar d /absolute/path/23010312.2.abc.exe.hc
```

| Command | Output beside its input | Console output |
|---|---|---|
| `c <input> <n>` | `23010312.<n>.<filename>.hc` | Compression ratio and elapsed time |
| `d <archive>` | `extracted.<archive-name-without-.hc>` | Decompression time |

Here, `n` is the number of bytes in an input group. It must be a positive integer. If the input ends partway through a group, the last group keeps its actual length. For example, at `n = 2`, `ABABA` splits into `AB | AB | A`. The archive stores the group size and the information needed to decode the file independently.

## Repository layout

```text
.
├── README.md
├── assignment2-report.tex
├── .github/workflows/check.yml
├── submissions/
│   ├── activity_23010312.jar
│   └── huffman_23010312.jar
├── src/
│   ├── HuffmanMain.java
│   └── huffman/
│       ├── bits/                Bit input, bit packing, and output buffering
│       ├── codec/
│       │   ├── tree/            Serialized-tree Huffman
│       │   ├── canonical/       Canonical codes and compact codebook I/O
│       │   └── hybrid/          Dictionary matching, token streams, and codec
│       └── model/               Byte groups, tree nodes, and shared records
└── test/                       Standalone Java test suites
```

The weighted activity selection solution is delivered here as a runnable JAR with its sources embedded. The Huffman sources are also available directly in `src/`.

## How compression and decompression work

```mermaid
flowchart LR
    Input["Input file and n"] --> CLI["HuffmanMain"]
    CLI --> Select["chooseCodec"]
    Select -->|"Within hybrid limits"| H["Dictionary and Huffman hybrid"]
    Select -->|"Above either limit"| C["Canonical Huffman"]
    H --> Archive[".hc archive"]
    C --> Archive
    Archive --> Read["Read format marker and codec ID"]
    Read --> Decode["Dispatch to the stored codec"]
    Decode --> Output["Recovered file"]
```

1. **Compression.** `HuffmanMain` parses the command and chooses a codec. `HuffmanCompressor.compressSelected` runs that codec, then writes a format marker and codec ID ahead of the compressed payload.
2. **Decompression.** `HuffmanDecompressor.decompressSelected` reads the marker and ID and passes the payload to the matching decoder. The command line derives the output name from the archive filename.
3. **Codec selection.** The CLI chooses hybrid when the input is at most **16 MiB** and has at most **12 million groups**. The hybrid keeps the input groups and tokens in memory. Canonical Huffman processes larger inputs in passes while keeping statistics for distinct groups.

### Outer archive header

| Field | Encoding | Purpose |
|---|---|---|
| Format marker | 4-byte integer, `0xC8434601` | Identifies the archive format |
| Codec ID | 1 byte | `0` for tree, `1` for canonical, `2` for hybrid |
| Inner payload | Remaining bytes | Codec-specific header, decoding data, and compressed contents |

The CLI selects canonical or hybrid when compressing a file. Tree Huffman is available as a standalone codec in the Java source and can also encode the hybrid streams.

## The three codecs

### Tree Huffman

`HuffmanCompressor.prepareCompression` counts group frequencies and uses a minimum-priority queue to merge the two least frequent nodes until one tree remains. A left edge represents a zero and a right edge represents a one. The second pass reads the input in order and writes each group's code.

The codec serializes the tree in preorder with a marker for each internal node or leaf. Leaves carry their group bytes. The decoder restores the tree and follows bits to recover each group. The original byte length tells it when to stop, including when the final payload byte contains padding.

### Canonical Huffman

Canonical Huffman uses the same frequency and tree-building steps. The tree supplies code lengths, and the codec assigns canonical codes ordered first by length and then by unsigned group bytes. For example, lengths `1, 2, 2` map to codes `0, 10, 11` in that order.

The codebook stores the differences between sorted full-size group values as variable-length integers. It saves any short group separately and packs the code lengths using a common bit width. The decoder rebuilds the codes from those lengths, constructs a decoding tree, and writes the recovered groups.

### Dictionary and Huffman hybrid

The dictionary matcher looks for earlier sequences of groups within a **32 KiB window**. It uses a prefix hash to find candidates, checks their actual contents, and considers at most **64 candidates** at each position. A literal carries one original group. A match carries a distance and a length, both measured in groups.

For example, the input `AB | CD | AB | CD | E` can become two literals, a match of distance 2 and length 2, and a final short literal. The hybrid separates the tokens into four streams.

| Stream | Contents | Huffman group size |
|---|---|---:|
| Flags | One packed bit per token | 1 |
| Literals | Original group bytes | Input `n` |
| Lengths | One byte per match length | 1 |
| Distances | Two bytes per match distance | 2 |

The hybrid tries both Huffman codecs for each stream and keeps the smaller result. During decompression, it decodes the streams, uses the flag bits to rebuild the token order, and copies matched groups from earlier in the recovered output.

## Performance optimizations

| Where | Change |
|---|---|
| Frequency counting at `n = 1–3` | Pack full groups into integer indexes and increment primitive array counters. Count the short final group separately. |
| Reading input | Read roughly 64 KiB at a time in group-aligned blocks for frequency counting and the small-group payload path. The general frequency counter uses offset-aware `ByteGroup` keys. |
| Payload lookup at `n = 1–3` | Index a code table directly. Prepack supported codewords as a numeric value and bit length so leading zeros are preserved. |
| Bit output | Collect completed bytes in a 64 KiB buffer. Write chunks and flush any remainder at the end, including byte-aligned endings. |
| Canonical decoding | Copy recovered groups into a reusable output buffer. Write an oversized group directly after flushing smaller buffered groups. |
| Hybrid match search | Cache prefix hashes at `n = 1` and `2`. Use one flag-stream group size to avoid repeating the search across several sizes. |

These changes preserve the archive format. The decoder still reconstructs the codebook or tree and walks it to recover each symbol.

## Benchmark results

The [analysis report](assignment2-report.tex) contains all results for `n = 1–10`, including compression, decompression, total time, and comparisons with 7-Zip. The final measurements used **OpenJDK 25.0.2** with default heap settings. Both input files recovered byte for byte at every reported group size.

| Input | Setting | Archive bytes | Ratio | Compress | Decompress | Total |
|---|---|---:|---:|---:|---:|---:|
| Assigned lecture PDF (726,100 bytes) | Hybrid, `n = 1` | 533,412 | **73.46%** | 0.336 s | 0.146 s | 0.482 s |
| Extracted `gbbct10_old.seq` (496,612,972 bytes) | Canonical, `n = 2` | 208,465,213 | 41.98% | 2.385 s | 5.350 s | **7.735 s** |
| Extracted `gbbct10_old.seq` | Canonical, `n = 5` | 169,855,186 | **34.20%** | 25.113 s | 17.949 s | 43.062 s |

The ratio is the full archive size divided by the original size. Lower is better. On the sequence file, `n = 2` gave the quickest round trip and `n = 5` gave the smallest archive. Wider groups can increase the number of distinct symbols, so the canonical frequency map, tree, and codebook can grow even though the read buffer stays small.

For comparison, 7-Zip at level 5 produced **70.17%** on the PDF and **24.03%** on the sequence file, taking **0.051 s** and **48.248 s** to compress, respectively. Timings are from individual runs and depend on the machine and JVM.

## Build and test

Use Bash and JDK 21 or newer. The following builds a JAR in a temporary folder and runs both test suites.

```bash
(
  set -e
  build_dir=$(mktemp -d)
  mapfile -t sources < <(find src -name '*.java')
  mapfile -t tests < <(find test -name '*.java')

  javac --release 21 -d "$build_dir/classes" "${sources[@]}"
  javac --release 21 -cp "$build_dir/classes" -d "$build_dir/tests" "${tests[@]}"

  java -cp "$build_dir/classes:$build_dir/tests" HuffmanTest
  java -cp "$build_dir/classes:$build_dir/tests" huffman.codec.hybrid.GroupDictionaryTest

  jar --create --file "$build_dir/huffman_23010312.jar" --main-class HuffmanMain \
      -C "$build_dir/classes" . -C . src
  printf 'Built %s\n' "$build_dir/huffman_23010312.jar"
)
```

The suites exercise empty files, single-symbol inputs, short final groups, payload order, compact codebooks, dictionary window and candidate limits, and malformed or truncated data. To verify a packaged run, compare the recovered file directly with the original.

```bash
cmp /absolute/path/abc.exe /absolute/path/extracted.23010312.2.abc.exe
```

## Submission files

- [`activity_23010312.jar`](submissions/activity_23010312.jar) runs weighted activity selection with `java -jar submissions/activity_23010312.jar /absolute/path/test1.in`.
- [`huffman_23010312.jar`](submissions/huffman_23010312.jar) runs compression and decompression. Both submission JARs contain Java sources.
- [`assignment2-report.tex`](assignment2-report.tex) is the LaTeX source of the analysis report.

The [public checker workflow](.github/workflows/check.yml) can be run from **Actions → Check my submission → Run workflow → both**. The run summary identifies the commit tested and shows the results for each JAR. Hidden grading tests are separate.
