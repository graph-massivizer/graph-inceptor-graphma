package inception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests for the RDF N-Triples parser and traverser.
 */
public class RdfTest {

    @TempDir
    Path tempDir;

    @Test
    public void test_parse_simple_triples() throws IOException {
        // Create a simple N-Triples file
        String content = """
            <http://example.org/subject1> <http://example.org/predicate1> <http://example.org/object1> .
            <http://example.org/subject2> <http://example.org/predicate2> <http://example.org/object2> .
            <http://example.org/subject3> <http://example.org/predicate3> <http://example.org/object3> .
            """;

        Path rdfFile = tempDir.resolve("test.nt");
        Files.writeString(rdfFile, content);

        List<String> subjects = new ArrayList<>();
        List<String> predicates = new ArrayList<>();
        List<String> objects = new ArrayList<>();

        Rdf.traverse(rdfFile).forNext(triple -> {
            subjects.add(triple.subject());
            predicates.add(triple.predicate());
            objects.add(triple.object());
        });

        Assertions.assertEquals(3, subjects.size());
        Assertions.assertEquals("http://example.org/subject1", subjects.get(0));
        Assertions.assertEquals("http://example.org/predicate2", predicates.get(1));
        Assertions.assertEquals("http://example.org/object3", objects.get(2));
    }

    @Test
    public void test_parse_blank_nodes() throws IOException {
        String content = """
            _:blank1 <http://example.org/predicate> <http://example.org/object> .
            <http://example.org/subject> <http://example.org/predicate> _:blank2 .
            """;

        Path rdfFile = tempDir.resolve("blank_nodes.nt");
        Files.writeString(rdfFile, content);

        List<String> subjects = new ArrayList<>();
        List<String> objects = new ArrayList<>();

        Rdf.traverse(rdfFile).forNext(triple -> {
            subjects.add(triple.subject());
            objects.add(triple.object());
        });

        Assertions.assertEquals(2, subjects.size());
        Assertions.assertEquals("_:blank1", subjects.get(0));
        Assertions.assertEquals("_:blank2", objects.get(1));
    }

    @Test
    public void test_parse_literals() throws IOException {
        String content = """
            <http://example.org/subject> <http://example.org/name> "John Doe" .
            <http://example.org/subject> <http://example.org/age> "25"^^<http://www.w3.org/2001/XMLSchema#integer> .
            <http://example.org/subject> <http://example.org/label> "Hello"@en .
            """;

        Path rdfFile = tempDir.resolve("literals.nt");
        Files.writeString(rdfFile, content);

        List<String> objects = new ArrayList<>();

        Rdf.traverse(rdfFile).forNext(triple -> {
            objects.add(triple.object());
        });

        Assertions.assertEquals(3, objects.size());
        Assertions.assertEquals("John Doe", objects.get(0));
        Assertions.assertEquals("25", objects.get(1));
        Assertions.assertEquals("Hello", objects.get(2));
    }

    @Test
    public void test_skip_comments() throws IOException {
        String content = """
            # This is a comment
            <http://example.org/subject> <http://example.org/predicate> <http://example.org/object> .
            # Another comment
            """;

        Path rdfFile = tempDir.resolve("comments.nt");
        Files.writeString(rdfFile, content);

        AtomicInteger count = new AtomicInteger(0);

        Rdf.traverse(rdfFile).forNext(triple -> {
            count.incrementAndGet();
        });

        Assertions.assertEquals(1, count.get());
    }

    @Test
    public void test_escaped_quotes_in_literals() throws IOException {
        String content = """
            <http://example.org/subject> <http://example.org/quote> "He said \\"Hello\\"" .
            """;

        Path rdfFile = tempDir.resolve("escaped.nt");
        Files.writeString(rdfFile, content);

        List<String> objects = new ArrayList<>();

        Rdf.traverse(rdfFile).forNext(triple -> {
            objects.add(triple.object());
        });

        Assertions.assertEquals(1, objects.size());
        Assertions.assertEquals("He said \"Hello\"", objects.get(0));
    }

    @Test
    public void test_skip_literals_config() throws IOException {
        String content = """
            <http://example.org/s1> <http://example.org/p1> "literal value" .
            <http://example.org/s2> <http://example.org/p2> <http://example.org/o2> .
            """;

        Path rdfFile = tempDir.resolve("skip_literals.nt");
        Files.writeString(rdfFile, content);

        try {
            Rdf.setSkipLiterals(true);

            AtomicInteger count = new AtomicInteger(0);
            Rdf.traverse(rdfFile).forNext(triple -> {
                count.incrementAndGet();
                // The literal should be replaced with _:literalNode but then skipped
            });

            // Only the non-literal triple should be counted (skip_literals skips them)
            Assertions.assertEquals(1, count.get());
        } finally {
            Rdf.setSkipLiterals(false);
        }
    }

