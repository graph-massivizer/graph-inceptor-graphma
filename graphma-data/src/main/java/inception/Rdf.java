package inception;

import magma.adt.control.traversal.Traversal;
import magma.control.function.Fn1;
import magma.control.traversal.Traversable;
import magma.control.traversal.Traverser;
import magma.value.index.Range;

import java.io.BufferedReader;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.Path;

import static java.lang.Math.min;

/**
 * Provides utilities for parsing and traversing RDF N-Triples/N-Quads files.
 * This class supports creating traversable views of triple data from RDF format files,
 * which represent knowledge graphs as subject-predicate-object triples.
 * <p>
 * The parser handles:
 * <ul>
 *   <li>IRIs (entities) enclosed in angle brackets: {@code <http://example.org/entity>}</li>
 *   <li>Blank nodes prefixed with {@code _:}</li>
 *   <li>Literals enclosed in double quotes: {@code "literal value"}</li>
 *   <li>Language-tagged literals: {@code "value"@en}</li>
 *   <li>Typed literals: {@code "value"^^<type>}</li>
 * </ul>
 * </p>
 *
 * <p>
 * This implementation is based on the N-Triples specification and follows
 * the same streaming pattern as {@code formats.Mtx}.
 * </p>
 */
public enum Rdf {
    ;

    // Configuration flags (similar to C++ global variables)
    private static boolean skipRdfLists = false;
    private static boolean skipLiterals = false;
    private static boolean typesToPredicates = false;
    private static boolean trigFile = false;

    /**
     * Configure the RDF parser to skip RDF list constructs (rdf:first, rdf:rest, rdf:nil, rdf:List).
     */
    public static void setSkipRdfLists(boolean skip) {
        skipRdfLists = skip;
    }

    /**
     * Configure the RDF parser to skip triples with literal objects.
     */
    public static void setSkipLiterals(boolean skip) {
        skipLiterals = skip;
    }

    /**
     * Configure the RDF parser to transform rdf:type triples.
     * Transforms {@code <subject> <rdf:type> <object>} to use object as predicate.
     */
    public static void setTypesToPredicates(boolean transform) {
        typesToPredicates = transform;
    }

    /**
     * Configure the RDF parser for TriG file format (LOD Laundromat style).
     * Expects first line to be {@code <graph> &#123;} and last line to be {@code &#125;}.
     */
    public static void setTrigFile(boolean trig) {
        trigFile = trig;
    }

    /**
     * Represents an RDF triple containing subject, predicate, and object as strings.
     */
    public interface RdfTriple {
        String subject();
        String predicate();
        String object();
    }

    /**
     * Represents an RDF triple with mapped IDs for efficient graph storage.
     */
    public interface RdfTripleIds {
        long subjectId();
        int predicateId();
        long objectId();
    }

    /**
     * Creates a traverser to iterate over the triples in an RDF N-Triples file.
     *
     * @param rdfPath the path to the RDF file
     * @param slice   the range of lines in the file to process
     * @param position the starting position within the range
     * @return a {@link Traverser} for triples, or an empty traverser if the file does not exist
     */
    public static Traverser<RdfTriple> traverse(Path rdfPath, final Range slice, final long position) {
        if (Files.notExists(rdfPath) || Range.isEmpty(slice))
            return Traverser.empty();
        return new RdfTraverser(slice, position, rdfPath);
    }

    /**
     * Creates a traverser to iterate over all triples in an RDF N-Triples file.
     *
     * @param rdfPath the path to the RDF file
     * @return a {@link Traverser} for triples
     */
    public static Traverser<RdfTriple> traverse(Path rdfPath) {
        if (Files.notExists(rdfPath))
            return Traverser.empty();
        return new RdfTraverser(rdfPath);
    }

    /**
     * Record to encapsulate an RDF file's metadata and provide a method to create a traverser for its content.
     */
    public record RDFFile(Path path, long lineCount) implements Traversable<RdfTriple> {
        public Traverser<RdfTriple> traverse() {
            return Rdf.traverse(path, Range.of(0, lineCount), 0);
        }

