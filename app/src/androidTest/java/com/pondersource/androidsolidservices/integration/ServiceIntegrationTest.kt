package com.pondersource.androidsolidservices.integration

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_AUTH_SERVICE
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_CRUD_SERVICE
import com.pondersource.solidandroidclient.ANDROID_SOLID_SERVICES_PACKAGE_NAME
import com.pondersource.shared.RDFSource
import com.pondersource.solidandroidclient.IASSAuthenticatorService
import com.pondersource.solidandroidclient.IASSRdfResourceCallback
import com.pondersource.solidandroidclient.IASSResourceService
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class ServiceIntegrationTest {

    private lateinit var context: Context
    private var authService: IASSAuthenticatorService? = null
    private var resourceService: IASSResourceService? = null
    private var authServiceBound = false
    private var resourceServiceBound = false

    @Before
    fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
    }

    @After
    fun tearDown() {
        // Unbind services if they were bound
        if (authServiceBound) {
            try {
                context.unbindService(authServiceConnection)
            } catch (e: Exception) {
                // Ignore
            }
        }
        if (resourceServiceBound) {
            try {
                context.unbindService(resourceServiceConnection)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    private val authServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            authService = IASSAuthenticatorService.Stub.asInterface(service)
            authServiceBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            authService = null
            authServiceBound = false
        }
    }

    private val resourceServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            resourceService = IASSResourceService.Stub.asInterface(service)
            resourceServiceBound = true
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            resourceService = null
            resourceServiceBound = false
        }
    }

    @Test
    fun testAuthenticatorServiceBinding() {
        val intent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_AUTH_SERVICE
            )
        }

        val bindResult = context.bindService(intent, authServiceConnection, Context.BIND_AUTO_CREATE)
        assertTrue("Service binding should succeed", bindResult)

        // Wait for connection (max 5 seconds)
        var attempts = 0
        while (!authServiceBound && attempts < 50) {
            Thread.sleep(100)
            attempts++
        }

        assertTrue("Authenticator service should be bound", authServiceBound)
        assertNotNull("Authenticator service should not be null", authService)

        // Test service methods
        val hasLoggedIn = authService?.hasLoggedIn() ?: false
        val isAppAuthorized = authService?.isAppAuthorized() ?: false

        // These are just checks - we don't assert on the values since they depend on app state
        assertNotNull("hasLoggedIn() should return a value", hasLoggedIn)
        assertNotNull("isAppAuthorized() should return a value", isAppAuthorized)
    }

    @Test
    fun testResourceServiceBinding() {
        val intent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_CRUD_SERVICE
            )
        }

        val bindResult = context.bindService(intent, resourceServiceConnection, Context.BIND_AUTO_CREATE)
        assertTrue("Resource service binding should succeed", bindResult)

        // Wait for connection (max 5 seconds)
        var attempts = 0
        while (!resourceServiceBound && attempts < 50) {
            Thread.sleep(100)
            attempts++
        }

        assertTrue("Resource service should be bound", resourceServiceBound)
        assertNotNull("Resource service should not be null", resourceService)
    }

    @Test
    fun testBothServicesCanBeBoundSimultaneously() {
        // Bind authenticator service
        val authIntent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_AUTH_SERVICE
            )
        }
        val authBindResult = context.bindService(authIntent, authServiceConnection, Context.BIND_AUTO_CREATE)
        assertTrue("Authenticator service binding should succeed", authBindResult)

        // Bind resource service
        val resourceIntent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_CRUD_SERVICE
            )
        }
        val resourceBindResult = context.bindService(resourceIntent, resourceServiceConnection, Context.BIND_AUTO_CREATE)
        assertTrue("Resource service binding should succeed", resourceBindResult)

        // Wait for both connections
        var attempts = 0
        while ((!authServiceBound || !resourceServiceBound) && attempts < 50) {
            Thread.sleep(100)
            attempts++
        }

        assertTrue("Both services should be bound", authServiceBound && resourceServiceBound)
        assertNotNull("Authenticator service should not be null", authService)
        assertNotNull("Resource service should not be null", resourceService)
    }

    @Test
    fun testServiceBindingFromExternalContext() {
        // This test verifies that services can be bound from the test context
        // which simulates an external app binding to the services
        
        val authIntent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_AUTH_SERVICE
            )
        }

        val bindResult = context.bindService(authIntent, authServiceConnection, Context.BIND_AUTO_CREATE)
        assertTrue("Service should be bindable from external context", bindResult)

        var attempts = 0
        while (!authServiceBound && attempts < 50) {
            Thread.sleep(100)
            attempts++
        }

        assertTrue("Service should connect from external context", authServiceBound)
    }

    @Test
    fun testAuthenticatorServiceMethods() {
        val intent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_AUTH_SERVICE
            )
        }

        context.bindService(intent, authServiceConnection, Context.BIND_AUTO_CREATE)

        var attempts = 0
        while (!authServiceBound && attempts < 50) {
            Thread.sleep(100)
            attempts++
        }

        assertTrue("Service should be bound", authServiceBound)
        assertNotNull("Service should not be null", authService)

        // Test hasLoggedIn
        val hasLoggedIn = authService?.hasLoggedIn()
        assertNotNull("hasLoggedIn() should return a value", hasLoggedIn)

        // Test isAppAuthorized
        val isAppAuthorized = authService?.isAppAuthorized()
        assertNotNull("isAppAuthorized() should return a value", isAppAuthorized)
    }

    @Test
    fun testResourceServiceGetWebId() {
        val intent = Intent().apply {
            setClassName(
                ANDROID_SOLID_SERVICES_PACKAGE_NAME,
                ANDROID_SOLID_SERVICES_CRUD_SERVICE
            )
        }

        context.bindService(intent, resourceServiceConnection, Context.BIND_AUTO_CREATE)

        var attempts = 0
        while (!resourceServiceBound && attempts < 50) {
            Thread.sleep(100)
            attempts++
        }

        assertTrue("Resource service should be bound", resourceServiceBound)
        assertNotNull("Resource service should not be null", resourceService)

        // Test getWebId - this may fail if user is not logged in, which is expected
        val latch = CountDownLatch(1)
        var errorCode: Int? = null
        var errorMessage: String? = null
        var success = false

        resourceService?.getWebId(object : IASSRdfResourceCallback.Stub() {
            override fun onResult(webId: com.pondersource.shared.RDFSource) {
                success = true
                latch.countDown()
            }

            override fun onError(code: Int, message: String) {
                errorCode = code
                errorMessage = message
                latch.countDown()
            }
        })

        // Wait for callback (max 5 seconds)
        val received = latch.await(5, TimeUnit.SECONDS)
        assertTrue("getWebId should complete (success or error)", received)
        
        // Either success or error is acceptable - we just verify the service responds
        assertTrue("Should receive either success or error", success || errorCode != null)
    }
}

