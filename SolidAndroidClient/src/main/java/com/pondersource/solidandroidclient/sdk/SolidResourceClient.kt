package com.pondersource.solidandroidclient.sdk

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import com.apicatalog.jsonld.http.media.MediaType as ApicatalogMediaType
import com.apicatalog.rdf.RdfDataset
import com.pondersource.shared.RdfMediaType
import com.pondersource.shared.util.RdfSerializer
import com.pondersource.shared.NonRDFSource
import com.pondersource.shared.RDFSource
import com.pondersource.shared.data.webid.WebId
import com.pondersource.shared.resource.Resource
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_CRUD_SERVICE
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_PACKAGE_NAME
import com.pondersource.solidandroidclient.IASSNonRdfResourceCallback
import com.pondersource.solidandroidclient.IASSRdfResourceCallback
import com.pondersource.solidandroidclient.IASSResourceService
import com.pondersource.solidandroidclient.sdk.SolidException.SolidResourceException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Headers
import java.io.InputStream
import java.net.URI

class SolidResourceClient {

    companion object {
        private const val TAG = "SolidResourceClient"
        @Volatile
        private lateinit var INSTANCE: SolidResourceClient

        fun getInstance(
            context: Context,
            hasInstalledAndroidSolidServices: () -> Boolean
        ): SolidResourceClient {
            return if (Companion::INSTANCE.isInitialized) {
                INSTANCE
            } else {
                INSTANCE = SolidResourceClient(context, hasInstalledAndroidSolidServices)
                INSTANCE
            }
        }
    }

