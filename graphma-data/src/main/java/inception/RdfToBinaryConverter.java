package inception;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Command-line tool to convert RDF N-Triples files to a compact binary format.
 * <p>
 * This converter maps string IRIs/blank nodes to integer IDs and writes edges
 * in a binary format compatible with graph processing systems.
 * </p>
 * <p>
 * Output format:
 * <ul>
 *   <li>Each triple is written as: subject_id (5 bytes) + predicate_id (4 bytes) + object_id (5 bytes)</li>
 *   <li>Additionally creates entity2ID.txt and rel2ID.txt mapping files</li>
 * </ul>
 * </p>
 *
 * <p>Usage: java -jar graphma-data.jar &lt;input.nt&gt; &lt;output_path&gt; [options]</p>
 * <p>Options:</p>
 * <ul>
 *   <li>--skip-literals: Skip triples with literal objects</li>
 *   <li>--skip-rdf-lists: Skip RDF list constructs</li>
 *   <li>--types-to-predicates: Transform rdf:type triples</li>
 *   <li>--trig: Handle TriG file format</li>
 * </ul>
 */
public class RdfToBinaryConverter {

    private static final int BYTES_PER_ENTITY = 5;
    private static final int BYTES_PER_PREDICATE = 4;

    private static final String LITERAL_NODE = "_:literalNode";
    private static final String RDF_TYPE_NODE = "_:rdfTypeNode";
    private static final String RDF_TYPE = "http://www.w3.org/1999/02/22-rdf-syntax-ns#type";

    private final Map<String, Long> nodeIdMapping = new HashMap<>();
    private final Map<String, Integer> edgeIdMapping = new HashMap<>();

    private long tripleCount = 0;

