package com.pondersource.androidsolidservices.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.RequiresApi
import com.pondersource.androidsolidservices.R

/**
 * Utility class for handling battery optimization settings.
 * Helps ensure the app can run reliably in the background by requesting
 * exemption from battery optimization restrictions.
 */
object BatteryOptimizationHelper {

    /**
     * Checks if the app is currently ignoring battery optimizations.
     * 
     * @param context The application context
     * @return true if the app is ignoring battery optimizations, false otherwise
     */
    @RequiresApi(Build.VERSION_CODES.M)
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Requests the user to whitelist the app from battery optimizations.
     * Opens the system settings screen where the user can grant the exemption.
     * 
     * @param context The application context (can be Application or Activity context)
     */
    @RequiresApi(Build.VERSION_CODES.M)
    fun requestBatteryOptimizationExemption(context: Context) {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    /**
     * Opens the battery optimization settings page for the app.
     * This is useful if the user needs to manually configure settings
     * or if the request dialog doesn't appear.
     * 
     * @param context The application context (can be Application or Activity context)
     */
    @RequiresApi(Build.VERSION_CODES.M)
    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent().apply {
            action = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    /**
     * Checks if battery optimization checking is available on this device.
     * Battery optimization APIs are available from Android M (API 23) onwards.
     * 
     * @return true if battery optimization APIs are available, false otherwise
     */
    fun isBatteryOptimizationAvailable(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
    }

    /**
     * Gets a user-friendly explanation of why battery optimization exemption is needed.
     * 
     * @param context The application context
     * @return A string explaining why the app needs battery optimization exemption
     */
    fun getBatteryOptimizationExplanation(context: Context): String {
        return context.getString(R.string.battery_optimization_explanation)
    }
}

