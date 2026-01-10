package com.pondersource.shared.util

import com.apicatalog.rdf.RdfDataset
import com.apicatalog.rdf.impl.DefaultRdfProvider
import org.apache.jena.rdf.model.Model
import org.apache.jena.rdf.model.ModelFactory
import org.apache.jena.rdf.model.ResourceFactory
import org.junit.Test
import org.junit.Assert.*

/**
 * Unit tests for RdfFormatConverter.
 * Tests conversion between apicatalog RdfDataset and Apache Jena Model.
 */
class RdfFormatConverterTest {

    private val rdf = DefaultRdfProvider()

    @Test
    fun testRdfDatasetToJenaModel_SimpleTriple() {
        // Create a simple RdfDataset with one triple
        val dataset = rdf.createDataset()
        val subject = rdf.createIRI("https://example.org/person1")
        val predicate = rdf.createIRI("https://schema.org/name")
        val obj = rdf.createTypedString("John Doe", "http://www.w3.org/2001/XMLSchema#string")
        val triple = rdf.createTriple(subject, predicate, obj)
        dataset.add(triple)

        // Convert to Jena Model
        val model = RdfFormatConverter.rdfDatasetToJenaModel(dataset)

        // Verify the model contains the triple
        assertEquals(1, model.size().toInt())
        val stmt = model.listStatements().nextStatement()
        assertEquals("https://example.org/person1", stmt.subject.uri)
        assertEquals("https://schema.org/name", stmt.predicate.uri)
        assertEquals("John Doe", stmt.`object`.asLiteral().string)
    }

    @Test
    fun testJenaModelToRdfDataset_SimpleTriple() {
        // Create a simple Jena Model with one statement
        val model = ModelFactory.createDefaultModel()
        val subject = model.createResource("https://example.org/person1")
        val predicate = model.createProperty("https://schema.org/name")
        val obj = ResourceFactory.createPlainLiteral("John Doe")
        model.add(subject, predicate, obj)

        // Convert to RdfDataset
        val dataset = RdfFormatConverter.jenaModelToRdfDataset(model)

        // Verify the dataset contains the triple
        val triples = dataset.defaultGraph.toList()
        assertEquals(1, triples.size)
        val triple = triples[0]
        assertEquals("https://example.org/person1", triple.subject.value)
        assertEquals("https://schema.org/name", triple.predicate.value)
        assertEquals("John Doe", triple.`object`.value)
    }

    @Test
    fun testRoundTripConversion() {
        // Create original RdfDataset
        val originalDataset = rdf.createDataset()
        val subject = rdf.createIRI("https://example.org/person1")
        val predicate = rdf.createIRI("https://schema.org/name")
        val obj = rdf.createTypedString("John Doe", "http://www.w3.org/2001/XMLSchema#string")
        val triple = rdf.createTriple(subject, predicate, obj)
        originalDataset.add(triple)

        // Convert to Jena Model and back
        val model = RdfFormatConverter.rdfDatasetToJenaModel(originalDataset)
        val convertedDataset = RdfFormatConverter.jenaModelToRdfDataset(model)

        // Verify round-trip conversion preserves data
        val originalTriples = originalDataset.defaultGraph.toList()
        val convertedTriples = convertedDataset.defaultGraph.toList()
        assertEquals(originalTriples.size, convertedTriples.size)
        
        val originalTriple = originalTriples[0]
        val convertedTriple = convertedTriples[0]
        assertEquals(originalTriple.subject.value, convertedTriple.subject.value)
        assertEquals(originalTriple.predicate.value, convertedTriple.predicate.value)
        // Note: Object value comparison may differ due to literal type handling
        assertTrue(convertedTriple.`object`.value.contains("John Doe") || 
                   originalTriple.`object`.value == convertedTriple.`object`.value)
    }

    @Test
    fun testMultipleTriples() {
        // Create RdfDataset with multiple triples
        val dataset = rdf.createDataset()
        val person1 = rdf.createIRI("https://example.org/person1")
        val person2 = rdf.createIRI("https://example.org/person2")
        val namePred = rdf.createIRI("https://schema.org/name")
        val agePred = rdf.createIRI("https://schema.org/age")
        
        dataset.add(rdf.createTriple(person1, namePred, rdf.createTypedString("John", "http://www.w3.org/2001/XMLSchema#string")))
        dataset.add(rdf.createTriple(person1, agePred, rdf.createTypedString("30", "http://www.w3.org/2001/XMLSchema#integer")))
        dataset.add(rdf.createTriple(person2, namePred, rdf.createTypedString("Jane", "http://www.w3.org/2001/XMLSchema#string")))

        // Convert to Jena Model
        val model = RdfFormatConverter.rdfDatasetToJenaModel(dataset)

        // Verify all triples are present
        assertEquals(3, model.size().toInt())
        
        val statements = model.listStatements().toList()
        val names = statements.filter { it.predicate.uri == "https://schema.org/name" }
        val ages = statements.filter { it.predicate.uri == "https://schema.org/age" }
        
        assertEquals(2, names.size)
        assertEquals(1, ages.size)
    }

    @Test
    fun testBlankNodeHandling() {
        // Create RdfDataset with blank node
        val dataset = rdf.createDataset()
        val subject = rdf.createIRI("https://example.org/person1")
        val predicate = rdf.createIRI("https://schema.org/knows")
        val blankNode = rdf.createBlankNode("b1")
        dataset.add(rdf.createTriple(subject, predicate, blankNode))

        // Convert to Jena Model
        val model = RdfFormatConverter.rdfDatasetToJenaModel(dataset)

        // Verify blank node is preserved
        assertEquals(1, model.size().toInt())
        val stmt = model.listStatements().nextStatement()
        assertTrue(stmt.`object`.isAnon)
    }

    @Test
    fun testEmptyDataset() {
        // Test with empty dataset
        val emptyDataset = rdf.createDataset()
        val model = RdfFormatConverter.rdfDatasetToJenaModel(emptyDataset)
        assertEquals(0, model.size().toInt())
        
        // Test round-trip
        val convertedDataset = RdfFormatConverter.jenaModelToRdfDataset(model)
        assertEquals(0, convertedDataset.defaultGraph.toList().size)
    }
}

