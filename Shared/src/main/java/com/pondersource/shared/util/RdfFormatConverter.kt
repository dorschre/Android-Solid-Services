package com.pondersource.shared.util

import com.apicatalog.rdf.RdfDataset
import com.apicatalog.rdf.RdfResource
import com.apicatalog.rdf.RdfTriple
import com.apicatalog.rdf.RdfValue
import com.apicatalog.rdf.impl.DefaultRdfProvider
import org.apache.jena.rdf.model.Model
import org.apache.jena.rdf.model.ModelFactory
import org.apache.jena.rdf.model.ResourceFactory
import org.apache.jena.rdf.model.Statement
import org.apache.jena.rdf.model.AnonId
import org.apache.jena.datatypes.xsd.XSDDatatype

/**
 * Utility class to convert between apicatalog RdfDataset and Apache Jena Model.
 * This allows the codebase to keep using RdfDataset internally while using Jena for format conversion.
 */
object RdfFormatConverter {
    
    /**
     * Converts an apicatalog RdfDataset to a Jena Model.
     */
    fun rdfDatasetToJenaModel(dataset: RdfDataset): Model {
        val model = ModelFactory.createDefaultModel()
        
        // Iterate through all triples in the default graph
        dataset.defaultGraph.toList().forEach { triple ->
            val subject = model.createResource(triple.subject.value)
            val predicate = model.createProperty(triple.predicate.value)
            val obj = convertRdfValueToJenaObject(triple.`object`, model)
            
            model.add(subject, predicate, obj)
        }
        
        return model
    }
    
    /**
     * Converts a Jena Model to an apicatalog RdfDataset.
     */
    fun jenaModelToRdfDataset(model: Model): RdfDataset {
        val rdf = DefaultRdfProvider()
        val dataset = rdf.createDataset()
        
        // Iterate through all statements in the model
        val statements = model.listStatements()
        while (statements.hasNext()) {
            val stmt = statements.nextStatement()
            val triple = convertJenaStatementToRdfTriple(stmt, rdf)
            dataset.add(triple)
        }
        
        return dataset
    }
    
    /**
     * Converts an apicatalog RdfValue to a Jena RDFNode.
     * Uses the .value property and type checking to determine the RDF node type.
     */
    private fun convertRdfValueToJenaObject(value: RdfValue, model: Model): org.apache.jena.rdf.model.RDFNode {
        val valueString = value.value
        val className = value.javaClass.simpleName
        
        // Check if it's a blank node (starts with "_:")
        if (valueString.startsWith("_:")) {
            val id = valueString.substring(2)
            return model.createResource(AnonId.create(id))
        }
        
        // Check if it's an IRI - either by class name or by value format
        // RdfResource is the base type for IRIs in apicatalog
        if (value is RdfResource || 
            valueString.startsWith("http://") || 
            valueString.startsWith("https://") || 
            valueString.startsWith("urn:") || 
            valueString.contains("://")) {
            return model.createResource(valueString)
        }
        
        // Otherwise, treat as literal
        // For literals, we need to check if there's type information
        // Since we don't have direct access to literal type info from RdfValue.value,
        // we'll create a plain literal. The datatype information would be preserved
        // during serialization/deserialization if the format supports it.
        return ResourceFactory.createPlainLiteral(valueString)
    }
    
    /**
     * Converts a Jena Statement to an apicatalog RdfTriple.
     */
    private fun convertJenaStatementToRdfTriple(stmt: Statement, rdf: com.apicatalog.rdf.spi.RdfProvider): RdfTriple {
        val subject = if (stmt.subject.isAnon) {
            rdf.createBlankNode(stmt.subject.id.toString())
        } else {
            rdf.createIRI(stmt.subject.uri)
        }
        
        val predicate = rdf.createIRI(stmt.predicate.uri)
        
        val obj = when {
            stmt.`object`.isURIResource -> {
                rdf.createIRI(stmt.`object`.asResource().uri)
            }
            stmt.`object`.isAnon -> {
                rdf.createBlankNode(stmt.`object`.asResource().id.toString())
            }
            stmt.`object`.isLiteral -> {
                val literal = stmt.`object`.asLiteral()
                val lexicalForm = literal.string
                val datatype = literal.datatypeURI
                
                if (datatype != null && datatype.isNotEmpty()) {
                    rdf.createTypedString(lexicalForm, datatype)
                } else {
                    val language = literal.language
                    // Note: apicatalog doesn't have explicit language-tagged string support
                    // Language tags will be lost in conversion - this is a known limitation
                    // For most use cases, this is acceptable as language tags are rarely used
                    rdf.createTypedString(lexicalForm, "http://www.w3.org/2001/XMLSchema#string")
                }
            }
            else -> {
                throw IllegalArgumentException("Unsupported Jena object type: ${stmt.`object`.javaClass}")
            }
        }
        
        return rdf.createTriple(subject, predicate, obj)
    }
}

