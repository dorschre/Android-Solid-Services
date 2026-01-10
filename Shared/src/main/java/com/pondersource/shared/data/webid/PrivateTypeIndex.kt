package com.pondersource.shared.data.webid

import com.apicatalog.jsonld.http.media.MediaType as ApicatalogMediaType
import com.apicatalog.rdf.RdfDataset
import com.pondersource.shared.RdfMediaType
import okhttp3.Headers
import java.net.URI

class PrivateTypeIndex: SettingTypeIndex {

    constructor(
        identifier: URI,
        mediaType: RdfMediaType,
        dataset: RdfDataset?,
        headers: Headers?
    ): super(identifier, mediaType, dataset, headers)
    
    // Compatibility constructor for old MediaType
    constructor(
        identifier: URI,
        mediaType: ApicatalogMediaType,
        dataset: RdfDataset?,
        headers: Headers?
    ): super(identifier, mediaType, dataset, headers)

    override fun setTypes() {
        val types = dataset.defaultGraph.toList().filter {
            it.subject.value == getIdentifier().toString() && it.predicate.equals(typeKey)
        }

        if(types.isEmpty()) {
            addTriple(
                rdf.createTriple(
                    rdf.createIRI(getIdentifier().toString()),
                    typeKey,
                    TypeIndex
                ),
                Int.MAX_VALUE
            )
            addTriple(
                rdf.createTriple(
                    rdf.createIRI(getIdentifier().toString()),
                    typeKey,
                    UnlistedDocument
                ),
                Int.MAX_VALUE
            )
        }
    }
}