        /**
         * Creates an RDFFile by counting lines in the file.
         */
        public static RDFFile of(Path path) {
            try {
                long lines = Files.lines(path).count();
                return new RDFFile(path, lines);
            } catch (Exception e) {
                throw new RuntimeException("Failed to read RDF file: " + path, e);
            }
        }
    }

    // RDF namespace constants
    private static final String RDF_TYPE = "http://www.w3.org/1999/02/22-rdf-syntax-ns#type";
    private static final String RDF_FIRST = "http://www.w3.org/1999/02/22-rdf-syntax-ns#first";
    private static final String RDF_REST = "http://www.w3.org/1999/02/22-rdf-syntax-ns#rest";
    private static final String RDF_NIL = "http://www.w3.org/1999/02/22-rdf-syntax-ns#nil";
    private static final String RDF_LIST = "http://www.w3.org/1999/02/22-rdf-syntax-ns#List";
    private static final String LITERAL_NODE = "_:literalNode";

    /**
     * Implementation of a {@link Traverser} specific to RDF N-Triples files,
     * capable of parsing triples from the file's content.
     */
    static final class RdfTraverser extends Traversal.Control.Context implements Traverser<RdfTriple> {
        private final RdfTraverser.Cursor cursor;
        private final BufferedReader reader;
        private final long lo;
        private final long hi;
        private long ix;
        private boolean unlimited;

        private final char[] buffer;
        private int numCharsRead;
        private int bx;

        // Current triple components
        private String currentSubject;
        private String currentPredicate;
        private String currentObject;

        // StringBuilder for efficient string building
        private final StringBuilder sb = new StringBuilder(256);

        /**
         * Constructs an RdfTraverser to parse all triples from an RDF file.
         */
        private RdfTraverser(final Path path) {
            this.cursor = new RdfTraverser.Cursor();
            this.reader = newReader(path);
            this.buffer = new char[8192];
            this.bx = 0;
            this.numCharsRead = readBuffer(reader, buffer);
            this.lo = 0;
            this.hi = Long.MAX_VALUE;
            this.ix = 0;
            this.unlimited = true;

            // Handle TriG file header
            if (trigFile && numCharsRead > 0) {
                skipTrigHeader();
            }
        }

        /**
         * Constructs an RdfTraverser to parse triples from an RDF file within a range.
         */
        private RdfTraverser(final Range slice, final long pos, final Path path) {
            this.cursor = new RdfTraverser.Cursor();
            this.reader = newReader(path);
            this.buffer = new char[8192];
            this.bx = 0;
            this.numCharsRead = readBuffer(reader, buffer);
            this.unlimited = false;

            // Handle TriG file header
            if (trigFile && numCharsRead > 0) {
                skipTrigHeader();
            }

            // Skip to starting position
            for (long i = 0; i < pos; i++) {
                moveToNextLine();
            }

            this.lo = Range.lo(slice);
            this.hi = Range.hi(slice);
            this.ix = pos;
        }

        private void skipTrigHeader() {
            // Skip first line if it matches "<...> {"
            if (bx < numCharsRead && buffer[bx] == '<') {
                moveToNextLine();
            }
        }

        private static BufferedReader newReader(Path path) {
            try {
                return new BufferedReader(new FileReader(path.toFile()));
            } catch (Exception e) {
                throw new RuntimeException("Failed to open RDF file: " + path, e);
            }
        }

        private static int readBuffer(BufferedReader reader, char[] buffer) {
            try {
                return reader.read(buffer);
            } catch (Exception e) {
                throw new RuntimeException("Failed to read from RDF file", e);
            }
        }

        private static void closeReader(BufferedReader reader) {
            try {
                reader.close();
            } catch (Exception ignored) {
            }
        }

        private void moveToNextLine() {
            while (bx < numCharsRead && buffer[bx] != '\n') {
                bx++;
            }
            bx++;
            ix++;
            if (bx >= numCharsRead) {
                numCharsRead = readBuffer(reader, buffer);
                bx = 0;
            }
        }

