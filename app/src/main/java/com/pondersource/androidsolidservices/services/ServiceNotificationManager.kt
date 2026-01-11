package com.pondersource.androidsolidservices.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.pondersource.androidsolidservices.R

/**
 * Utility class for managing foreground service notifications.
 * Creates notification channels and builds notifications for each service type.
 */
object ServiceNotificationManager {

    // Notification channel IDs
    private const val CHANNEL_ID_RESOURCE_SERVICE = "resource_service_channel"
    private const val CHANNEL_ID_AUTHENTICATOR_SERVICE = "authenticator_service_channel"
    private const val CHANNEL_ID_DATA_MODULES_SERVICE = "data_modules_service_channel"

    // Notification IDs (must be unique per service)
    const val NOTIFICATION_ID_RESOURCE_SERVICE = 1001
    const val NOTIFICATION_ID_AUTHENTICATOR_SERVICE = 1002
    const val NOTIFICATION_ID_DATA_MODULES_SERVICE = 1003

    /**
     * Creates notification channels for all services.
     * Should be called during app initialization or service onCreate.
     */
    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Resource Service Channel
            val resourceChannel = NotificationChannel(
                CHANNEL_ID_RESOURCE_SERVICE,
                context.getString(R.string.notification_channel_resource_service),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_resource_service_description)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(resourceChannel)

            // Authenticator Service Channel
            val authenticatorChannel = NotificationChannel(
                CHANNEL_ID_AUTHENTICATOR_SERVICE,
                context.getString(R.string.notification_channel_authenticator_service),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_authenticator_service_description)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(authenticatorChannel)

            // Data Modules Service Channel
            val dataModulesChannel = NotificationChannel(
                CHANNEL_ID_DATA_MODULES_SERVICE,
                context.getString(R.string.notification_channel_data_modules_service),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_data_modules_service_description)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(dataModulesChannel)
        }
    }

    /**
     * Builds a notification for the Resource Service.
     */
    fun buildResourceServiceNotification(context: Context): Notification {
        return NotificationCompat.Builder(context, CHANNEL_ID_RESOURCE_SERVICE)
            .setContentTitle(context.getString(R.string.notification_resource_service_title))
            .setContentText(context.getString(R.string.notification_resource_service_text))
            .setSmallIcon(R.drawable.ic_service_notification)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    /**
     * Builds a notification for the Authenticator Service.
     */
    fun buildAuthenticatorServiceNotification(context: Context): Notification {
        return NotificationCompat.Builder(context, CHANNEL_ID_AUTHENTICATOR_SERVICE)
            .setContentTitle(context.getString(R.string.notification_authenticator_service_title))
            .setContentText(context.getString(R.string.notification_authenticator_service_text))
            .setSmallIcon(R.drawable.ic_service_notification)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    /**
     * Builds a notification for the Data Modules Service.
     */
    fun buildDataModulesServiceNotification(context: Context): Notification {
        return NotificationCompat.Builder(context, CHANNEL_ID_DATA_MODULES_SERVICE)
            .setContentTitle(context.getString(R.string.notification_data_modules_service_title))
            .setContentText(context.getString(R.string.notification_data_modules_service_text))
            .setSmallIcon(R.drawable.ic_service_notification)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}

