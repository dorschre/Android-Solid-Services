package com.pondersource.shared

import org.apache.jena.riot.Lang

/**
 * Enum representing supported RDF serialization formats.
 * Maps to Apache Jena Lang types and HTTP media types.
 */
enum class RdfFormat(val mediaType: String, val jenaLang: Lang) {
    JSON_LD("application/ld+json", Lang.JSONLD),
    TURTLE("text/turtle", Lang.TURTLE),
    RDF_XML("application/rdf+xml", Lang.RDFXML),
    N_TRIPLES("application/n-triples", Lang.NTRIPLES);
    
    companion object {
        /**
         * Detects RDF format from Content-Type header string.
         * Defaults to JSON_LD if format cannot be determined.
         */
        fun fromContentType(contentType: String?): RdfFormat {
            if (contentType == null) return JSON_LD
            
            val normalized = contentType.lowercase().trim()
            
            return when {
                normalized.contains("application/ld+json") || normalized.contains("json-ld") -> JSON_LD
                normalized.contains("text/turtle") || normalized.contains(".ttl") -> TURTLE
                normalized.contains("application/rdf+xml") || normalized.contains(".rdf") -> RDF_XML
                normalized.contains("application/n-triples") || normalized.contains(".nt") -> N_TRIPLES
                else -> JSON_LD // Default to JSON-LD for backward compatibility
            }
        }
    }
}