    private var iASSAuthService: IASSResourceService? = null
    private val connectionFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private val hasInstalledAndroidSolidServices: () -> Boolean
    private lateinit var appContext: Context
    private lateinit var bindIntent: Intent
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            Log.d(TAG, "Resource service connected: $className")
            iASSAuthService = IASSResourceService.Stub.asInterface(service)
            connectionFlow.value = true
            Log.d(TAG, "Resource service connection flow set to true")
        }

        override fun onServiceDisconnected(className: ComponentName) {
            Log.w(TAG, "Resource service disconnected: $className — will re-bind when service restarts")
            iASSAuthService = null
            connectionFlow.value = false
        }
    }

    private constructor(
        context: Context,
        hasInstalledAndroidSolidServices: () -> Boolean
    ) {
        this.appContext = context.applicationContext
        this.hasInstalledAndroidSolidServices = hasInstalledAndroidSolidServices
        this.bindIntent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_CRUD_SERVICE
            )
        }
        bind()
    }

    private fun bind() {
        Log.d(TAG, "Attempting to bind to resource service: package=$ANDROID_SOLID_SERVICES_PACKAGE_NAME, service=$ANDROID_SOLID_SERVICES_CRUD_SERVICE")
        val bound = appContext.bindService(bindIntent, serviceConnection, Context.BIND_AUTO_CREATE)
        Log.d(TAG, "bindService() result: $bound")
        if (!bound) {
            Log.e(TAG, "bindService() returned false — ASS resource service not found or not exported")
        }
    }

    private fun checkIfAppIsInstalled() {
        val isInstalled = hasInstalledAndroidSolidServices()
        Log.d(TAG, "checkIfAppIsInstalled: $isInstalled")
        if (!isInstalled) {
            Log.e(TAG, "Android Solid Services app is not installed")
            throw SolidException.SolidAppNotFoundException()
        }
    }

    private fun checkServiceConnection() {
        val isConnected = iASSAuthService != null
        val connectionState = connectionFlow.value
        Log.d(TAG, "checkServiceConnection: service=${if (isConnected) "not null" else "null"}, flowState=$connectionState")
        if (iASSAuthService == null) {
            Log.e(TAG, "Resource service is not connected")
            throw SolidException.SolidServiceConnectionException()
        }
    }

    fun resourceServiceConnectionState(): Flow<Boolean> {
        Log.d(TAG, "resourceServiceConnectionState() called, current state: ${connectionFlow.value}")
        return connectionFlow
    }

    private fun checkBasicConditions() {
        Log.d(TAG, "checkBasicConditions() called")
        checkIfAppIsInstalled()
        checkServiceConnection()
        Log.d(TAG, "All basic conditions passed")
    }

    fun getWebId(
        callback: SolidResourceCallback<WebId>
    ) {
        checkBasicConditions()

        iASSAuthService!!.getWebId(object: IASSRdfResourceCallback.Stub() {
            override fun onResult(webIdResult: RDFSource) {
                val contentType = webIdResult.getContentType()
                val dataSet = RdfSerializer.deserialize(webIdResult.getEntity(), contentType)
                val rdfMediaType = RdfMediaType.of(contentType)
                val returnValue = try {
                    WebId::class.java.getConstructor(
                        URI::class.java,
                        RdfMediaType::class.java,
                        RdfDataset::class.java,
                    ).newInstance(
                        webIdResult.getIdentifier(),
                        rdfMediaType,
                        dataSet,
                    )
                } catch (e: NoSuchMethodException) {
                    // Fallback to old MediaType constructor for backward compatibility
                    WebId::class.java.getConstructor(
                        URI::class.java,
                        ApicatalogMediaType::class.java,
                        RdfDataset::class.java,
                    ).newInstance(
                        webIdResult.getIdentifier(),
                        ApicatalogMediaType.of(contentType),
                        dataSet,
                    )
                }
                callback.onResult(returnValue)
            }

            override fun onError(errorCode: Int, errorMessage: String) {
                callback.onError(handleSolidResourceException(errorCode, errorMessage))
            }
        })
    }

    fun <T: Resource> create(
        resource: T,
        callback: SolidResourceCallback<T>
    ) {
        checkBasicConditions()

        if (resource is RDFSource) {
            iASSAuthService!!.createRdf(resource, object: IASSRdfResourceCallback.Stub() {
                override fun onResult(result: RDFSource) {
                    if (resource::class.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val contentType = result.getContentType()
                        val dataSet = RdfSerializer.deserialize(result.getEntity(), contentType)
                        val rdfMediaType = RdfMediaType.of(contentType)
                        val returnValue = try {
                            resource::class.java.getConstructor(
                                URI::class.java,
                                RdfMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                rdfMediaType,
                                dataSet,
                                result.getHeaders()
                            )
                        } catch (e: NoSuchMethodException) {
                            // Fallback to old MediaType constructor for backward compatibility
                            resource::class.java.getConstructor(
                                URI::class.java,
                                ApicatalogMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                ApicatalogMediaType.of(contentType),
                                dataSet,
                                result.getHeaders()
                            )
                        }
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }

            })
        } else if (resource is NonRDFSource) {
            iASSAuthService!!.create(resource, object: IASSNonRdfResourceCallback.Stub() {
                override fun onResult(result: NonRDFSource) {
                    if (resource::class.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val returnValue = resource::class.java
                            .getConstructor(
                                URI::class.java,
                                String::class.java,
                                Headers::class.java,
                                InputStream::class.java
                            )
                            .newInstance(
                                result.getIdentifier(),
                                result.getContentType(),
                                result.getHeaders(),
                                result.getEntity()
                            )
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }
            })
        } else {
            throw SolidResourceException.NotSupportedClassException("Objects which are RDFSource or NonRDFSource or inherited from them can be created.")
        }
    }

    fun <T: Resource> read(
        resourceUrl: String,
        clazz: Class<T>,
        callback: SolidResourceCallback<T>
    ) {
        checkBasicConditions()

        if (RDFSource::class.java.isAssignableFrom(clazz)) {
            iASSAuthService!!.readRdf(resourceUrl, object: IASSRdfResourceCallback.Stub() {
                override fun onResult(result: RDFSource) {
                    if (clazz.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val contentType = result.getContentType()
                        val dataSet = RdfSerializer.deserialize(result.getEntity(), contentType)
                        val rdfMediaType = RdfMediaType.of(contentType)
                        val returnValue = try {
                            clazz.getConstructor(
                                URI::class.java,
                                RdfMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                rdfMediaType,
                                dataSet,
                                result.getHeaders()
                            )
                        } catch (e: NoSuchMethodException) {
                            // Fallback to old MediaType constructor for backward compatibility
                            clazz.getConstructor(
                                URI::class.java,
                                ApicatalogMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                ApicatalogMediaType.of(contentType),
                                dataSet,
                                result.getHeaders()
                            )
                        }
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }

            })
        } else if (NonRDFSource::class.java.isAssignableFrom(clazz)) {
            iASSAuthService!!.read(resourceUrl, object: IASSNonRdfResourceCallback.Stub() {
                override fun onResult(result: NonRDFSource) {
                    if (clazz.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val returnValue = clazz
                            .getConstructor(
                                URI::class.java,
                                String::class.java,
                                Headers::class.java,
                                InputStream::class.java
                            )
                            .newInstance(
                                result.getIdentifier(),
                                result.getContentType(),
                                result.getHeaders(),
                                result.getEntity()
                            )
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }
            })
        } else {
            throw SolidResourceException.NotSupportedClassException("Objects which are RDFSource or NonRDFSource or inherited from them can be read.")
        }
    }

    fun <T: Resource> update(
        resource: T,
        callback: SolidResourceCallback<T>
    ) {
        checkBasicConditions()

        if (resource is RDFSource) {
            iASSAuthService!!.updateRdf(resource, object: IASSRdfResourceCallback.Stub() {
                override fun onResult(result: RDFSource) {
                    if (resource::class.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val contentType = result.getContentType()
                        val dataSet = RdfSerializer.deserialize(result.getEntity(), contentType)
                        val rdfMediaType = RdfMediaType.of(contentType)
                        val returnValue = try {
                            resource::class.java.getConstructor(
                                URI::class.java,
                                RdfMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                rdfMediaType,
                                dataSet,
                                result.getHeaders()
                            )
                        } catch (e: NoSuchMethodException) {
                            // Fallback to old MediaType constructor for backward compatibility
                            resource::class.java.getConstructor(
                                URI::class.java,
                                ApicatalogMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                ApicatalogMediaType.of(contentType),
                                dataSet,
                                result.getHeaders()
                            )
                        }
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }

            })
        } else if (resource is NonRDFSource) {
            iASSAuthService!!.update(resource, object: IASSNonRdfResourceCallback.Stub() {
                override fun onResult(result: NonRDFSource) {
                    if (resource::class.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val returnValue = resource::class.java
                            .getConstructor(
                                URI::class.java,
                                String::class.java,
                                Headers::class.java,
                                InputStream::class.java
                            )
                            .newInstance(
                                result.getIdentifier(),
                                result.getContentType(),
                                result.getHeaders(),
                                result.getEntity()
                            )
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }
            })
        } else {
            throw SolidResourceException.NotSupportedClassException("Objects which are RDFSource or NonRDFSource or inherited from them can be updated.")
        }
    }

    fun <T: Resource> delete(
        resource: T,
        callback: SolidResourceCallback<T>
    ) {
        checkBasicConditions()

        if (resource is RDFSource) {
            iASSAuthService!!.deleteRdf(resource, object: IASSRdfResourceCallback.Stub() {
                override fun onResult(result: RDFSource) {
                    if (resource::class.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val contentType = result.getContentType()
                        val dataSet = RdfSerializer.deserialize(result.getEntity(), contentType)
                        val rdfMediaType = RdfMediaType.of(contentType)
                        val returnValue = try {
                            resource::class.java.getConstructor(
                                URI::class.java,
                                RdfMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                rdfMediaType,
                                dataSet,
                                result.getHeaders()
                            )
                        } catch (e: NoSuchMethodException) {
                            // Fallback to old MediaType constructor for backward compatibility
                            resource::class.java.getConstructor(
                                URI::class.java,
                                ApicatalogMediaType::class.java,
                                RdfDataset::class.java,
                                Headers::class.java
                            ).newInstance(
                                result.getIdentifier(),
                                ApicatalogMediaType.of(contentType),
                                dataSet,
                                result.getHeaders()
                            )
                        }
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }

            })
        } else if (resource is NonRDFSource) {
            iASSAuthService!!.delete(resource, object: IASSNonRdfResourceCallback.Stub() {
                override fun onResult(result: NonRDFSource) {
                    if (resource::class.isInstance(result)) {
                        callback.onResult(result as T)
                    } else {
                        val returnValue = resource::class.java
                            .getConstructor(
                                URI::class.java,
                                String::class.java,
                                Headers::class.java,
                                InputStream::class.java
                            )
                            .newInstance(
                                result.getIdentifier(),
                                result.getContentType(),
                                result.getHeaders(),
                                result.getEntity()
                            )
                        callback.onResult(returnValue)
                    }
                }

                override fun onError(errorCode: Int, errorMessage: String) {
                    callback.onError(handleSolidResourceException(errorCode, errorMessage))
                }
            })
        } else {
            throw SolidResourceException.NotSupportedClassException("Objects which are RDFSource or NonRDFSource or inherited from them can be updated.")
        }
    }
}