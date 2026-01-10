# Code Examples

Comprehensive code examples for using SolidAndroidClient in your Android app.

## Table of Contents

- [Basic Setup](#basic-setup)
- [Authentication Flow](#authentication-flow)
- [Reading Resources](#reading-resources)
- [Creating Resources](#creating-resources)
- [Updating Resources](#updating-resources)
- [Deleting Resources](#deleting-resources)
- [Working with WebId](#working-with-webid)
- [Custom Resource Classes](#custom-resource-classes)
- [Coroutine Integration](#coroutine-integration)
- [Complete Example: Data Upload](#complete-example-data-upload)
- [Contacts Module Usage](#contacts-module-usage)

## Basic Setup

### Initialize Clients

```kotlin
import com.pondersource.solidandroidclient.sdk.Solid
import com.pondersource.solidandroidclient.sdk.SolidSignInClient
import com.pondersource.solidandroidclient.sdk.SolidResourceClient
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var signInClient: SolidSignInClient
    private lateinit var resourceClient: SolidResourceClient
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Initialize clients
        signInClient = Solid.getSignInClient(this)
        resourceClient = Solid.getResourceClient(this)
        
        // Monitor connection state
        lifecycleScope.launch {
            resourceClient.resourceServiceConnectionState().collect { isConnected ->
                if (isConnected) {
                    Log.d(TAG, "Connected to Android Solid Services")
                    // Ready to perform operations
                } else {
                    Log.d(TAG, "Disconnected from Android Solid Services")
                }
            }
        }
    }
}
```

### Wait for Connection

```kotlin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

suspend fun waitForConnection(timeoutMs: Long = 5000): Boolean {
    return withTimeoutOrNull(timeoutMs) {
        resourceClient.resourceServiceConnectionState().first { it == true }
    } ?: false
}

// Usage
lifecycleScope.launch {
    val connected = waitForConnection()
    if (connected) {
        // Proceed with operations
    } else {
        // Handle timeout
    }
}
```

## Authentication Flow

### Check Login Status

```kotlin
fun checkLoginStatus() {
    try {
        signInClient.checkConnectionWithASS {
            val account = signInClient.getAccount()
            if (account != null) {
                Log.d(TAG, "User is logged in and app is authorized")
                // Proceed with operations
            } else {
                Log.d(TAG, "App is not authorized")
                // Request authorization
            }
        }
    } catch (e: SolidAppNotFoundException) {
        // Show message to install Android Solid Services
        showError("Please install Android Solid Services app")
    } catch (e: SolidNotLoggedInException) {
        // Request login
        requestLogin()
    } catch (e: SolidServiceConnectionException) {
        // Retry connection
        showError("Connection failed. Please try again.")
    }
}
```

### Request Login

```kotlin
fun requestLogin() {
    signInClient.requestLogin { granted, exception ->
        when {
            granted == true -> {
                Log.d(TAG, "Login successful")
                // User logged in, proceed with operations
                checkLoginStatus()
            }
            granted == false -> {
                Log.d(TAG, "Login denied by user")
                // User denied login
                showError("Login required to use this feature")
            }
            exception != null -> {
                Log.e(TAG, "Login error: ${exception.message}")
                // Handle error
                when (exception) {
                    is SolidAppNotFoundException -> {
                        showError("Please install Android Solid Services app")
                    }
                    is SolidServiceConnectionException -> {
                        showError("Connection failed. Please try again.")
                    }
                    else -> {
                        showError("Login failed: ${exception.message}")
                    }
                }
            }
        }
    }
}
```

### Using SignInButton Widget

```xml
<!-- In your layout XML -->
<com.pondersource.solidandroidclient.sdk.ui.SignInButton
    android:id="@+id/signInButton"
    android:layout_width="wrap_content"
    android:layout_height="wrap_content"
    android:layout_centerInParent="true" />
```

```kotlin
val signInButton = findViewById<SignInButton>(R.id.signInButton)
signInButton.setOnClickListener {
    requestLogin()
}
```

### Logout

```kotlin
fun logout() {
    signInClient.disconnectFromSolid { success ->
        if (success) {
            Log.d(TAG, "Logout successful")
            // Update UI
        } else {
            Log.e(TAG, "Logout failed")
        }
    }
}
```

## Reading Resources

### Read WebId

```kotlin
fun getWebId() {
    resourceClient.getWebId(object : SolidResourceCallback<WebId> {
        override fun onResult(webId: WebId) {
            val storages = webId.getStorages()
            if (storages.isNotEmpty()) {
                val storageUrl = storages[0].toString()
                Log.d(TAG, "Storage URL: $storageUrl")
                // Use storage URL for operations
            } else {
                Log.e(TAG, "No storage found in WebId")
            }
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error getting WebId: ${exception.message}")
            when (exception) {
                is SolidResourceException.NullWebIdException -> {
                    showError("WebId not found. Please check your Solid pod configuration.")
                }
                is SolidResourceException.NotPermissionException -> {
                    showError("Permission denied. Please authorize this app.")
                }
                else -> {
                    showError("Failed to get WebId: ${exception.message}")
                }
            }
        }
    })
}
```

### Read Custom RDF Resource

```kotlin
// Define your resource class
class MyDataResource(
    identifier: URI,
    mediaType: RdfMediaType,
    dataset: RdfDataset?,
    headers: Headers?
) : RDFSource(identifier, mediaType, dataset, headers) {
    // Convenience constructor
    constructor(url: String, jsonLdContent: String) : this(
        URI.create(url),
        RdfMediaType.JSON_LD,
        // Parse JSON-LD to RdfDataset here
        null,
        Headers.headersOf()
    )
}

// Read the resource
fun readMyResource(resourceUrl: String) {
    resourceClient.read(
        resourceUrl,
        MyDataResource::class.java,
        object : SolidResourceCallback<MyDataResource> {
            override fun onResult(resource: MyDataResource) {
                Log.d(TAG, "Resource read: ${resource.getIdentifier()}")
                // Use resource data
            }
            
            override fun onError(exception: SolidException.SolidResourceException) {
                Log.e(TAG, "Error reading resource: ${exception.message}")
                // Handle error
            }
        }
    )
}
```

### Read Non-RDF Resource (Binary File)

```kotlin
import com.pondersource.shared.NonRDFSource
import java.io.InputStream

fun readImage(imageUrl: String) {
    resourceClient.read(
        imageUrl,
        NonRDFSource::class.java,
        object : SolidResourceCallback<NonRDFSource> {
            override fun onResult(resource: NonRDFSource) {
                val imageStream: InputStream = resource.getEntity()
                val contentType = resource.getContentType()
                Log.d(TAG, "Image read: $contentType")
                // Process image stream
            }
            
            override fun onError(exception: SolidException.SolidResourceException) {
                Log.e(TAG, "Error reading image: ${exception.message}")
            }
        }
    )
}
```

## Creating Resources

### Create RDF Resource with JSON-LD

```kotlin
import com.apicatalog.jsonld.JsonLd
import com.apicatalog.jsonld.JsonLdOptions
import com.apicatalog.jsonld.document.JsonDocument
import com.pondersource.shared.RdfMediaType

class HydrationResource(
    identifier: URI,
    mediaType: RdfMediaType,
    dataset: RdfDataset?,
    headers: Headers?
) : RDFSource(identifier, mediaType, dataset, headers) {
    // Primary constructor for reflection-based instantiation
    constructor(
        url: String,
        jsonLdContent: String
    ) : this(
        identifier = URI.create(url),
        mediaType = RdfMediaType.JSON_LD,
        dataset = try {
            JsonLd.toRdf(JsonDocument.of(jsonLdContent.byteInputStream()))
                .options(JsonLdOptions().apply { isRdfStar = true })
                .get()
        } catch (e: Exception) {
            null
        },
        headers = Headers.headersOf()
    )
}

fun createHydrationRecord(containerPath: String, data: String) {
    val fileName = "hydration_${System.currentTimeMillis()}.jsonld"
    val resourceUrl = "$containerPath$fileName"
    
    val resource = HydrationResource(resourceUrl, data)
    
    resourceClient.create(resource, object : SolidResourceCallback<HydrationResource> {
        override fun onResult(result: HydrationResource) {
            Log.d(TAG, "Resource created: ${result.getIdentifier()}")
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error creating resource: ${exception.message}")
        }
    })
}
```

### Create RDF Resource with Turtle Format

```kotlin
class MyTurtleResource(
    identifier: URI,
    mediaType: RdfMediaType,
    dataset: RdfDataset?,
    headers: Headers?
) : RDFSource(identifier, mediaType, dataset, headers) {
    constructor(url: String, turtleContent: String) : this(
        URI.create(url),
        RdfMediaType.TURTLE, // Use Turtle format
        // Parse Turtle to RdfDataset
        null,
        Headers.headersOf()
    )
}

fun createTurtleResource(containerPath: String, turtleData: String) {
    val fileName = "data_${System.currentTimeMillis()}.ttl"
    val resourceUrl = "$containerPath$fileName"
    
    val resource = MyTurtleResource(resourceUrl, turtleData)
    
    resourceClient.create(resource, object : SolidResourceCallback<MyTurtleResource> {
        override fun onResult(result: MyTurtleResource) {
            Log.d(TAG, "Turtle resource created: ${result.getIdentifier()}")
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error: ${exception.message}")
        }
    })
}
```

### Create Non-RDF Resource (Binary File)

```kotlin
import java.io.FileInputStream

fun uploadImage(imagePath: String, targetUrl: String) {
    val imageFile = File(imagePath)
    val imageStream = FileInputStream(imageFile)
    
    val resource = NonRDFSource(
        URI.create(targetUrl),
        "image/jpeg", // Content type
        Headers.headersOf(),
        imageStream
    )
    
    resourceClient.create(resource, object : SolidResourceCallback<NonRDFSource> {
        override fun onResult(result: NonRDFSource) {
            Log.d(TAG, "Image uploaded: ${result.getIdentifier()}")
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error uploading image: ${exception.message}")
        }
    })
}
```

## Updating Resources

### Update RDF Resource

```kotlin
fun updateResource(existingResource: MyDataResource, updatedData: String) {
    // Create updated resource with new data
    val updatedResource = MyDataResource(
        existingResource.getIdentifier().toString(),
        updatedData
    )
    
    resourceClient.update(updatedResource, object : SolidResourceCallback<MyDataResource> {
        override fun onResult(result: MyDataResource) {
            Log.d(TAG, "Resource updated: ${result.getIdentifier()}")
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error updating resource: ${exception.message}")
        }
    })
}
```

## Deleting Resources

### Delete Resource

```kotlin
fun deleteResource(resource: MyDataResource) {
    resourceClient.delete(resource, object : SolidResourceCallback<MyDataResource> {
        override fun onResult(result: MyDataResource) {
            Log.d(TAG, "Resource deleted: ${result.getIdentifier()}")
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error deleting resource: ${exception.message}")
        }
    })
}
```

## Working with WebId

### Get Storage URLs

```kotlin
fun getStorageInfo() {
    resourceClient.getWebId(object : SolidResourceCallback<WebId> {
        override fun onResult(webId: WebId) {
            val storages = webId.getStorages()
            
            if (storages.isNotEmpty()) {
                val primaryStorage = storages[0].toString()
                Log.d(TAG, "Primary storage: $primaryStorage")
                
                // Use storage URL for operations
                val privatePath = "$primaryStorage/private/"
                val publicPath = "$primaryStorage/public/"
                
                // Create resources in private or public folders
            } else {
                Log.e(TAG, "No storage found")
            }
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            Log.e(TAG, "Error: ${exception.message}")
        }
    })
}
```

## Custom Resource Classes

### Complete Custom Resource Example

```kotlin
import com.apicatalog.jsonld.JsonLd
import com.apicatalog.jsonld.JsonLdOptions
import com.apicatalog.jsonld.document.JsonDocument
import com.pondersource.shared.RDFSource
import com.pondersource.shared.RdfMediaType
import com.pondersource.shared.RdfFormat
import com.apicatalog.rdf.RdfDataset
import okhttp3.Headers
import java.net.URI

class MyCustomResource(
    // Primary constructor - required for reflection-based instantiation
    identifier: URI,
    mediaType: RdfMediaType,
    dataset: RdfDataset?,
    headers: Headers?
) : RDFSource(identifier, mediaType, dataset, headers) {
    
    // Convenience constructor for creating from JSON-LD string
    constructor(url: String, jsonLdContent: String) : this(
        identifier = URI.create(url),
        mediaType = RdfMediaType.JSON_LD,
        dataset = try {
            JsonLd.toRdf(JsonDocument.of(jsonLdContent.byteInputStream()))
                .options(JsonLdOptions().apply { isRdfStar = true })
                .get()
        } catch (e: Exception) {
            null
        },
        headers = Headers.headersOf()
    )
    
    // Helper methods to access data
    fun getData(): String? {
        // Extract data from dataset
        return null
    }
}

// Usage
val jsonLd = """
{
  "@context": "https://schema.org",
  "@type": "Thing",
  "name": "Example"
}
""".trimIndent()

val resource = MyCustomResource("https://pod.example.org/data.jsonld", jsonLd)
resourceClient.create(resource, object : SolidResourceCallback<MyCustomResource> {
    override fun onResult(result: MyCustomResource) {
        // Success
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Error
    }
})
```

## Coroutine Integration

### Convert Callbacks to Suspend Functions

```kotlin
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun getWebIdSuspend(): WebId = suspendCancellableCoroutine { continuation ->
    resourceClient.getWebId(object : SolidResourceCallback<WebId> {
        override fun onResult(webId: WebId) {
            continuation.resume(webId)
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            continuation.resumeWithException(exception)
        }
    })
}

suspend fun createResourceSuspend(resource: MyResource): MyResource = 
    suspendCancellableCoroutine { continuation ->
        resourceClient.create(resource, object : SolidResourceCallback<MyResource> {
            override fun onResult(result: MyResource) {
                continuation.resume(result)
            }
            
            override fun onError(exception: SolidException.SolidResourceException) {
                continuation.resumeWithException(exception)
            }
        })
    }

// Usage in coroutine
lifecycleScope.launch {
    try {
        val webId = getWebIdSuspend()
        val storageUrl = webId.getStorages()[0].toString()
        
        val resource = MyResource("$storageUrl/private/data.jsonld", jsonData)
        val created = createResourceSuspend(resource)
        
        Log.d(TAG, "Resource created: ${created.getIdentifier()}")
    } catch (e: SolidException.SolidResourceException) {
        Log.e(TAG, "Error: ${e.message}")
    }
}
```

### Wait for Connection with Coroutines

```kotlin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

suspend fun waitForConnection(timeoutMs: Long = 5000): Boolean {
    return withTimeoutOrNull(timeoutMs) {
        resourceClient.resourceServiceConnectionState().first { it == true }
    } ?: false
}

// Usage
lifecycleScope.launch {
    val connected = waitForConnection()
    if (connected) {
        // Proceed with operations
    } else {
        // Handle timeout
        showError("Connection timeout. Please ensure Android Solid Services is running.")
    }
}
```

## Complete Example: Data Upload

This example shows a complete data upload flow with error handling and connection management.

```kotlin
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class DataRepository(private val context: Context) {
    private val resourceClient = Solid.getResourceClient(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    
    suspend fun uploadData(
        data: String,
        containerPath: String
    ): Result<Unit> = suspendCancellableCoroutine { continuation ->
        scope.launch {
            try {
                // 1. Wait for connection
                val connected = withTimeoutOrNull(5000) {
                    resourceClient.resourceServiceConnectionState().first { it == true }
                } ?: false
                
                if (!connected) {
                    continuation.resume(Result.failure(
                        Exception("Service not connected")
                    ))
                    return@launch
                }
                
                // 2. Get WebId to determine storage
                resourceClient.getWebId(object : SolidResourceCallback<WebId> {
                    override fun onResult(webId: WebId) {
                        val storages = webId.getStorages()
                        if (storages.isEmpty()) {
                            continuation.resume(Result.failure(
                                Exception("No storage found")
                            ))
                            return
                        }
                        
                        val storageUrl = storages[0].toString().trimEnd('/')
                        val fullPath = "$storageUrl$containerPath"
                        
                        // 3. Create resource
                        val fileName = "data_${System.currentTimeMillis()}.jsonld"
                        val resourceUrl = "$fullPath$fileName"
                        
                        val resource = MyResource(resourceUrl, data)
                        
                        resourceClient.create(resource, object : SolidResourceCallback<MyResource> {
                            override fun onResult(result: MyResource) {
                                continuation.resume(Result.success(Unit))
                            }
                            
                            override fun onError(exception: SolidException.SolidResourceException) {
                                continuation.resume(Result.failure(exception))
                            }
                        })
                    }
                    
                    override fun onError(exception: SolidException.SolidResourceException) {
                        continuation.resume(Result.failure(exception))
                    }
                })
            } catch (e: Exception) {
                continuation.resume(Result.failure(e))
            }
        }
    }
}

// Usage
lifecycleScope.launch {
    val result = dataRepository.uploadData(jsonData, "/private/myapp/")
    result.fold(
        onSuccess = {
            Log.d(TAG, "Upload successful")
        },
        onFailure = { error ->
            Log.e(TAG, "Upload failed: ${error.message}")
        }
    )
}
```

## Contacts Module Usage

### Get Address Books

```kotlin
val contactsModule = Solid.getContactsDataModule(context)

lifecycleScope.launch {
    try {
        val addressBooks = contactsModule.getAddressBooks()
        addressBooks?.addressBooks?.forEach { addressBook ->
            Log.d(TAG, "Address book: ${addressBook.title}")
        }
    } catch (e: SolidServiceConnectionException) {
        Log.e(TAG, "Service not connected")
    }
}
```

### Create Contact

```kotlin
lifecycleScope.launch {
    val addressBookUri = "https://pod.example.org/contacts/addressbook.ttl"
    
    val newContact = NewContact(
        name = "John Doe",
        phoneNumbers = listOf("+1234567890"),
        emailAddresses = listOf("john@example.com")
    )
    
    val contact = contactsModule.createNewContact(
        addressBookUri = addressBookUri,
        newContact = newContact
    )
    
    contact?.let {
        Log.d(TAG, "Contact created: ${it.uri}")
    }
}
```

### Update Contact

```kotlin
lifecycleScope.launch {
    val contactUri = "https://pod.example.org/contacts/contact123.ttl"
    
    // Rename contact
    val updated = contactsModule.renameContact(
        contactUri = contactUri,
        newName = "Jane Doe"
    )
    
    // Add phone number
    val withPhone = contactsModule.addNewPhoneNumber(
        contactUri = contactUri,
        newPhoneNumber = "+0987654321"
    )
    
    // Add email
    val withEmail = contactsModule.addNewEmailAddress(
        contactUri = contactUri,
        newEmailAddress = "jane@example.com"
    )
}
```

### Delete Contact

```kotlin
lifecycleScope.launch {
    val contactUri = "https://pod.example.org/contacts/contact123.ttl"
    
    val deleted = contactsModule.deleteContact(contactUri)
    if (deleted != null) {
        Log.d(TAG, "Contact deleted")
    }
}
```

## Error Handling Patterns

### Comprehensive Error Handling

```kotlin
fun handleSolidOperation(operation: () -> Unit) {
    try {
        operation()
    } catch (e: SolidAppNotFoundException) {
        showError("Please install Android Solid Services app from the Play Store")
    } catch (e: SolidNotLoggedInException) {
        showError("Please log in to your Solid account")
        requestLogin()
    } catch (e: SolidServiceConnectionException) {
        showError("Connection failed. Please try again.")
        // Retry logic
    } catch (e: SolidException.SolidResourceException) {
        when (e) {
            is SolidResourceException.NotPermissionException -> {
                showError("Permission denied. Please authorize this app in Android Solid Services.")
            }
            is SolidResourceException.NullWebIdException -> {
                showError("WebId not found. Please check your Solid pod configuration.")
            }
            is SolidResourceException.NotSupportedClassException -> {
                showError("Resource type not supported.")
            }
            else -> {
                showError("Error: ${e.message}")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Unexpected error", e)
        showError("An unexpected error occurred")
    }
}
```

