package com.pondersource.androidsolidservices.services

import android.content.Intent
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.pondersource.shared.data.datamodule.contact.NewContact
import com.pondersource.shared.data.datamodule.extractResult
import com.pondersource.solidandroidapi.Authenticator
import com.pondersource.solidandroidapi.datamodule.SolidContactsDataModule
import com.pondersource.solidandroidclient.IASSDataModulesService
import com.pondersource.solidandroidclient.contacts.IASSContactModuleAddressBookCallback
import com.pondersource.solidandroidclient.contacts.IASSContactModuleAddressBookListCallback
import com.pondersource.solidandroidclient.contacts.IASSContactModuleFullContactCallback
import com.pondersource.solidandroidclient.contacts.IASSContactModuleFullGroupCallback
import com.pondersource.solidandroidclient.contacts.IASSContactsModuleInterface
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SolidDataModulesService : LifecycleService() {

    private val TAG = "SolidDataModulesService"
    
    @Inject
    lateinit var solidContactsDataModule : SolidContactsDataModule

    @Inject
    lateinit var auth : Authenticator

    private var boundClientCount = 0
    private val boundClients = mutableSetOf<String>()
    private var isForeground = false
    private val handler = Handler(Looper.getMainLooper())
    private var stopSelfRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        android.util.Log.d(TAG, "SolidDataModulesService onCreate() - Service created")
        ServiceNotificationManager.createNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        android.util.Log.d(TAG, "SolidDataModulesService onStartCommand() - Service started, startId=$startId")
        // Start as foreground if we have bound clients but aren't foreground yet
        if (boundClientCount > 0 && !isForeground) {
            startForegroundService()
        }
        // Return START_STICKY to allow Android to restart the service if killed
        return START_STICKY
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        try {
            val callingUid = Binder.getCallingUid()
            val callerPackage = packageManager.getNameForUid(callingUid)
            boundClientCount++
            boundClients.add(callerPackage ?: "unknown")
            android.util.Log.d(TAG, "SolidDataModulesService onBind() - Client bound. Caller: $callerPackage, Total bound clients: $boundClientCount")
            
            // Start foreground service when first client binds
            if (boundClientCount == 1 && !isForeground) {
                startForegroundService()
            }
        } catch (e: Exception) {
            // onBind might not have a calling UID, just track count
            boundClientCount++
            android.util.Log.d(TAG, "SolidDataModulesService onBind() - Client bound (UID unknown), Total bound clients: $boundClientCount")
            
            // Start foreground service when first client binds
            if (boundClientCount == 1 && !isForeground) {
                startForegroundService()
            }
        }
        return binder
    }

    override fun onUnbind(intent: Intent?): Boolean {
        try {
            val callingUid = Binder.getCallingUid()
            val callerPackage = packageManager.getNameForUid(callingUid)
            boundClientCount = maxOf(0, boundClientCount - 1)
            boundClients.remove(callerPackage ?: "unknown")
            android.util.Log.d(TAG, "SolidDataModulesService onUnbind() - Client unbound. Caller: $callerPackage, Remaining bound clients: $boundClientCount")
        } catch (e: Exception) {
            // onUnbind might not have a calling UID, just track count
            boundClientCount = maxOf(0, boundClientCount - 1)
            android.util.Log.d(TAG, "SolidDataModulesService onUnbind() - Client unbound (UID unknown), Remaining bound clients: $boundClientCount")
        }
        
        // Stop foreground service when last client unbinds (with a grace period for rapid re-binds)
        if (boundClientCount == 0 && isForeground) {
            stopForegroundServiceWithDelay()
        }
        
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        android.util.Log.d(TAG, "SolidDataModulesService onDestroy() - Service destroyed. Final bound client count: $boundClientCount")
        // Cancel any pending stop self runnable
        stopSelfRunnable?.let { handler.removeCallbacks(it) }
        boundClientCount = 0
        boundClients.clear()
        isForeground = false
    }

    fun getBoundClientCount(): Int = boundClientCount
    fun getBoundClients(): Set<String> = boundClients.toSet()
    
    /**
     * Starts the service in the foreground with a notification.
     */
    private fun startForegroundService() {
        if (isForeground) {
            android.util.Log.d(TAG, "Service already in foreground, skipping startForeground")
            return
        }
        
        val notification = ServiceNotificationManager.buildDataModulesServiceNotification(this)
        ServiceCompat.startForeground(
            this,
            ServiceNotificationManager.NOTIFICATION_ID_DATA_MODULES_SERVICE,
            notification,
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        isForeground = true
        android.util.Log.d(TAG, "SolidDataModulesService started in foreground")
    }
    
    /**
     * Stops the foreground service with a delay to handle rapid re-binds.
     * Uses a 5-second grace period before actually stopping.
     */
    private fun stopForegroundServiceWithDelay() {
        // Cancel any existing stop runnable
        stopSelfRunnable?.let { handler.removeCallbacks(it) }
        
        // Schedule stop after grace period
        stopSelfRunnable = Runnable {
            if (boundClientCount == 0 && isForeground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                isForeground = false
                android.util.Log.d(TAG, "SolidDataModulesService stopped from foreground")
                // Optionally stop the service completely after a longer delay
                // handler.postDelayed({ stopSelf() }, 10000) // Stop completely after 10 seconds
            }
        }
        handler.postDelayed(stopSelfRunnable!!, 5000) // 5 second grace period
    }

    //One service for all data modules
    private val binder = object : IASSDataModulesService.Stub() {
        override fun getContactsDataModuleInterface(): IASSContactsModuleInterface? {
           return contactsModuleInterface
        }

    }

    private val contactsModuleInterface = object : IASSContactsModuleInterface.Stub() {

        override fun getAddressBooks(callback: IASSContactModuleAddressBookListCallback) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(solidContactsDataModule.getAddressBooks(auth.getProfile().userInfo!!.webId).extractResult())
            }
        }

        override fun createAddressBook(
            title: String,
            isPrivate: Boolean,
            callback: IASSContactModuleAddressBookCallback,
            storage: String?,
            ownerWebId: String?,
            container: String?
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.createAddressBook(
                        title,
                        isPrivate,
                        storage ?: auth.getProfile().webId!!.getStorages().get(0).toString(), //TODO
                        ownerWebId ?: auth.getProfile().userInfo!!.webId, //TODO
                        container
                    ).extractResult()
                )
            }
        }

        override fun getAddressBook(
            uri: String,
            callback: IASSContactModuleAddressBookCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.getAddressBook(uri).extractResult()
                )
            }
        }

        override fun deleteAddressBood(
            uri: String,
            ownerWebId: String?,
            callback: IASSContactModuleAddressBookCallback
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.deleteAddressBook(
                        uri,
                        ownerWebId ?:  auth.getProfile().userInfo!!.webId,
                    ).extractResult()
                )
            }
        }

        override fun createNewContact(
            addressBookUri: String,
            newContact: NewContact,
            groupUris: List<String>,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.createNewContact(
                        addressBookUri,
                        newContact,
                        groupUris
                    ).extractResult()
                )
            }
        }

        override fun getContact(
            contactUri: String,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.getContact(contactUri).extractResult()
                )
            }
        }

        override fun renameContact(
            contactUri: String,
            newName: String,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.renameContact(contactUri, newName).extractResult()
                )
            }
        }

        override fun addNewPhoneNumber(
            contactUri: String,
            newPhoneNumber: String,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.addNewPhoneNumber(contactUri, newPhoneNumber).extractResult()
                )
            }
        }

        override fun addNewEmailAddress(
            contactUri: String,
            newEmailAddress: String,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.addNewEmailAddress(contactUri, newEmailAddress).extractResult()
                )
            }
        }

        override fun removePhoneNumber(
            contactUri: String,
            phoneNumber: String,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.removePhoneNumber(contactUri, phoneNumber).extractResult()
                )
            }
        }

        override fun removeEmailAddress(
            contactUri: String,
            emailAddress: String,
            callback: IASSContactModuleFullContactCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.removeEmailAddress(contactUri, emailAddress).extractResult()
                )
            }
        }

        override fun deleteContact(
            addressBookUri: String,
            contactUri: String,
            callback: IASSContactModuleFullContactCallback
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.deleteContact(
                        addressBookUri,
                        contactUri,
                    ).extractResult()
                )
            }
        }

        override fun createNewGroup(
            addressBookUri: String,
            title: String,
            contactUris: List<String>,
            callback: IASSContactModuleFullGroupCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.createNewGroup(addressBookUri, title, contactUris).extractResult()
                )
            }
        }

        override fun getGroup(
            groupUri: String,
            callback: IASSContactModuleFullGroupCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.getGroup(groupUri).extractResult()
                )
            }
        }

        override fun deleteGroup(
            addressBookUri: String,
            groupUri: String,
            callback: IASSContactModuleFullGroupCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.deleteGroup(addressBookUri, groupUri).extractResult()
                )
            }
        }

        override fun addContactToGroup(
            contactUri: String,
            groupUri: String,
            callback: IASSContactModuleFullGroupCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.addContactToGroup(contactUri, groupUri).extractResult()
                )
            }
        }

        override fun removeContactFromGroup(
            contactUri: String,
            groupUri: String,
            callback: IASSContactModuleFullGroupCallback,
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                callback.valueChanged(
                    solidContactsDataModule.removeContactFromGroup(contactUri, groupUri).extractResult()
                )
            }
        }
    }
}