        private void ensureBuffer() {
            if (bx >= numCharsRead && numCharsRead > 0) {
                numCharsRead = readBuffer(reader, buffer);
                bx = 0;
            }
        }

        private void skipWhitespace() {
            while (bx < numCharsRead) {
                char c = buffer[bx];
                if (c == ' ' || c == '\t') {
                    bx++;
                    ensureBuffer();
                } else {
                    break;
                }
            }
        }

        /**
         * Parses the next RDF triple from the buffer.
         *
         * @return true if a triple was parsed, false if end of data
         */
        private boolean parseNextTriple() {
            while (true) {
                ensureBuffer();
                if (numCharsRead <= 0) {
                    return false;
                }

                skipWhitespace();
                if (bx >= numCharsRead) {
                    ensureBuffer();
                    if (numCharsRead <= 0) return false;
                }

                char c = buffer[bx];

                // Skip empty lines and comments
                if (c == '\n' || c == '\r') {
                    moveToNextLine();
                    continue;
                }
                if (c == '#') {
                    moveToNextLine();
                    continue;
                }

                // Handle TriG closing brace
                if (trigFile && c == '}') {
                    return false;
                }

                // Parse subject
                currentSubject = parseElement();
                if (currentSubject == null) {
                    moveToNextLine();
                    continue;
                }

                skipWhitespace();

                // Parse predicate
                currentPredicate = parseElement();
                if (currentPredicate == null) {
                    moveToNextLine();
                    continue;
                }

                skipWhitespace();

                // Parse object
                currentObject = parseElement();
                if (currentObject == null) {
                    moveToNextLine();
                    continue;
                }

                // Move past the line terminator (. and newline)
                moveToNextLine();

                // Apply filters
                if (shouldSkipTriple()) {
                    continue;
                }

                // Handle types_to_predicates transformation
                if (typesToPredicates && RDF_TYPE.equals(currentPredicate)) {
                    currentPredicate = currentObject;
                    currentObject = "_:rdfTypeNode";
                }

                return true;
            }
        }

        private boolean shouldSkipTriple() {
            // Skip literals if configured
            if (skipLiterals && currentObject.equals(LITERAL_NODE)) {
                return true;
            }

            // Skip RDF lists if configured
            if (skipRdfLists) {
                if (RDF_FIRST.equals(currentPredicate) ||
                    RDF_REST.equals(currentPredicate) ||
                    RDF_NIL.equals(currentObject) ||
                    RDF_LIST.equals(currentObject) ||
                    RDF_NIL.equals(currentSubject) ||
                    RDF_LIST.equals(currentSubject) ||
                    RDF_NIL.equals(currentPredicate) ||
                    RDF_LIST.equals(currentPredicate) ||
                    RDF_FIRST.equals(currentObject) ||
                    RDF_REST.equals(currentObject) ||
                    RDF_FIRST.equals(currentSubject) ||
                    RDF_REST.equals(currentSubject)) {
                    return true;
                }
            }

            return false;
        }

        /**
         * Parses a single RDF element (IRI, blank node, or literal).
         *
         * @return the parsed element string, or null if parsing failed
         */
        private String parseElement() {
            ensureBuffer();
            if (bx >= numCharsRead) return null;

            char c = buffer[bx];

            if (c == '<') {
                // Parse IRI
                return parseIri();
            } else if (c == '_') {
                // Parse blank node
                return parseBlankNode();
            } else if (c == '"') {
                // Parse literal
                return parseLiteral();
            }

            return null;
        }

        /**
         * Parses an IRI enclosed in angle brackets.
         */
        private String parseIri() {
            sb.setLength(0);
            bx++; // Skip opening '<'

            while (true) {
                ensureBuffer();
                if (bx >= numCharsRead) return null;

                char c = buffer[bx];
                if (c == '>') {
                    bx++; // Skip closing '>'
                    return sb.toString();
                }
                sb.append(c);
                bx++;
            }
        }

