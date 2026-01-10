# Android-Solid-Services Integration Guide

This document captures key learnings and best practices for integrating with the Android-Solid-Services app.

## Overview

Android-Solid-Services is a central authentication and resource management service for Solid pods in the Android ecosystem. Apps communicate with it via Android Inter-Process Communication (IPC) to access Solid pod resources.

## Architecture

```
┌─────────────────────┐
│  Your App           │
│  (WaterTracking)    │
└──────────┬──────────┘
           │ IPC (AIDL)
           ▼
┌─────────────────────┐
│  Solid Android      │
│  Client Library     │
└──────────┬──────────┘
           │ IPC Binding
           ▼
┌─────────────────────┐
│  Android Solid      │
│  Services App       │
└──────────┬──────────┘
           │ HTTP/HTTPS
           ▼
┌─────────────────────┐
│  Solid Pod          │
│  (solidcommunity.net)│
└─────────────────────┘
```

## Critical Learnings

### 1. Token Types: `idToken` vs `accessToken`

**CRITICAL**: Always use `accessToken` for resource operations, never `idToken`.

- **`idToken`**: Used for identity verification and session management. Only used internally by the client library for setting up the session.
- **`accessToken`**: Required for all resource operations (GET, PUT, DELETE, POST) on Solid pods.

**Example (CORRECT)**:
```kotlin
.header(HTTPHeaderName.AUTHORIZATION, "${tokenResponse?.tokenType} ${tokenResponse?.accessToken}")
```

**Example (WRONG - will cause 401 Unauthorized)**:
```kotlin
.header(HTTPHeaderName.AUTHORIZATION, "${tokenResponse?.tokenType} ${tokenResponse?.idToken}")
```

**Why this matters**: Solid servers validate the `accessToken` for resource access permissions. Using `idToken` will result in `401 UnauthorizedHttpError` responses.

### 2. Resource URLs Must Be Absolute

**CRITICAL**: Always use absolute URLs when creating or accessing resources.

- Relative paths like `/hydration/` will fail
- Must construct full URLs using the storage base URL from WebId

**Example (CORRECT)**:
```kotlin
val storageBaseUrl = webId.getStorages()[0].toString().trimEnd('/')
val containerPath = "$storageBaseUrl/private/hydration/"  // or /public/ for public data
val resourceUrl = "$containerPath${fileName}"
```

**Example (WRONG)**:
```kotlin
val resourceUrl = "/hydration/${fileName}"  // Will fail!
```

### 3. Container Creation

**Best Practice**: Let the pod auto-create containers when creating resources.

- Many Solid pods automatically create parent containers when you create a resource inside them
- Explicitly creating containers can fail with permission errors
- Follow the pattern used in the contacts module: create resources directly

**Example**:
```kotlin
// Don't try to create the container first
// Just create the resource - the pod will handle container creation
val resource = HydrationResource(resourceUrl, jsonLdContent)
resourceClient.create(resource, callback)
```

### 4. Use `/public` or `/private` Folders for Write Operations

**Recommendation**: Store user data in either `/public` or `/private` folders.

- **`/public` folder**: Data is publicly accessible to anyone with the URL
  - Use for data you want to share publicly
  - Path: `{storageBaseUrl}/public/{your-folder}/`
  
- **`/private` folder**: Data is private and only accessible to the user
  - Use for sensitive user data (recommended for most apps)
  - Path: `{storageBaseUrl}/private/{your-folder}/`
  
- Root storage may have restricted write access, so avoid writing directly to it

**Example (Private - Recommended)**:
```kotlin
val containerPath = "$storageBaseUrl/private/hydration/"
```

**Example (Public)**:
```kotlin
val containerPath = "$storageBaseUrl/public/hydration/"
```

### 5. Resource Types and Link Headers

When creating resources, the correct Link header is automatically set based on the resource type:

- **RDFSource**: `<http://www.w3.org/ns/ldp#RDFSource>; rel="type"`
- **SolidContainer**: `<http://www.w3.org/ns/ldp#BasicContainer>; rel="type"`
- **NonRDFSource**: `<http://www.w3.org/ns/ldp#NonRDFSource>; rel="type"`

The library handles this automatically when you extend the correct base class:
- Extend `RDFSource` for structured RDF data (JSON-LD, Turtle, etc.)
- Extend `SolidContainer` for containers
- Extend `NonRDFSource` for binary files

