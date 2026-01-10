# SolidAndroidClient

An Android library for connecting to Solid pods through the Android Solid Services app. This library provides a simple API for authentication, resource management, and data module operations without requiring direct authentication handling in your app.

## Overview

SolidAndroidClient acts as a client SDK that communicates with the Android Solid Services app via Android Inter-Process Communication (AIDL). The Android Solid Services app handles all authentication, token management, and direct communication with Solid pods, while your app uses this library to request operations.

### Architecture

```mermaid
graph LR
    App[Your App<br/>SolidAndroidClient SDK] -->|AIDL IPC| ASS[Android Solid Services<br/>Authentication & Resource Manager]
    ASS -->|HTTP/HTTPS| Pod[Solid Pod<br/>User Data Storage]
    
    subgraph AppComponents[App Components]
        SignIn[SolidSignInClient]
        Resource[SolidResourceClient]
        Contacts[SolidContactsDataModule]
    end
    
    subgraph ASSServices[Android Solid Services]
        AuthService[ASSAuthenticatorService]
        ResourceService[ASSResourceService]
        DataModuleService[SolidDataModulesService]
    end
    
    SignIn -->|bindService| AuthService
    Resource -->|bindService| ResourceService
    Contacts -->|bindService| DataModuleService
    
    AuthService -->|OIDC/OAuth| Pod
    ResourceService -->|CRUD Operations| Pod
    DataModuleService -->|Data Module APIs| Pod
```

**Data Flow:**
1. Your app initializes SolidAndroidClient SDK
2. SDK binds to Android Solid Services via AIDL
3. Android Solid Services handles authentication and token management
4. Resource operations are proxied through Android Solid Services
5. Android Solid Services communicates with Solid pod via HTTP/HTTPS

### Key Concepts

- **WebId**: A URI that identifies a user on the Solid network and contains links to their storage locations
- **RDF Resources**: Resources that contain structured data in RDF format (JSON-LD, Turtle, RDF/XML, N-Triples)
- **Non-RDF Resources**: Binary files or non-structured data
- **Containers**: Directories in Solid pods that can contain resources and other containers
- **Android Solid Services**: A companion app that must be installed on the device to handle authentication and resource operations
- **AIDL (Android Interface Definition Language)**: Used for inter-process communication between your app and Android Solid Services

## Prerequisites

1. **Android Solid Services app** must be installed on the device
2. **Minimum SDK**: API 26 (Android 8.0)
3. **Target SDK**: API 35 or higher recommended
4. **Kotlin**: The library is written in Kotlin and works best with Kotlin projects

## Getting Started

### Dependencies

Add the library to your `build.gradle.kts`:

```kotlin
dependencies {
    // If using published version
    implementation("com.pondersource.solidandroidclient:solidandroidclient:0.2.0")
    
    // Or if using local project
    implementation(project(":SolidAndroidClient"))
    
    // Required dependencies (transitively included)
    // - androidx.appcompat
    // - kotlinx.coroutines
    // - Shared module (RDF handling, WebId, etc.)
}
```

### AndroidManifest.xml Configuration

Add the following to your `AndroidManifest.xml`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    
    <!-- Internet permission (required for Solid pod communication) -->
    <uses-permission android:name="android.permission.INTERNET" />
    
    <!-- Required: Query for Android Solid Services package -->
    <queries>
        <package android:name="com.pondersource.androidsolidservices" />
    </queries>
    
    <application>
        <!-- Your app components -->
    </application>
