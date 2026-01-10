package com.pondersource.shared

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Replacement for com.apicatalog.jsonld.http.media.MediaType.
 * Represents RDF media types and can be serialized/deserialized for Parcelable support.
 */
class RdfMediaType private constructor(val contentType: String) {
    
    companion object {
        val JSON_LD = RdfMediaType("application/ld+json")
        val TURTLE = RdfMediaType("text/turtle")
        val RDF_XML = RdfMediaType("application/rdf+xml")
        val N_TRIPLES = RdfMediaType("application/n-triples")
        
        /**
         * Creates a RdfMediaType from a Content-Type string.
         * Defaults to JSON_LD if format cannot be determined.
         */
        fun of(contentType: String?): RdfMediaType {
            if (contentType == null) return JSON_LD
            
            val format = RdfFormat.fromContentType(contentType)
            return when (format) {
                RdfFormat.JSON_LD -> JSON_LD
                RdfFormat.TURTLE -> TURTLE
                RdfFormat.RDF_XML -> RDF_XML
                RdfFormat.N_TRIPLES -> N_TRIPLES
            }
        }
        
        /**
         * Creates a RdfMediaType from a RdfFormat.
         */
        fun fromFormat(format: RdfFormat): RdfMediaType {
            return when (format) {
                RdfFormat.JSON_LD -> JSON_LD
                RdfFormat.TURTLE -> TURTLE
                RdfFormat.RDF_XML -> RDF_XML
                RdfFormat.N_TRIPLES -> N_TRIPLES
            }
        }
        
        /**
         * Deserializes from JSON (for Parcelable support).
         * Handles both plain strings and JSON-wrapped strings for backward compatibility.
         */
        fun fromJson(json: String): RdfMediaType {
            return try {
                // Try to parse as JSON-wrapped string first
                val contentType = Gson().fromJson<String>(json, object : TypeToken<String>() {}.type)
                of(contentType)
            } catch (e: Exception) {
                // If JSON parsing fails, treat as plain string
                of(json)
            }
        }
    }
    
    /**
     * Returns the content type string (for compatibility with MediaType.toString()).
     */
    override fun toString(): String = contentType
    
    /**
     * Serializes to JSON (for Parcelable support).
     */
    fun toJson(): String {
        return Gson().toJson(contentType)
    }
    
    /**
     * Converts to RdfFormat enum.
     */
    fun toFormat(): RdfFormat {
        return RdfFormat.fromContentType(contentType)
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RdfMediaType) return false
        return contentType == other.contentType
    }
    
    override fun hashCode(): Int {
        return contentType.hashCode()
    }
}

