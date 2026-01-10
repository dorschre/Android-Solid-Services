package com.pondersource.shared

import android.os.Parcel
import android.os.Parcelable
import com.apicatalog.jsonld.http.media.MediaType as ApicatalogMediaType
import com.apicatalog.rdf.RdfDataset
import com.apicatalog.rdf.RdfResource
import com.apicatalog.rdf.RdfTriple
import com.apicatalog.rdf.RdfValue
import com.apicatalog.rdf.impl.DefaultRdfProvider
import com.apicatalog.rdf.spi.RdfProvider
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pondersource.shared.resource.Resource
import com.pondersource.shared.util.RdfSerializer
import okhttp3.Headers
import okio.IOException
import java.io.InputStream
import java.io.UncheckedIOException
import java.net.URI

open class RDFSource : Resource {

    protected val rdf = RdfProvider.provider()

    private val identifier: URI
    private val headers: Headers
    private val mediaType: RdfMediaType
    protected var dataset: RdfDataset
    
    private val itselfSubject : String

    companion object {
        @JvmField
        val CREATOR = object: Parcelable.Creator<RDFSource>
        {
            override fun createFromParcel(parcel: Parcel): RDFSource {
                return RDFSource(parcel)
            }

            override fun newArray(size: Int): Array<RDFSource?> {
                return Array(size) { null }
            }
        }
    }

    private constructor(inParcel: Parcel) {
        this.identifier = URI.create(inParcel.readString())
        this.headers = Gson().fromJson<Headers>(inParcel.readString(), object : TypeToken<Headers>() {}.type)
        // Try to read as RdfMediaType first, fallback to old MediaType for backward compatibility
        val mediaTypeString = inParcel.readString() ?: ""
        this.mediaType = if (mediaTypeString.isNotEmpty()) {
            try {
                // First try: treat as plain content type string
                RdfMediaType.of(mediaTypeString)
            } catch (e: Exception) {
                try {
                    // Second try: treat as JSON-wrapped string (from toJson())
                    RdfMediaType.fromJson(mediaTypeString)
                } catch (e2: Exception) {
                    try {
                        // Third try: treat as old MediaType JSON object
                        val oldMediaType = Gson().fromJson<ApicatalogMediaType>(mediaTypeString, object : TypeToken<ApicatalogMediaType>() {}.type)
                        RdfMediaType.of(oldMediaType.toString())
                    } catch (e3: Exception) {
                        RdfMediaType.JSON_LD // Default fallback
                    }
                }
            }
        } else {
            RdfMediaType.JSON_LD // Default fallback
        }
        val datasetJson = inParcel.readString() ?: ""
        // Deserialize using the detected format
        this.dataset = if (datasetJson.isNotEmpty()) {
            RdfSerializer.deserializeFromString(datasetJson, this.mediaType.contentType)
        } else {
            DefaultRdfProvider().createDataset()
        }
        this.itselfSubject = inParcel.readString()!!
    }

    constructor(identifier: URI) : this(identifier, null)

    constructor(
        identifier: URI,
        dataset: RdfDataset?
    ) : this(identifier, dataset, null)

    constructor(
        identifier: URI,
        dataset: RdfDataset?,
        headers: Headers?
    ): this(identifier, RdfMediaType.JSON_LD, dataset, headers)

    constructor(
        identifier: URI,
        mediaType: RdfMediaType,
        dataset: RdfDataset?,
    ): this(identifier, mediaType, dataset, null)

    constructor(
        identifier: URI,
        mediaType: RdfMediaType,
        dataset: RdfDataset?,
        headers: Headers?
    ) {
        this.identifier = identifier
        this.headers = headers ?: Headers.Builder().build()
        this.mediaType = mediaType
        this.dataset = dataset ?: DefaultRdfProvider().createDataset()
        
        this.itselfSubject = "$identifier#it"
    }
    
    // Compatibility constructor for old MediaType (from apicatalog)
    constructor(
        identifier: URI,
        mediaType: ApicatalogMediaType,
        dataset: RdfDataset?,
        headers: Headers?
    ) : this(identifier, RdfMediaType.of(mediaType.toString()), dataset, headers)

    fun createTriple(predicate: RdfResource, objectValue: String, objectType: String? = null): RdfTriple {
        return rdf.createTriple(
            rdf.createIRI(itselfSubject),
            predicate,
            rdf.createTypedString(objectValue, objectType)
        )
    }

    fun addTriple(triple: RdfTriple, maxNumber: Int = 1) {

        val currentItemSize = dataset.defaultGraph.toList().filter {
            it.subject.equals(triple.subject) && it.predicate.equals(triple.predicate)
        }.size

        if(currentItemSize < maxNumber) {
            dataset.add(triple)
            return
        } else {
            val all = dataset.defaultGraph.toList()

            val newDateset = rdf.createDataset()

            all.forEach {
                if (!it.subject.equals(triple.subject) || !it.predicate.equals(triple.predicate)) {
                    newDateset.add(it)
                }
            }

            newDateset.add(triple)

            dataset = newDateset
        }
    }

    fun clearProperties(
        predicate: String,
        subject: String = itselfSubject
    ) {
        val allWithProperties = dataset.defaultGraph.toList().filter {
            it.subject.value == subject && it.predicate.value == predicate
        }

        if (allWithProperties.isNotEmpty()) {
            val all = dataset.defaultGraph.toList()
            all.removeAll(allWithProperties)

            val newDateset = rdf.createDataset()

            all.forEach {
                newDateset.add(it)
            }
            dataset = newDateset
        } else {
            //No need to clear as we already know it doesn't exist
        }
    }

    fun findAllProperties(predicate: RdfResource): List<RdfValue> {
        return dataset.defaultGraph.toList()
            .filter{ it.predicate.value == predicate.value }
            .map { it.`object` }
    }

    fun findProperty(predicate: RdfResource): RdfValue? {
        return dataset.defaultGraph.toList()
            .find{ it.predicate.value == predicate.value }
            ?.`object`
    }

    override fun getIdentifier(): URI = identifier

    override fun getContentType(): String = mediaType.toString()

    override fun getHeaders(): Headers = headers

    override fun getEntity(): InputStream {
        // Use RdfSerializer to serialize in the format specified by mediaType
        val format = mediaType.toFormat()
        return RdfSerializer.serialize(dataset, format)
    }

    override fun close() {
        try {
            getEntity().close()
        } catch (e: IOException) {
            throw UncheckedIOException("Unable to close RDFSource entity.", e)
        }
    }

    override fun describeContents(): Int {
        return 0
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString(identifier.toString())
        dest.writeString(Gson().toJson(headers))
        // Store as plain content type string for simpler deserialization
        dest.writeString(mediaType.contentType)
        // Serialize dataset to string using the current format
        val format = mediaType.toFormat()
        val serialized = RdfSerializer.serialize(dataset, format).bufferedReader().use { it.readText() }
        dest.writeString(serialized)
        dest.writeString(itselfSubject)
    }
}