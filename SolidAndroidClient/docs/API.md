# API Reference

Complete API documentation for SolidAndroidClient library.

## Table of Contents

- [Entry Points](#entry-points)
- [SolidSignInClient](#solidsigninclient)
- [SolidResourceClient](#solidresourceclient)
- [SolidContactsDataModule](#solidcontactsdatamodule)
- [Exception Handling](#exception-handling)
- [Callback Interfaces](#callback-interfaces)
- [Data Models](#data-models)

## Entry Points

### Solid

Main entry point for obtaining client instances.

**Location**: `com.pondersource.solidandroidclient.sdk.Solid`

#### Methods

##### `getSignInClient(context: Context): SolidSignInClient`

Returns a singleton instance of `SolidSignInClient` for authentication operations.

**Parameters:**
- `context: Context` - Application context

**Returns:** `SolidSignInClient` instance

**Example:**
```kotlin
val signInClient = Solid.getSignInClient(context)
```

##### `getResourceClient(context: Context): SolidResourceClient`

Returns a singleton instance of `SolidResourceClient` for resource operations.

**Parameters:**
- `context: Context` - Application context

**Returns:** `SolidResourceClient` instance

**Example:**
```kotlin
val resourceClient = Solid.getResourceClient(context)
```

##### `getContactsDataModule(context: Context): SolidContactsDataModule`

Returns a singleton instance of `SolidContactsDataModule` for contacts management.

**Parameters:**
- `context: Context` - Application context

**Returns:** `SolidContactsDataModule` instance

**Example:**
```kotlin
val contactsModule = Solid.getContactsDataModule(context)
```

## SolidSignInClient

Handles user authentication and authorization with Android Solid Services.

**Location**: `com.pondersource.solidandroidclient.sdk.SolidSignInClient`

### Methods

#### `authServiceConnectionState(): Flow<Boolean>`

Returns a Flow that emits the current connection state to the authentication service.

**Returns:** `Flow<Boolean>` - `true` when connected, `false` when disconnected

**Example:**
```kotlin
lifecycleScope.launch {
    signInClient.authServiceConnectionState().collect { isConnected ->
        if (isConnected) {
            // Service is connected
        }
    }
}
```

#### `checkConnectionWithASS(onContinue: () -> Unit)`

Verifies that Android Solid Services is installed, connected, and the user is logged in. Throws exceptions if any condition is not met.

**Parameters:**
- `onContinue: () -> Unit` - Callback executed if all checks pass

**Throws:**
- `SolidAppNotFoundException` - If Android Solid Services is not installed
- `SolidServiceConnectionException` - If service connection failed
- `SolidNotLoggedInException` - If user is not logged in

**Example:**
```kotlin
try {
    signInClient.checkConnectionWithASS {
        // All checks passed, proceed with operations
    }
} catch (e: SolidNotLoggedInException) {
    // User needs to log in
}
```

#### `getAccount(): SolidSignInAccount?`

Gets the current account if the user is logged in and the app is authorized.

**Returns:** `SolidSignInAccount?` - Account object if authorized, `null` otherwise

**Throws:**
- `SolidAppNotFoundException` - If Android Solid Services is not installed
- `SolidServiceConnectionException` - If service connection failed
- `SolidNotLoggedInException` - If user is not logged in

**Example:**
```kotlin
try {
    val account = signInClient.getAccount()
    if (account != null) {
        // App is authorized
    }
} catch (e: SolidNotLoggedInException) {
    // User not logged in
}
```

#### `requestLogin(callback: (Boolean?, SolidException?) -> Unit)`

Requests the user to log in to Android Solid Services. This will open the Android Solid Services app if the user is not logged in.

**Parameters:**
- `callback: (Boolean?, SolidException?) -> Unit` - Callback with result
  - First parameter: `Boolean?` - `true` if login granted, `false` if denied, `null` on error
  - Second parameter: `SolidException?` - Exception if error occurred

**Example:**
```kotlin
signInClient.requestLogin { granted, exception ->
    when {
        granted == true -> {
            // Login successful
        }
        granted == false -> {
            // Login denied by user
        }
        exception != null -> {
            // Error occurred
        }
    }
}
```

#### `disconnectFromSolid(callback: (Boolean) -> Unit)`

Logs out the user from Android Solid Services.

**Parameters:**
- `callback: (Boolean) -> Unit` - Callback with result (`true` if successful)

**Example:**
```kotlin
signInClient.disconnectFromSolid { success ->
    if (success) {
        // Logout successful
    }
}
```

### UI Components

#### SignInButton

Pre-built sign-in button widget for use in XML layouts.

**Location**: `com.pondersource.solidandroidclient.sdk.ui.SignInButton`

**XML Usage:**
```xml
<com.pondersource.solidandroidclient.sdk.ui.SignInButton
    android:id="@+id/signInButton"
    android:layout_width="wrap_content"
    android:layout_height="wrap_content" />
```

**Kotlin Usage:**
```kotlin
val signInButton = findViewById<SignInButton>(R.id.signInButton)
signInButton.setOnClickListener {
    // Handle sign-in click
}
```

## SolidResourceClient

Manages CRUD operations on Solid pod resources.

**Location**: `com.pondersource.solidandroidclient.sdk.SolidResourceClient`

### Connection Management

#### `resourceServiceConnectionState(): Flow<Boolean>`

Returns a Flow that emits the current connection state to the resource service.

**Returns:** `Flow<Boolean>` - `true` when connected, `false` when disconnected

**Example:**
```kotlin
lifecycleScope.launch {
    resourceClient.resourceServiceConnectionState().collect { isConnected ->
        if (isConnected) {
            // Ready to perform operations
        }
    }
}
```

### Resource Operations

#### `getWebId(callback: SolidResourceCallback<WebId>)`

Retrieves the user's WebId from the Solid pod.

**Parameters:**
- `callback: SolidResourceCallback<WebId>` - Callback for result or error

**Example:**
```kotlin
resourceClient.getWebId(object : SolidResourceCallback<WebId> {
    override fun onResult(webId: WebId) {
        val storages = webId.getStorages()
        // Use storage URLs
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Handle error
    }
})
```

#### `create<T: Resource>(resource: T, callback: SolidResourceCallback<T>)`

Creates a new resource in the Solid pod.

**Type Parameters:**
- `T: Resource` - Must extend `RDFSource` or `NonRDFSource`

**Parameters:**
- `resource: T` - The resource to create
- `callback: SolidResourceCallback<T>` - Callback for result or error

**Throws:**
- `SolidResourceException.NotSupportedClassException` - If resource type is not supported

**Example:**
```kotlin
val resource = MyResource(url, content)
resourceClient.create(resource, object : SolidResourceCallback<MyResource> {
    override fun onResult(result: MyResource) {
        // Resource created successfully
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Handle error
    }
})
```

#### `read<T: Resource>(resourceUrl: String, clazz: Class<T>, callback: SolidResourceCallback<T>)`

Reads an existing resource from the Solid pod.

**Type Parameters:**
- `T: Resource` - Must extend `RDFSource` or `NonRDFSource`

**Parameters:**
- `resourceUrl: String` - URL of the resource to read
- `clazz: Class<T>` - Class type of the resource
- `callback: SolidResourceCallback<T>` - Callback for result or error

**Throws:**
- `SolidResourceException.NotSupportedClassException` - If resource type is not supported

**Example:**
```kotlin
resourceClient.read(
    "https://pod.example.org/resource.jsonld",
    MyResource::class.java,
    object : SolidResourceCallback<MyResource> {
        override fun onResult(resource: MyResource) {
            // Resource read successfully
        }
        
        override fun onError(exception: SolidException.SolidResourceException) {
            // Handle error
        }
    }
)
```

#### `update<T: Resource>(resource: T, callback: SolidResourceCallback<T>)`

Updates an existing resource in the Solid pod.

**Type Parameters:**
- `T: Resource` - Must extend `RDFSource` or `NonRDFSource`

**Parameters:**
- `resource: T` - The resource to update (must have existing identifier)
- `callback: SolidResourceCallback<T>` - Callback for result or error

**Throws:**
- `SolidResourceException.NotSupportedClassException` - If resource type is not supported

**Example:**
```kotlin
val updatedResource = existingResource.copy(/* updated data */)
resourceClient.update(updatedResource, object : SolidResourceCallback<MyResource> {
    override fun onResult(result: MyResource) {
        // Resource updated successfully
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Handle error
    }
})
```

#### `delete<T: Resource>(resource: T, callback: SolidResourceCallback<T>)`

Deletes a resource from the Solid pod.

**Type Parameters:**
- `T: Resource` - Must extend `RDFSource` or `NonRDFSource`

**Parameters:**
- `resource: T` - The resource to delete
- `callback: SolidResourceCallback<T>` - Callback for result or error

**Throws:**
- `SolidResourceException.NotSupportedClassException` - If resource type is not supported

**Example:**
```kotlin
resourceClient.delete(resource, object : SolidResourceCallback<MyResource> {
    override fun onResult(result: MyResource) {
        // Resource deleted successfully
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Handle error
    }
})
```

### Supported Resource Types

#### RDFSource

Base class for RDF resources. Supports multiple serialization formats:
- JSON-LD (`application/ld+json`)
- Turtle (`text/turtle`)
- RDF/XML (`application/rdf+xml`)
- N-Triples (`application/n-triples`)

**Location**: `com.pondersource.shared.RDFSource`

**Required Constructor:**
```kotlin
constructor(
    identifier: URI,
    mediaType: RdfMediaType,
    dataset: RdfDataset?,
    headers: Headers?
)
```

#### NonRDFSource

Base class for binary or non-RDF resources (images, documents, etc.).

**Location**: `com.pondersource.shared.NonRDFSource`

**Required Constructor:**
```kotlin
constructor(
    identifier: URI,
    contentType: String,
    headers: Headers?,
    entity: InputStream
)
```

## SolidContactsDataModule

Specialized module for managing contacts in Solid pods.

**Location**: `com.pondersource.solidandroidclient.sdk.SolidContactsDataModule`

### Connection Management

#### `contactsDataModuleServiceConnectionState(): Flow<Boolean>`

Returns a Flow that emits the current connection state to the contacts data module service.

**Returns:** `Flow<Boolean>` - `true` when connected, `false` when disconnected

### Address Book Operations

#### `getAddressBooks(): AddressBookList?`

Retrieves all address books for the current user.

**Returns:** `AddressBookList?` - List of address books, or `null` on error

**Throws:**
- `SolidServiceConnectionException` - If service is not connected

**Example:**
```kotlin
lifecycleScope.launch {
    val addressBooks = contactsModule.getAddressBooks()
    addressBooks?.forEach { addressBook ->
        // Process address book
    }
}
```

#### `createAddressBook(title: String, isPrivate: Boolean = true, storage: String? = null, ownerWebId: String? = null, container: String? = null): AddressBook?`

Creates a new address book.

**Parameters:**
- `title: String` - Name of the address book
- `isPrivate: Boolean` - Whether the address book is private (default: `true`)
- `storage: String?` - Storage URL (optional, uses default if null)
- `ownerWebId: String?` - Owner WebId (optional)
- `container: String?` - Container path (optional)

**Returns:** `AddressBook?` - Created address book, or `null` on error

**Example:**
```kotlin
lifecycleScope.launch {
    val addressBook = contactsModule.createAddressBook(
        title = "My Contacts",
        isPrivate = true
    )
}
```

#### `getAddressBook(uri: String): AddressBook?`

Retrieves a specific address book by URI.

**Parameters:**
- `uri: String` - URI of the address book

**Returns:** `AddressBook?` - Address book, or `null` if not found

#### `deleteAddressBook(addressBookUri: String): AddressBook?`

Deletes an address book.

**Parameters:**
- `addressBookUri: String` - URI of the address book to delete

**Returns:** `AddressBook?` - Deleted address book, or `null` on error

### Contact Operations

#### `createNewContact(addressBookUri: String, newContact: NewContact, groupUris: List<String> = emptyList()): FullContact?`

Creates a new contact in an address book.

**Parameters:**
- `addressBookUri: String` - URI of the address book
- `newContact: NewContact` - Contact data to create
- `groupUris: List<String>` - Optional list of group URIs to add contact to

**Returns:** `FullContact?` - Created contact, or `null` on error

#### `getContact(contactUri: String): FullContact?`

Retrieves a contact by URI.

**Parameters:**
- `contactUri: String` - URI of the contact

**Returns:** `FullContact?` - Contact details, or `null` if not found

#### `renameContact(contactUri: String, newName: String): FullContact?`

Renames a contact.

**Parameters:**
- `contactUri: String` - URI of the contact
- `newName: String` - New name for the contact

**Returns:** `FullContact?` - Updated contact, or `null` on error

#### `deleteContact(contactUri: String): FullContact?`

Deletes a contact.

**Parameters:**
- `contactUri: String` - URI of the contact to delete

**Returns:** `FullContact?` - Deleted contact, or `null` on error

### Contact Field Operations

#### `addNewPhoneNumber(contactUri: String, newPhoneNumber: String): FullContact?`

Adds a phone number to a contact.

**Parameters:**
- `contactUri: String` - URI of the contact
- `newPhoneNumber: String` - Phone number to add

**Returns:** `FullContact?` - Updated contact, or `null` on error

#### `addNewEmailAddress(contactUri: String, newEmailAddress: String): FullContact?`

Adds an email address to a contact.

**Parameters:**
- `contactUri: String` - URI of the contact
- `newEmailAddress: String` - Email address to add

**Returns:** `FullContact?` - Updated contact, or `null` on error

#### `removePhoneNumber(contactUri: String, phoneNumber: String): FullContact?`

Removes a phone number from a contact.

**Parameters:**
- `contactUri: String` - URI of the contact
- `phoneNumber: String` - Phone number to remove

**Returns:** `FullContact?` - Updated contact, or `null` on error

#### `removeEmailAddress(contactUri: String, emailAddress: String): FullContact?`

Removes an email address from a contact.

**Parameters:**
- `contactUri: String` - URI of the contact
- `emailAddress: String` - Email address to remove

**Returns:** `FullContact?` - Updated contact, or `null` on error

### Group Operations

#### `getGroups(addressBookUri: String): GroupsIndex?`

Retrieves all groups in an address book.

**Parameters:**
- `addressBookUri: String` - URI of the address book

**Returns:** `GroupsIndex?` - Groups index, or `null` on error

#### `createGroup(addressBookUri: String, groupName: String): Group?`

Creates a new group in an address book.

**Parameters:**
- `addressBookUri: String` - URI of the address book
- `groupName: String` - Name of the group

**Returns:** `Group?` - Created group, or `null` on error

#### `getGroup(groupUri: String): Group?`

Retrieves a group by URI.

**Parameters:**
- `groupUri: String` - URI of the group

**Returns:** `Group?` - Group details, or `null` if not found

#### `deleteGroup(groupUri: String): Group?`

Deletes a group.

**Parameters:**
- `groupUri: String` - URI of the group to delete

**Returns:** `Group?` - Deleted group, or `null` on error

## Exception Handling

### SolidException

Base sealed class for all Solid-related exceptions.

**Location**: `com.pondersource.solidandroidclient.sdk.SolidException`

#### Exception Types

##### `SolidAppNotFoundException`

Thrown when Android Solid Services app is not installed on the device.

**Message**: "Android Solid Services has not been installed."

**Example:**
```kotlin
catch (e: SolidAppNotFoundException) {
    // Show message to install Android Solid Services
}
```

##### `SolidServiceConnectionException`

Thrown when connection to Android Solid Services fails.

**Message**: "Unable to connect to Android Solid Services."

**Example:**
```kotlin
catch (e: SolidServiceConnectionException) {
    // Retry connection or show error
}
```

##### `SolidNotLoggedInException`

Thrown when user is not logged in to Android Solid Services.

**Message**: "User has not logged in."

**Example:**
```kotlin
catch (e: SolidNotLoggedInException) {
    // Request login
    signInClient.requestLogin { granted, exception -> }
}
```

##### `SolidServicesDrawPermissionDeniedException`

Thrown when Android Solid Services doesn't have permission to draw overlay.

**Message**: "Android Solid Services doesn't have permission to draw overlay."

##### `SolidResourceException`

Base class for resource operation exceptions.

**Subtypes:**

- **`NotSupportedClassException`**: Resource class is not supported
- **`NotPermissionException`**: App doesn't have permission for the operation
- **`NullWebIdException`**: WebId is missing
- **`UnknownException`**: Unknown error occurred

**Example:**
```kotlin
catch (e: SolidException.SolidResourceException) {
    when (e) {
        is SolidResourceException.NotPermissionException -> {
            // Permission denied
        }
        is SolidResourceException.NullWebIdException -> {
            // WebId missing
        }
        else -> {
            // Other error
        }
    }
}
```

## Callback Interfaces

### SolidResourceCallback<T>

Generic callback interface for resource operations.

**Location**: `com.pondersource.solidandroidclient.sdk.SolidResourceCallback`

**Methods:**

#### `onResult(result: T)`

Called when the operation succeeds.

**Parameters:**
- `result: T` - The result object

#### `onError(exception: SolidException.SolidResourceException)`

Called when the operation fails.

**Parameters:**
- `exception: SolidException.SolidResourceException` - The exception that occurred

**Example:**
```kotlin
object : SolidResourceCallback<WebId> {
    override fun onResult(webId: WebId) {
        // Success
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Error
    }
}
```

## Data Models

### SolidSignInAccount

Represents an authenticated account.

**Location**: `com.pondersource.solidandroidclient.sdk.SolidSignInAccount`

**Properties:**
- `packageName: String` - Package name of the app

### WebId

Represents a Solid WebId.

**Location**: `com.pondersource.shared.data.webid.WebId`

**Methods:**
- `getStorages(): List<URI>` - Returns list of storage URIs

### RdfMediaType

Represents RDF media types for format selection.

**Location**: `com.pondersource.shared.RdfMediaType`

**Constants:**
- `RdfMediaType.JSON_LD` - JSON-LD format
- `RdfMediaType.TURTLE` - Turtle format
- `RdfMediaType.RDF_XML` - RDF/XML format
- `RdfMediaType.N_TRIPLES` - N-Triples format

**Methods:**
- `of(contentType: String?): RdfMediaType` - Creates from content type string
- `toString(): String` - Returns content type string