</manifest>
```

**Important**: The `<queries>` section is required for Android 11+ (API 30+) to allow your app to discover and connect to the Android Solid Services app.

### Basic Setup

```kotlin
import com.pondersource.solidandroidclient.sdk.Solid
import com.pondersource.solidandroidclient.sdk.SolidSignInClient
import com.pondersource.solidandroidclient.sdk.SolidResourceClient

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
                    // Service is connected, ready to use
                    Log.d(TAG, "Android Solid Services connected")
                }
            }
        }
    }
}
```

## Quick Start Example

Here's a minimal example of uploading data to a Solid pod:

```kotlin
// 1. Check if user is logged in
try {
    signInClient.checkConnectionWithASS {
        val account = signInClient.getAccount()
        if (account != null) {
            // 2. Get WebId to find storage location
            resourceClient.getWebId(object : SolidResourceCallback<WebId> {
                override fun onResult(webId: WebId) {
                    val storageUrl = webId.getStorages()[0].toString()
                    
                    // 3. Create and upload a resource
                    val resource = MyResource(
                        "$storageUrl/private/data.jsonld",
                        jsonLdContent
                    )
                    
                    resourceClient.create(resource, object : SolidResourceCallback<MyResource> {
                        override fun onResult(result: MyResource) {
                            Log.d(TAG, "Resource created: ${result.getIdentifier()}")
                        }
                        
                        override fun onError(exception: SolidException.SolidResourceException) {
                            Log.e(TAG, "Error: ${exception.message}")
                        }
                    })
                }
                
                override fun onError(exception: SolidException.SolidResourceException) {
                    Log.e(TAG, "Error getting WebId: ${exception.message}")
                }
            })
        }
    }
} catch (e: SolidNotLoggedInException) {
    // User needs to log in first
    signInClient.requestLogin { granted, exception ->
        if (granted == true) {
            // Retry the operation
        }
    }
}
```

## Documentation

- **[API Reference](docs/API.md)** - Complete API documentation for all classes and methods
- **[Examples](docs/EXAMPLES.md)** - Comprehensive code examples and usage patterns
- **[Troubleshooting](docs/TROUBLESHOOTING.md)** - Common issues and solutions

## Main Components

### SolidSignInClient
Handles user authentication and authorization with Android Solid Services.

**Key Methods:**
- `requestLogin()` - Request user to log in
- `getAccount()` - Get current account if authorized
- `disconnectFromSolid()` - Logout user
- `authServiceConnectionState()` - Monitor connection state

### SolidResourceClient
Manages CRUD operations on Solid pod resources.

**Key Methods:**
- `getWebId()` - Get user's WebId
- `create()` - Create new resources
- `read()` - Read existing resources
- `update()` - Update existing resources
- `delete()` - Delete resources
- `resourceServiceConnectionState()` - Monitor connection state

### SolidContactsDataModule
Specialized module for managing contacts in Solid pods.

**Key Methods:**
- `getAddressBooks()` - Get all address books
- `createAddressBook()` - Create new address book
- `getFullContact()` - Get contact details
- `createContact()` - Create new contact

## Supported RDF Formats

The library supports multiple RDF serialization formats:

- **JSON-LD** (`application/ld+json`) - Default format
- **Turtle** (`text/turtle`) - Human-readable RDF format
- **RDF/XML** (`application/rdf+xml`) - XML-based RDF format
- **N-Triples** (`application/n-triples`) - Line-based RDF format

Format selection is automatic based on Content-Type headers, or you can specify it when creating resources.

## Error Handling

The library uses a sealed exception hierarchy for type-safe error handling:

```kotlin
try {
    // Operation
} catch (e: SolidAppNotFoundException) {
    // Android Solid Services not installed
} catch (e: SolidNotLoggedInException) {
    // User not logged in
} catch (e: SolidServiceConnectionException) {
    // Service connection failed
} catch (e: SolidException.SolidResourceException) {
    // Resource operation error
    when (e) {
        is SolidResourceException.NotPermissionException -> {
            // Permission denied
        }
        is SolidResourceException.NullWebIdException -> {
            // WebId missing
        }
        // ... other resource exceptions
    }
}
```

See [API Reference](docs/API.md) for complete exception documentation.

## Best Practices

1. **Always check connection state** before performing operations
2. **Handle exceptions gracefully** with user-friendly error messages
3. **Use coroutines** for async operations instead of callbacks where possible
4. **Monitor connection state** with Flow to react to service disconnections
5. **Implement proper error handling** for all operations
6. **Choose appropriate RDF formats** based on your use case (JSON-LD for compatibility, Turtle for readability)

## License

MIT License - See LICENSE file for details

## Additional Resources

- [Android Solid Services App](https://github.com/pondersource/Android-Solid-Services)
- [Solid Protocol Specification](https://solidproject.org/TR/protocol)
- [RDF Format Specifications](https://www.w3.org/standards/techs/rdf)
- [Example Project: WaterTracking](https://github.com/your-repo/WaterTracking)

## Support

For issues, questions, or contributions, please visit the [GitHub repository](https://github.com/pondersource/Android-Solid-Services).