        /**
         * Parses a blank node identifier.
         */
        private String parseBlankNode() {
            sb.setLength(0);
            sb.append('_');
            bx++; // Skip '_'

            ensureBuffer();
            if (bx >= numCharsRead || buffer[bx] != ':') return null;
            sb.append(':');
            bx++; // Skip ':'

            // Parse the blank node label
            while (true) {
                ensureBuffer();
                if (bx >= numCharsRead) break;

                char c = buffer[bx];
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '.') {
                    break;
                }
                sb.append(c);
                bx++;
            }

            return sb.toString();
        }

        /**
         * Parses a literal value, handling escape sequences.
         * Returns LITERAL_NODE placeholder if skipLiterals is true.
         */
        private String parseLiteral() {
            if (skipLiterals) {
                // Skip to end of literal without storing content
                skipLiteralContent();
                return LITERAL_NODE;
            }

            sb.setLength(0);
            bx++; // Skip opening '"'
            boolean escaped = false;

            while (true) {
                ensureBuffer();
                if (bx >= numCharsRead) return null;

                char c = buffer[bx];

                if (escaped) {
                    // Handle escape sequences
                    switch (c) {
                        case 'n' -> sb.append('\n');
                        case 't' -> sb.append('\t');
                        case 'r' -> sb.append('\r');
                        case '\\' -> sb.append('\\');
                        case '"' -> sb.append('"');
                        default -> sb.append(c);
                    }
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    bx++; // Skip closing '"'
                    // Skip language tag or datatype
                    skipLiteralQualifier();
                    return sb.toString();
                } else {
                    sb.append(c);
                }
                bx++;
            }
        }

        /**
         * Skips literal content without storing it.
         */
        private void skipLiteralContent() {
            bx++; // Skip opening '"'
            boolean escaped = false;

            while (true) {
                ensureBuffer();
                if (bx >= numCharsRead) return;

                char c = buffer[bx];

                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    bx++; // Skip closing '"'
                    skipLiteralQualifier();
                    return;
                }
                bx++;
            }
        }

        /**
         * Skips language tag (@en) or datatype (^^<type>).
         */
        private void skipLiteralQualifier() {
            ensureBuffer();
            if (bx >= numCharsRead) return;

            char c = buffer[bx];

            if (c == '@') {
                // Language tag: skip until whitespace
                while (bx < numCharsRead) {
                    c = buffer[bx];
                    if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '.') {
                        break;
                    }
                    bx++;
                    ensureBuffer();
                }
            } else if (c == '^') {
                // Datatype: skip ^^ and the IRI
                bx++; // Skip first ^
                ensureBuffer();
                if (bx < numCharsRead && buffer[bx] == '^') {
                    bx++; // Skip second ^
                    ensureBuffer();
                    if (bx < numCharsRead && buffer[bx] == '<') {
                        // Skip the datatype IRI
                        while (bx < numCharsRead) {
                            if (buffer[bx] == '>') {
                                bx++;
                                break;
                            }
                            bx++;
                            ensureBuffer();
                        }
                    }
                }
            }
        }

        private final class Cursor implements RdfTriple {
            @Override public String subject() { return currentSubject; }
            @Override public String predicate() { return currentPredicate; }
            @Override public String object() { return currentObject; }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean tryNext(Fn1.Consumer<? super RdfTriple> action) {
            if (null == action) throw new NullPointerException();
            if ((unlimited || ix < hi) && parseNextTriple()) {
                action.accept(cursor);
                return true;
            }
            closeReader(reader);
            return false;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void forNext(Fn1.Consumer<? super RdfTriple> action) {
            if (null == action) throw new NullPointerException();
            while ((unlimited || ix < hi) && parseNextTriple()) {
                action.accept(cursor);
            }
            closeReader(reader);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Traversal.Status whileNext(Fn1<Traversal.Control, Fn1.Consumer<? super RdfTriple>> context) {
            if (null == context) throw new NullPointerException();

            final var action = bind(context);

            while (active && (unlimited || ix < hi) && parseNextTriple()) {
                action.accept(cursor);
            }

            closeReader(reader);

            if (!active) {
                return Traversal.Status.EXIT;
            }
            return Traversal.Status.DONE;
        }
    }
}

