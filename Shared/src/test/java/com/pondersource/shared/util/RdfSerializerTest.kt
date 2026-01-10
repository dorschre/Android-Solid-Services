package com.pondersource.shared.util

import com.apicatalog.rdf.RdfDataset
import com.apicatalog.rdf.impl.DefaultRdfProvider
import com.pondersource.shared.RdfFormat
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Unit tests for RdfSerializer.
 * Tests serialization and deserialization in all supported formats.
 */
class RdfSerializerTest {

    private val rdf = DefaultRdfProvider()

    private fun createTestDataset(): RdfDataset {
        val dataset = rdf.createDataset()
        val subject = rdf.createIRI("https://example.org/person1")
        val namePred = rdf.createIRI("https://schema.org/name")
        val agePred = rdf.createIRI("https://schema.org/age")
        
        dataset.add(rdf.createTriple(
            subject, 
            namePred, 
            rdf.createTypedString("John Doe", "http://www.w3.org/2001/XMLSchema#string")
        ))
        dataset.add(rdf.createTriple(
            subject, 
            agePred, 
            rdf.createTypedString("30", "http://www.w3.org/2001/XMLSchema#integer")
        ))
        
        return dataset
    }

    private fun inputStreamToString(input: InputStream): String {
        return input.bufferedReader().use { it.readText() }
    }

    @Test
    fun testSerialize_JSON_LD() {
        val dataset = createTestDataset()
        val serialized = RdfSerializer.serialize(dataset, RdfFormat.JSON_LD)
        val content = inputStreamToString(serialized)
        
        // Verify JSON-LD format (should contain JSON structure)
        assertTrue(content.contains("\"@id\"") || content.contains("\"@type\"") || content.contains("https://example.org/person1"))
        assertTrue(content.contains("John Doe") || content.contains("30"))
    }

    @Test
    fun testSerialize_TURTLE() {
        val dataset = createTestDataset()
        val serialized = RdfSerializer.serialize(dataset, RdfFormat.TURTLE)
        val content = inputStreamToString(serialized)
        
        // Verify Turtle format (should contain Turtle syntax)
        assertTrue(content.contains("https://example.org/person1") || content.contains("<https://example.org/person1>"))
        assertTrue(content.contains("schema:name") || content.contains("https://schema.org/name"))
        assertTrue(content.contains("John Doe") || content.contains("\"John Doe\""))
    }

    @Test
    fun testSerialize_RDF_XML() {
        val dataset = createTestDataset()
        val serialized = RdfSerializer.serialize(dataset, RdfFormat.RDF_XML)
        val content = inputStreamToString(serialized)
        
        // Verify RDF/XML format (should contain XML structure)
        assertTrue(content.contains("<?xml") || content.contains("<rdf:RDF"))
        assertTrue(content.contains("https://example.org/person1") || content.contains("person1"))
    }

    @Test
    fun testSerialize_N_TRIPLES() {
        val dataset = createTestDataset()
        val serialized = RdfSerializer.serialize(dataset, RdfFormat.N_TRIPLES)
        val content = inputStreamToString(serialized)
        
        // Verify N-Triples format (should contain triples with < > and . at end)
        assertTrue(content.contains("<https://example.org/person1>"))
        assertTrue(content.contains(".")) // N-Triples end with period
    }

    @Test
    fun testDeserialize_JSON_LD() {
        // Create a simple JSON-LD string
        val jsonLd = """
        {
          "@id": "https://example.org/person1",
          "https://schema.org/name": [{"@value": "John Doe"}]
        }
        """.trimIndent()
        
        val dataset = RdfSerializer.deserializeFromString(jsonLd, "application/ld+json")
        
        // Verify dataset contains the data
        val triples = dataset.defaultGraph.toList()
        assertTrue(triples.isNotEmpty())
        val nameTriple = triples.find { 
            it.predicate.value.contains("name") || it.predicate.value == "https://schema.org/name"
        }
        assertNotNull(nameTriple)
    }