    @Test
    public void test_tryNext_single_step() throws IOException {
        String content = """
            <http://example.org/s1> <http://example.org/p1> <http://example.org/o1> .
            <http://example.org/s2> <http://example.org/p2> <http://example.org/o2> .
            <http://example.org/s3> <http://example.org/p3> <http://example.org/o3> .
            """;

        Path rdfFile = tempDir.resolve("tryNext.nt");
        Files.writeString(rdfFile, content);

        var traverser = Rdf.traverse(rdfFile);

        AtomicInteger count = new AtomicInteger(0);

        // Use tryNext for single-step traversal
        while (traverser.tryNext(triple -> {
            count.incrementAndGet();
        })) {
            // Continue
        }

        Assertions.assertEquals(3, count.get());
    }

    @Test
    public void test_empty_file() throws IOException {
        Path rdfFile = tempDir.resolve("empty.nt");
        Files.writeString(rdfFile, "");

        AtomicInteger count = new AtomicInteger(0);

        Rdf.traverse(rdfFile).forNext(triple -> {
            count.incrementAndGet();
        });

        Assertions.assertEquals(0, count.get());
    }

    @Test
    public void test_file_with_only_comments() throws IOException {
        String content = """
            # Comment 1
            # Comment 2
            # Comment 3
            """;

        Path rdfFile = tempDir.resolve("only_comments.nt");
        Files.writeString(rdfFile, content);

        AtomicInteger count = new AtomicInteger(0);

        Rdf.traverse(rdfFile).forNext(triple -> {
            count.incrementAndGet();
        });

        Assertions.assertEquals(0, count.get());
    }

    @Test
    public void test_dbnary_ontolex_dataset() throws IOException {
        // Test with the real DBnary OntoLex 5k dataset
        Path rdfFile = Path.of("../demoDataRepo/rdf/en_dbnary_ontolex_5k.nt");

        // Skip test if file doesn't exist (e.g., in CI environments)
        if (!Files.exists(rdfFile)) {
            System.out.println("Skipping test_dbnary_ontolex_dataset: file not found at " + rdfFile.toAbsolutePath());
            return;
        }

        AtomicInteger tripleCount = new AtomicInteger(0);
        List<String> predicates = new ArrayList<>();

        Rdf.traverse(rdfFile).forNext(triple -> {
            tripleCount.incrementAndGet();
            if (!predicates.contains(triple.predicate())) {
                predicates.add(triple.predicate());
            }
        });

        System.out.println("DBnary OntoLex 5k dataset:");
        System.out.println("  Total triples: " + tripleCount.get());
        System.out.println("  Unique predicates: " + predicates.size());
        predicates.forEach(p -> System.out.println("    - " + p));

        // The file should have around 5000 triples (5k in the filename)
        Assertions.assertTrue(tripleCount.get() > 0, "Should have parsed at least some triples");
        Assertions.assertTrue(predicates.contains("http://www.w3.org/1999/02/22-rdf-syntax-ns#type"),
            "Should contain rdf:type predicate");
    }

    @Test
    public void test_dbnary_ontolex_performance() throws IOException {
        // Performance test with the real DBnary OntoLex 5k dataset
        Path rdfFile = Path.of("../demoDataRepo/rdf/en_dbnary_ontolex_5k.nt");

        // Skip test if file doesn't exist
        if (!Files.exists(rdfFile)) {
            System.out.println("Skipping test_dbnary_ontolex_performance: file not found");
            return;
        }

        long startTime = System.currentTimeMillis();
        AtomicInteger tripleCount = new AtomicInteger(0);

        Rdf.traverse(rdfFile).forNext(triple -> {
            tripleCount.incrementAndGet();
        });

        long endTime = System.currentTimeMillis();
        long duration = endTime - startTime;

        System.out.println("Performance test results:");
        System.out.println("  Triples processed: " + tripleCount.get());
        System.out.println("  Time taken: " + duration + " ms");
        System.out.println("  Throughput: " + (tripleCount.get() * 1000.0 / duration) + " triples/sec");

        // Should be able to process 5k triples in well under 1 second
        Assertions.assertTrue(duration < 5000, "Should process the file in under 5 seconds");
    }
}

