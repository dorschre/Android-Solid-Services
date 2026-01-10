package com.pondersource.shared.resource

import com.apicatalog.jsonld.http.media.MediaType as ApicatalogMediaType
import com.apicatalog.rdf.RdfDataset
import com.pondersource.shared.RDFSource
import com.pondersource.shared.RdfMediaType
import okhttp3.Headers
import java.net.URI

open class SolidRDFSource: RDFSource, SolidResources {

    //TODO("Add metadata")

    constructor(
        identifier: URI
    ): this (identifier, null)

    constructor(
        identifier: URI,
        dataset: RdfDataset?
    ) : this(identifier, dataset, null)

    constructor(
        identifier: URI,
        dataset: RdfDataset?,
        headers: Headers?
    ) : this(identifier, RdfMediaType.JSON_LD, dataset, headers)

    constructor(
        identifier: URI,
        mediaType: RdfMediaType,
        dataset: RdfDataset?,
        headers: Headers?
    ) : super(identifier, mediaType, dataset, headers)
    
    // Compatibility constructor for old MediaType
    constructor(
        identifier: URI,
        mediaType: ApicatalogMediaType,
        dataset: RdfDataset?,
        headers: Headers?
    ) : super(identifier, mediaType, dataset, headers)
}