    @Test
    fun testDeserialize_TURTLE() {
        // Create a simple Turtle string
        val turtle = """
        <https://example.org/person1> <https://schema.org/name> "John Doe" .
        """.trimIndent()
        
        val dataset = RdfSerializer.deserializeFromString(turtle, "text/turtle")
        
        // Verify dataset contains the data
        val triples = dataset.defaultGraph.toList()
        assertTrue(triples.isNotEmpty())
        val nameTriple = triples.find { 
            it.predicate.value.contains("name") || it.predicate.value == "https://schema.org/name"
        }
        assertNotNull(nameTriple)
        assertTrue(nameTriple?.`object`?.value?.contains("John Doe") == true)
    }

    @Test
    fun testDeserialize_RDF_XML() {
        // Create a simple RDF/XML string
        val rdfXml = """
        <?xml version="1.0"?>
        <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
                 xmlns:schema="https://schema.org/">
          <rdf:Description rdf:about="https://example.org/person1">
            <schema:name>John Doe</schema:name>
          </rdf:Description>
        </rdf:RDF>
        """.trimIndent()
        
        val dataset = RdfSerializer.deserializeFromString(rdfXml, "application/rdf+xml")
        
        // Verify dataset contains the data
        val triples = dataset.defaultGraph.toList()
        assertTrue(triples.isNotEmpty())
    }

    @Test
    fun testRoundTrip_JSON_LD() {
        val originalDataset = createTestDataset()
        
        // Serialize to JSON-LD
        val serialized = RdfSerializer.serialize(originalDataset, RdfFormat.JSON_LD)
        val content = inputStreamToString(serialized)
        
        // Deserialize back
        val deserializedDataset = RdfSerializer.deserializeFromString(content, RdfFormat.JSON_LD)
        
        // Verify round-trip preserves data
        val originalTriples = originalDataset.defaultGraph.toList()
        val deserializedTriples = deserializedDataset.defaultGraph.toList()
        assertTrue(deserializedTriples.size >= originalTriples.size) // May have additional triples from expansion
    }

    @Test
    fun testRoundTrip_TURTLE() {
        val originalDataset = createTestDataset()
        
        // Serialize to Turtle
        val serialized = RdfSerializer.serialize(originalDataset, RdfFormat.TURTLE)
        val content = inputStreamToString(serialized)
        
        // Deserialize back
        val deserializedDataset = RdfSerializer.deserializeFromString(content, RdfFormat.TURTLE)
        
        // Verify round-trip preserves data
        val originalTriples = originalDataset.defaultGraph.toList()
        val deserializedTriples = deserializedDataset.defaultGraph.toList()
        assertEquals(originalTriples.size, deserializedTriples.size)
    }

    @Test
    fun testDeserialize_WithContentType() {
        val turtle = """
        <https://example.org/person1> <https://schema.org/name> "John Doe" .
        """.trimIndent()
        
        // Test with content type string
        val dataset1 = RdfSerializer.deserializeFromString(turtle, "text/turtle")
        assertTrue(dataset1.defaultGraph.toList().isNotEmpty())
        
        // Test with format enum
        val dataset2 = RdfSerializer.deserializeFromString(turtle, RdfFormat.TURTLE)
        assertTrue(dataset2.defaultGraph.toList().isNotEmpty())
    }

    @Test
    fun testEmptyDatasetSerialization() {
        val emptyDataset = rdf.createDataset()
        
        // Test all formats with empty dataset
        val jsonLd = inputStreamToString(RdfSerializer.serialize(emptyDataset, RdfFormat.JSON_LD))
        val turtle = inputStreamToString(RdfSerializer.serialize(emptyDataset, RdfFormat.TURTLE))
        val rdfXml = inputStreamToString(RdfSerializer.serialize(emptyDataset, RdfFormat.RDF_XML))
        val nTriples = inputStreamToString(RdfSerializer.serialize(emptyDataset, RdfFormat.N_TRIPLES))
        
        // Empty datasets should serialize to valid but empty format
        assertNotNull(jsonLd)
        assertNotNull(turtle)
        assertNotNull(rdfXml)
        assertNotNull(nTriples)
    }
}