### 6. Service Connection State

Always check service connection state before making requests:

```kotlin
resourceClient.resourceServiceConnectionState().collect { hasConnected ->
    if (hasConnected) {
        // Make requests here
    } else {
        // Service not connected - show message to user
    }
}
```

Or with timeout:
```kotlin
val hasConnected = withTimeoutOrNull(5000) {
    resourceClient.resourceServiceConnectionState().first { it == true }
} ?: false
```

### 7. Error Handling

Solid servers return errors in JSON-LD format. Common errors:

- **401 UnauthorizedHttpError**: Wrong token type or missing permissions
- **404 NotFoundHttpError**: Resource doesn't exist
- **409 Conflict**: Resource already exists

**Example error response**:
```json
[
  {
    "@id": "b0",
    "http://purl.org/dc/terms/title": [
      {
        "@value": "UnauthorizedHttpError"
      }
    ],
    "http://purl.org/dc/terms/description": [
      {
        "@value": ""
      }
    ]
  }
]
```

### 8. Getting Storage URL from WebId

Always retrieve the storage URL from the user's WebId:

```kotlin
resourceClient.getWebId(object : SolidResourceCallback<WebId> {
    override fun onResult(webId: WebId) {
        val storages = webId.getStorages()
        if (storages.isEmpty()) {
            // Handle error: no storage found
            return
        }
        val storageBaseUrl = storages[0].toString().trimEnd('/')
        // Use storageBaseUrl to construct resource URLs
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Handle error
    }
})
```

### 9. Token Refresh

The library handles token refresh automatically. The `handleTokenRefreshAndReturn()` method:
- Checks if token needs refresh
- Refreshes if needed
- Returns the current token response

You don't need to manually refresh tokens in most cases.

### 10. Debugging HTTP Requests

The library includes detailed HTTP logging (when enabled). Look for logs with tag `SolidResourceManager`:

```bash
adb logcat -s SolidResourceManager
```

This shows:
- Request method, URI, headers
- Response status code, headers
- Response body (for errors)

## Common Pitfalls

1. **Using `idToken` instead of `accessToken`**: Causes 401 errors
2. **Using relative URLs**: Must use absolute URLs
3. **Trying to create containers explicitly**: Let pods auto-create them
4. **Not checking service connection**: Always verify connection before requests
5. **Not handling WebId storage retrieval**: Must get storage URL from WebId
6. **Writing to storage root**: Use `/public` or `/private` folder for better permissions

## Integration Checklist

- [ ] Check service connection state before operations
- [ ] Retrieve WebId and storage URL first
- [ ] Use absolute URLs for all resources
- [ ] Use `accessToken` (not `idToken`) for Authorization header
- [ ] Store data in `/public` or `/private` folder (choose based on privacy needs)
- [ ] Let pods auto-create containers
- [ ] Handle errors gracefully (401, 404, 409)
- [ ] Extend correct resource base class (RDFSource, SolidContainer, etc.)

## Example: Complete Resource Creation Flow

```kotlin
// 1. Check connection
val hasConnected = withTimeoutOrNull(5000) {
    resourceClient.resourceServiceConnectionState().first { it == true }
} ?: false

if (!hasConnected) {
    // Handle: service not connected
    return
}

// 2. Get WebId and storage
resourceClient.getWebId(object : SolidResourceCallback<WebId> {
    override fun onResult(webId: WebId) {
        val storageBaseUrl = webId.getStorages()[0].toString().trimEnd('/')
        val containerPath = "$storageBaseUrl/private/hydration/"  // or /public/ for public data
        val resourceUrl = "$containerPath${fileName}"
        
        // 3. Create resource
        val resource = HydrationResource(resourceUrl, jsonLdContent)
        resourceClient.create(resource, object : SolidResourceCallback<HydrationResource> {
            override fun onResult(result: HydrationResource) {
                // Success!
            }
            
            override fun onError(exception: SolidException.SolidResourceException) {
                // Handle error
            }
        })
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        // Handle error
    }
})
```

## References

- [Android-Solid-Services README](../README.md)
- [Solid Protocol Specification](https://solidproject.org/TR/protocol)
- [Solid Android Client Library](../SolidAndroidClient)

