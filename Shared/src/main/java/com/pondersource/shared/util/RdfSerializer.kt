package com.pondersource.shared.util

import com.apicatalog.rdf.RdfDataset
import com.pondersource.shared.RdfFormat
import org.apache.jena.rdf.model.Model
import org.apache.jena.rdf.model.ModelFactory
import org.apache.jena.riot.Lang
import org.apache.jena.riot.RDFDataMgr
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.StringWriter

/**
 * Utility class for format-aware RDF serialization and deserialization using Apache Jena.
 * Supports JSON-LD, Turtle, RDF/XML, and N-Triples formats.
 */
object RdfSerializer {
    
    /**
     * Serializes an RdfDataset to the specified format.
     * 
     * @param dataset The RdfDataset to serialize
     * @param format The target RDF format
     * @return InputStream containing the serialized RDF data
     */
    fun serialize(dataset: RdfDataset, format: RdfFormat): InputStream {
        // Convert RdfDataset to Jena Model
        val model = RdfFormatConverter.rdfDatasetToJenaModel(dataset)
        
        // Serialize using Jena
        val writer = StringWriter()
        RDFDataMgr.write(writer, model, format.jenaLang)
        
        return writer.toString().byteInputStream()
    }
    
    /**
     * Deserializes RDF data from an InputStream to an RdfDataset.
     * 
     * @param input The InputStream containing RDF data
     * @param contentType The Content-Type header to determine the format
     * @return The deserialized RdfDataset
     */
    fun deserialize(input: InputStream, contentType: String): RdfDataset {
        val format = RdfFormat.fromContentType(contentType)
        return deserialize(input, format)
    }
    
    /**
     * Deserializes RDF data from an InputStream to an RdfDataset.
     * 
     * @param input The InputStream containing RDF data
     * @param format The RDF format of the input data
     * @return The deserialized RdfDataset
     */
    fun deserialize(input: InputStream, format: RdfFormat): RdfDataset {
        // Read into Jena Model
        val model = ModelFactory.createDefaultModel()
        RDFDataMgr.read(model, input, format.jenaLang)
        
        // Convert Jena Model to RdfDataset
        return RdfFormatConverter.jenaModelToRdfDataset(model)
    }
    
    /**
     * Deserializes RDF data from a String to an RdfDataset.
     * 
     * @param content The String containing RDF data
     * @param contentType The Content-Type header to determine the format
     * @return The deserialized RdfDataset
     */
    fun deserializeFromString(content: String, contentType: String): RdfDataset {
        return deserialize(content.byteInputStream(), contentType)
    }
    
    /**
     * Deserializes RDF data from a String to an RdfDataset.
     * 
     * @param content The String containing RDF data
     * @param format The RDF format of the input data
     * @return The deserialized RdfDataset
     */
    fun deserializeFromString(content: String, format: RdfFormat): RdfDataset {
        return deserialize(content.byteInputStream(), format)
    }
}