    public static void main(String[] args) {
        if (args.length < 2) {
            printUsage();
            System.exit(1);
        }

        String inputFile = args[0];
        String outputPath = args[1];

        // Parse options
        boolean skipLiterals = false;
        boolean skipRdfLists = false;
        boolean typesToPredicates = false;
        boolean trigFile = false;

        for (int i = 2; i < args.length; i++) {
            switch (args[i]) {
                case "--skip-literals" -> skipLiterals = true;
                case "--skip-rdf-lists" -> skipRdfLists = true;
                case "--types-to-predicates" -> typesToPredicates = true;
                case "--trig" -> trigFile = true;
                default -> {
                    System.err.println("Unknown option: " + args[i]);
                    printUsage();
                    System.exit(1);
                }
            }
        }

        // Configure the RDF parser
        Rdf.setSkipLiterals(skipLiterals);
        Rdf.setSkipRdfLists(skipRdfLists);
        Rdf.setTypesToPredicates(typesToPredicates);
        Rdf.setTrigFile(trigFile);

        RdfToBinaryConverter converter = new RdfToBinaryConverter();
        try {
            converter.convert(Path.of(inputFile), Path.of(outputPath));
        } catch (Exception e) {
            System.err.println("Error during conversion: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void printUsage() {
        System.out.println("Usage: java -jar graphma-rdf-converter.jar <input.nt> <output_path> [options]");
        System.out.println();
        System.out.println("Arguments:");
        System.out.println("  <input.nt>     Path to the input RDF N-Triples file");
        System.out.println("  <output_path>  Path to output directory (or use '-' for stdout binary)");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  --skip-literals       Skip triples with literal objects");
        System.out.println("  --skip-rdf-lists      Skip RDF list constructs (rdf:first, rdf:rest, etc.)");
        System.out.println("  --types-to-predicates Transform <s> <rdf:type> <o> to <s> <o> _:rdfTypeNode");
        System.out.println("  --trig                Handle TriG file format (LOD Laundromat style)");
        System.out.println();
        System.out.println("Output files created in <output_path>:");
        System.out.println("  binary_encoding.bin   Binary encoded triples");
        System.out.println("  entity2ID.txt         Mapping from entity strings to IDs");
        System.out.println("  rel2ID.txt            Mapping from relation strings to IDs");
    }

    /**
     * Converts an RDF file to binary format.
     *
     * @param inputPath  Path to the input RDF N-Triples file
     * @param outputPath Path to the output directory (or "-" for stdout)
     * @throws IOException if an I/O error occurs
     */
    public void convert(Path inputPath, Path outputPath) throws IOException {
        if (!Files.exists(inputPath)) {
            throw new FileNotFoundException("Input file not found: " + inputPath);
        }

        // Initialize special nodes
        nodeIdMapping.put(LITERAL_NODE, 0L);          // _:literalNode maps to 0
        nodeIdMapping.put(RDF_TYPE_NODE, 1L);         // _:rdfTypeNode maps to 1
        edgeIdMapping.put(RDF_TYPE, 0);               // rdf:type maps to 0

        boolean writeToStdout = "-".equals(outputPath.toString());

        OutputStream binaryOut;
        if (writeToStdout) {
            binaryOut = new BufferedOutputStream(System.out);
        } else {
            Files.createDirectories(outputPath);
            binaryOut = new BufferedOutputStream(
                new FileOutputStream(outputPath.resolve("binary_encoding.bin").toFile())
            );
        }

        try {
            long startTime = System.currentTimeMillis();

            Rdf.traverse(inputPath).forNext(triple -> {
                try {
                    // Get or create IDs
                    long subjectId = getNodeId(triple.subject());
                    int predicateId = getEdgeId(triple.predicate());
                    long objectId = getNodeId(triple.object());

                    // Write binary format
                    writeEntityLittleEndian(binaryOut, subjectId);
                    writePredicateLittleEndian(binaryOut, predicateId);
                    writeEntityLittleEndian(binaryOut, objectId);

                    tripleCount++;

                    // Progress reporting
                    if (tripleCount % 1_000_000 == 0) {
                        System.err.printf("Processed %,d triples...%n", tripleCount);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });

            binaryOut.flush();

            long endTime = System.currentTimeMillis();
            long duration = endTime - startTime;

            System.err.printf("Conversion complete:%n");
            System.err.printf("  Triples processed: %,d%n", tripleCount);
            System.err.printf("  Unique entities: %,d%n", nodeIdMapping.size());
            System.err.printf("  Unique predicates: %,d%n", edgeIdMapping.size());
            System.err.printf("  Time: %,d ms%n", duration);
            if (duration > 0) {
                System.err.printf("  Throughput: %,.0f triples/sec%n", tripleCount * 1000.0 / duration);
            }

            // Write mapping files if not stdout
            if (!writeToStdout) {
                writeMappingFile(outputPath.resolve("entity2ID.txt"), nodeIdMapping);
                writeMappingFile(outputPath.resolve("rel2ID.txt"), edgeIdMapping);
                System.err.printf("  Output: %s%n", outputPath.toAbsolutePath());
            }

        } finally {
            if (!writeToStdout) {
                binaryOut.close();
            }
        }
    }

    private long getNodeId(String node) {
        return nodeIdMapping.computeIfAbsent(node, k -> (long) nodeIdMapping.size());
    }

    private int getEdgeId(String edge) {
        return edgeIdMapping.computeIfAbsent(edge, k -> edgeIdMapping.size());
    }

    /**
     * Writes a 5-byte little-endian unsigned integer for entity IDs.
     */
    private static void writeEntityLittleEndian(OutputStream out, long value) throws IOException {
        for (int i = 0; i < BYTES_PER_ENTITY; i++) {
            out.write((int) (value & 0xFF));
            value >>= 8;
        }
    }

    /**
     * Writes a 4-byte little-endian unsigned integer for predicate IDs.
     */
    private static void writePredicateLittleEndian(OutputStream out, int value) throws IOException {
        for (int i = 0; i < BYTES_PER_PREDICATE; i++) {
            out.write(value & 0xFF);
            value >>= 8;
        }
    }

    /**
     * Writes a mapping file with "string id" format per line.
     */
    private <T extends Number> void writeMappingFile(Path path, Map<String, T> mapping) throws IOException {
        try (PrintWriter writer = new PrintWriter(new FileWriter(path.toFile()))) {
            for (Map.Entry<String, T> entry : mapping.entrySet()) {
                writer.printf("%s %s%n", entry.getKey(), entry.getValue());
            }
        }
    }
}

