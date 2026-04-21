# Troubleshooting Guide

Common issues and solutions when using SolidAndroidClient.

## Table of Contents

- [Installation Issues](#installation-issues)
- [Connection Issues](#connection-issues)
- [Authentication Issues](#authentication-issues)
- [Resource Operation Issues](#resource-operation-issues)
- [Permission Issues](#permission-issues)
- [Debugging Tips](#debugging-tips)
- [Performance Issues](#performance-issues)

## Installation Issues

### Android Solid Services Not Found

**Error**: `SolidAppNotFoundException` - "Android Solid Services has not been installed."

**Symptoms:**
- Exception thrown when trying to use any client
- App cannot connect to Android Solid Services

**Solutions:**

1. **Install Android Solid Services app**
   - Download from Google Play Store or build from source
   - Package name must be: `com.pondersource.androidsolidservices`

2. **Check AndroidManifest.xml**
   - Ensure `<queries>` section includes the package:
   ```xml
   <queries>
       <package android:name="com.pondersource.androidsolidservices" />
   </queries>
   ```
   - Required for Android 11+ (API 30+)

3. **Verify package name**
   ```kotlin
   // Check if app is installed
   val packageManager = context.packageManager
   try {
       packageManager.getPackageInfo(
           "com.pondersource.androidsolidservices",
           PackageManager.GET_ACTIVITIES
       )
       // App is installed
   } catch (e: PackageManager.NameNotFoundException) {
       // App is not installed
   }
   ```

### Dependency Issues

**Error**: Build fails with unresolved dependencies

**Solutions:**

1. **Check repository configuration**
   ```kotlin
   repositories {
       mavenCentral()
       google()
       // Add other required repositories
   }
   ```

2. **Verify dependency version**
   ```kotlin
   dependencies {
       implementation("com.pondersource.solidandroidclient:solidandroidclient:0.2.0")
   }
   ```

3. **Check transitive dependencies**
   - Ensure all required dependencies are included
   - Check for version conflicts

## Connection Issues

### Service Not Connecting

**Error**: `SolidServiceConnectionException` - "Unable to connect to Android Solid Services."

**Symptoms:**
- `resourceServiceConnectionState()` always returns `false`
- Operations fail immediately

**Solutions:**

1. **Check if Android Solid Services is running**
   - Open Android Solid Services app
   - Ensure it's not force-stopped
   - Restart the app if needed

2. **Wait for connection**
   ```kotlin
   lifecycleScope.launch {
       val connected = withTimeoutOrNull(5000) {
           resourceClient.resourceServiceConnectionState().first { it == true }
       }
       
       if (connected == null) {
           // Timeout - service not available
           showError("Android Solid Services is not responding")
       }
   }
   ```

3. **Check service binding**
   - Ensure you're using Application context for client initialization
   - Don't use Activity context (may cause leaks)

4. **Restart both apps**
   - Force stop your app
   - Force stop Android Solid Services
   - Restart both apps

### Connection Drops During Operation

**Symptoms:**
- Connection state changes to `false` during operations
- Operations fail mid-execution

**Solutions:**

1. **Monitor connection state**
   ```kotlin
   lifecycleScope.launch {
       resourceClient.resourceServiceConnectionState().collect { isConnected ->
           if (!isConnected) {
               // Handle disconnection
               showError("Connection lost. Please try again.")
           }
       }
   }
   ```

2. **Implement retry logic**
   ```kotlin
   suspend fun retryOperation(maxRetries: Int = 3): Result<Unit> {
       repeat(maxRetries) { attempt ->
           try {
               // Perform operation
               return Result.success(Unit)
           } catch (e: SolidServiceConnectionException) {
               if (attempt == maxRetries - 1) {
                   return Result.failure(e)
               }
               delay(1000 * (attempt + 1)) // Exponential backoff
           }
       }
       return Result.failure(Exception("Max retries exceeded"))
   }
   ```

## Authentication Issues

### User Not Logged In

**Error**: `SolidNotLoggedInException` - "User has not logged in."

**Symptoms:**
- `getAccount()` returns `null`
- Operations fail with `SolidNotLoggedInException`

**Solutions:**

1. **Request login**
   ```kotlin
   try {
       signInClient.checkConnectionWithASS {
           // User is logged in
       }
   } catch (e: SolidNotLoggedInException) {
       signInClient.requestLogin { granted, exception ->
           if (granted == true) {
               // Login successful, retry operation
           }
       }
   }
   ```

2. **Check login status**
   ```kotlin
   fun isLoggedIn(): Boolean {
       return try {
           signInClient.checkConnectionWithASS { }
           true
       } catch (e: SolidNotLoggedInException) {
           false
       } catch (e: Exception) {
           false
       }
   }
   ```

3. **Handle login flow**
   - Show appropriate UI when user needs to log in
   - Guide user to Android Solid Services app if needed

### App Not Authorized

**Symptoms:**
- `getAccount()` returns `null` even after login
- Operations fail with permission errors

**Solutions:**

1. **Request authorization in Android Solid Services**
   - User must authorize your app in Android Solid Services settings
   - Check app permissions in Android Solid Services

2. **Verify package name**
   - Ensure your app's package name matches what's registered
   - Check AndroidManifest.xml

3. **Re-authorize app**
   - User may need to revoke and re-grant permissions
   - Clear app data in Android Solid Services if needed

### WebID Is Null After Login

**Error**: `getWebId() failed: WebID is null`

**Symptoms:**
- Client apps can appear logged in and authorized because `getAccount()` returns a non-null account
- Resource uploads fail when the client asks Android Solid Services for the WebID
- Apps that upload multiple categories may report an aggregate error such as:
  ```text
  Some uploads failed: Vitals, Activity, Sleep
  ```
- Android Solid Services logs the underlying cause:
  ```text
  getWebId() failed: WebID is null
  ```

**Likely cause:**

Android Solid Services can reach a partially authorized state where the stored auth state is authorized, but the persisted profile does not contain WebID details. `isUserAuthorized()` can still return true because it checks the auth state, while `ASSResourceService.getWebId()` later fails because `authenticator.getProfile().webId` is null.

This can happen if the authorization flow obtains tokens but the WebID profile lookup or persistence step fails, or if persisted profile data is incomplete after app restart.

**Diagnostics:**

1. **Check whether the user is authorized but WebID is missing**
   - Confirm `getAccount()` succeeds from the client app
   - Call `resourceClient.getWebId(...)` before running resource uploads
   - Watch Android Solid Services logs for `getWebId() failed: WebID is null`

2. **Check profile persistence**
   - Inspect the stored profile fields written by `UserRepositoryImplementation.writeProfile(...)`
   - Verify that the persisted WebID details are present after login and after app restart

3. **Check authorization completion**
   - Confirm `AuthenticatorImplementation.submitAuthorizationResponse(...)` completes `getWebIdProfile(...)`
   - Confirm `userRepository.writeProfile(profile)` stores a non-null `profile.webId`

**Potential fixes:**

1. **Service-side guard**
   - Treat a null `profile.webId` as an incomplete login state
   - Make account/session checks fail or require re-login when auth state is authorized but WebID details are missing

2. **Profile recovery**
   - If `profile.userInfo.webId` exists but `profile.webId` is null, re-fetch the WebID profile before returning `NULL_WEBID`
   - Persist the recovered profile after a successful re-fetch

3. **Client-side preflight**
   - Client apps should call `getWebId()` before expensive data conversion or upload work
   - If WebID is unavailable, show a clear re-login message instead of continuing to upload

## Resource Operation Issues

### Resource Not Found (404)

**Error**: Resource read/update/delete fails with 404

**Symptoms:**
- `read()` fails with error
- Resource doesn't exist at specified URL

**Solutions:**

1. **Verify resource URL**
   ```kotlin
   // Ensure URL is absolute and correct
   val resourceUrl = "https://pod.example.org/path/to/resource.jsonld"
   // Not: "/path/to/resource.jsonld" (relative)
   ```

2. **Check if resource exists**
   ```kotlin
   // Try to read first
   resourceClient.read(url, MyResource::class.java, object : SolidResourceCallback<MyResource> {
       override fun onResult(resource: MyResource) {
           // Resource exists
       }
       
       override fun onError(exception: SolidException.SolidResourceException) {
           if (exception.message?.contains("404") == true) {
               // Resource doesn't exist, create it instead
           }
       }
   })
   ```

3. **Use correct storage URL**
   - Get storage URL from WebId first
   - Construct absolute URLs from storage base URL

### Permission Denied (403/401)

**Error**: `NotPermissionException` - "Permission denied"

**Symptoms:**
- Create/update/delete operations fail
- Read operations fail for private resources

**Solutions:**

1. **Check resource location**
   - Use `/public/` folder for resources that should be publicly accessible
   - Use `/private/` folder for private resources
   - Ensure parent containers exist

2. **Verify app authorization**
   - Check if app is authorized in Android Solid Services
   - User may need to grant permissions

3. **Check Solid pod permissions**
   - Verify pod ACL (Access Control List) settings
   - Ensure authenticated apps have write permissions

### Resource Creation Fails

**Error**: Resource creation returns error

**Symptoms:**
- `create()` callback receives error
- Resource not created in pod

**Solutions:**

1. **Check container path**
   ```kotlin
   // Ensure container path ends with /
   val containerPath = "$storageUrl/private/myapp/" // Correct
   val containerPath = "$storageUrl/private/myapp"   // Wrong - missing /
   ```

2. **Verify parent container exists**
   - Solid pods may auto-create containers, but not always
   - Create parent container first if needed

3. **Check resource format**
   - Ensure RDF content is valid
   - Verify Content-Type matches format
   - Check for JSON-LD syntax errors

4. **Validate resource URL**
   - URL must be absolute
   - Must be within authorized storage

### Resource Class Not Supported

**Error**: `NotSupportedClassException` - "Objects which are RDFSource or NonRDFSource or inherited from them can be created."

**Symptoms:**
- Operation fails immediately
- Error mentions class not supported

**Solutions:**

1. **Ensure class extends RDFSource or NonRDFSource**
   ```kotlin
   // Correct
   class MyResource(...) : RDFSource(...)
   
   // Wrong
   class MyResource(...) // Doesn't extend RDFSource
   ```

2. **Provide required constructor**
   ```kotlin
   class MyResource(
       identifier: URI,
       mediaType: RdfMediaType,
       dataset: RdfDataset?,
       headers: Headers?
   ) : RDFSource(identifier, mediaType, dataset, headers)
   ```

3. **Check constructor signature**
   - Must match exactly: `(URI, RdfMediaType, RdfDataset?, Headers?)`
   - Or provide compatibility constructor with old MediaType

## Permission Issues

### Internet Permission Missing

**Symptoms:**
- Network operations fail
- Cannot connect to Solid pod

**Solutions:**

1. **Add Internet permission to AndroidManifest.xml**
   ```xml
   <uses-permission android:name="android.permission.INTERNET" />
   ```

2. **Verify permission is granted**
   - Internet permission is granted automatically
   - No runtime permission request needed

### Package Query Permission (Android 11+)

**Symptoms:**
- Cannot find Android Solid Services app
- `SolidAppNotFoundException` on Android 11+

**Solutions:**

1. **Add queries section to AndroidManifest.xml**
   ```xml
   <queries>
       <package android:name="com.pondersource.androidsolidservices" />
   </queries>
   ```

2. **Required for Android 11+ (API 30+)**
   - Apps cannot query for other apps without this declaration
   - Must be in `<manifest>` tag, before `<application>`

## Debugging Tips

### Enable Logging

The library uses Android Log for debugging. Enable logging in your app:

```kotlin
// Check Logcat with filters:
// Tag: "SolidSignInClient"
// Tag: "SolidResourceClient"
// Tag: "SolidContactsDataModule"
```

### Monitor Connection State

```kotlin
lifecycleScope.launch {
    // Monitor resource service connection
    resourceClient.resourceServiceConnectionState().collect { isConnected ->
        Log.d(TAG, "Resource service connected: $isConnected")
    }
    
    // Monitor auth service connection
    signInClient.authServiceConnectionState().collect { isConnected ->
        Log.d(TAG, "Auth service connected: $isConnected")
    }
}
```

### Test Service Connection

```kotlin
fun testConnection() {
    try {
        signInClient.checkConnectionWithASS {
            Log.d(TAG, "✓ Android Solid Services connected")
            val account = signInClient.getAccount()
            if (account != null) {
                Log.d(TAG, "✓ User logged in")
                Log.d(TAG, "✓ App authorized")
            } else {
                Log.w(TAG, "✗ App not authorized")
            }
        }
    } catch (e: SolidAppNotFoundException) {
        Log.e(TAG, "✗ Android Solid Services not installed")
    } catch (e: SolidNotLoggedInException) {
        Log.e(TAG, "✗ User not logged in")
    } catch (e: SolidServiceConnectionException) {
        Log.e(TAG, "✗ Service connection failed")
    }
}
```

### Verify WebId

```kotlin
resourceClient.getWebId(object : SolidResourceCallback<WebId> {
    override fun onResult(webId: WebId) {
        Log.d(TAG, "WebId: ${webId.getIdentifier()}")
        val storages = webId.getStorages()
        storages.forEachIndexed { index, storage ->
            Log.d(TAG, "Storage $index: $storage")
        }
    }
    
    override fun onError(exception: SolidException.SolidResourceException) {
        Log.e(TAG, "Error getting WebId: ${exception.message}")
    }
})
```

### Check Resource Format

```kotlin
// Verify RDF content is valid
fun validateJsonLd(jsonLd: String): Boolean {
    return try {
        JsonLd.toRdf(JsonDocument.of(jsonLd.byteInputStream()))
            .options(JsonLdOptions().apply { isRdfStar = true })
            .get()
        true
    } catch (e: Exception) {
        Log.e(TAG, "Invalid JSON-LD: ${e.message}")
        false
    }
}
```

## Performance Issues

### Slow Operations

**Symptoms:**
- Operations take a long time
- App becomes unresponsive

**Solutions:**

1. **Use coroutines for async operations**
   ```kotlin
   // Don't block main thread
   lifecycleScope.launch {
       val result = performOperation()
   }
   ```

2. **Implement timeouts**
   ```kotlin
   withTimeoutOrNull(10000) {
       // Operation with 10 second timeout
   }
   ```

3. **Cache WebId and storage URLs**
   ```kotlin
   private var cachedWebId: WebId? = null
   
   suspend fun getCachedWebId(): WebId {
       if (cachedWebId == null) {
           cachedWebId = getWebIdSuspend()
       }
       return cachedWebId!!
   }
   ```

### Memory Issues

**Symptoms:**
- App crashes with OutOfMemoryError
- High memory usage

**Solutions:**

1. **Close InputStreams properly**
   ```kotlin
   resource.getEntity().use { stream ->
       // Process stream
   }
   ```

2. **Limit resource size**
   - For large files, consider chunking or streaming
   - Use NonRDFSource for binary files

3. **Clear caches**
   - Don't cache large resources indefinitely
   - Implement cache eviction

## Common Error Messages

### "WebID is missing!"

**Cause**: WebId is null or not found

**Solution**: 
- Ensure user is logged in
- Check Solid pod configuration
- Verify WebId in Android Solid Services

### "Resource already exists"

**Cause**: Trying to create a resource that already exists

**Solution**:
- Use `update()` instead of `create()` for existing resources
- Or delete existing resource first
- Use unique filenames (e.g., with timestamp)

### "NotSupportedClassException"

**Cause**: Resource class doesn't extend RDFSource or NonRDFSource

**Solution**:
- Ensure your class extends `RDFSource` or `NonRDFSource`
- Provide required constructor signature

### "Connection timeout"

**Cause**: Service connection took too long

**Solution**:
- Increase timeout value
- Check if Android Solid Services is running
- Restart Android Solid Services app

## Getting Help

If you encounter issues not covered here:

1. **Check logs**: Enable verbose logging and check Logcat
2. **Verify setup**: Ensure all prerequisites are met
3. **Test with simple example**: Start with basic read operation
4. **Check Android Solid Services**: Verify it's working correctly
5. **Report issue**: Include:
   - Error message and stack trace
   - Android version
   - Library version
   - Steps to reproduce

## Debug Checklist

Use this checklist when debugging issues:

- [ ] Android Solid Services app is installed
- [ ] AndroidManifest.xml has `<queries>` section
- [ ] Internet permission is declared
- [ ] User is logged in to Android Solid Services
- [ ] App is authorized in Android Solid Services
- [ ] Service connection state is `true`
- [ ] Resource URLs are absolute (not relative)
- [ ] Resource class extends RDFSource or NonRDFSource
- [ ] Required constructor is provided
- [ ] RDF content is valid (if applicable)
- [ ] Container paths end with `/`
- [ ] WebId contains storage URLs
- [ ] Network connectivity is available
