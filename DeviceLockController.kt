package com.prince.jarvis.phonecontrol

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

class DeviceLockController(private val context: Context) {
    private val admin = ComponentName(context, JarvisDeviceAdminReceiver::class.java)
    private val policy = context.getSystemService(DevicePolicyManager::class.java)

    fun isAdminEnabled(): Boolean = policy.isAdminActive(admin)

    fun activationIntent(): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
        putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
        putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
            "Enable Jarvis only if you want the voice command to lock this device.")
    }

    /** Call only after explicit user command/confirmation and after admin activation. */
    fun lockNow(): Result<Unit> = runCatching {
        check(isAdminEnabled()) { "Activate Jarvis device-admin permission first." }
        policy.lockNow()
    }
}

/** Android restricts third-party apps from silently toggling mobile data/Wi-Fi on modern versions. */
object NetworkSettingsController {
    fun openInternetSettings(context: Context) {
        val intent = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun openConnectivityPanel(context: Context) {
        val intent = if (android.os.Build.VERSION.SDK_INT >= 29) {
            Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
        } else Intent(Settings.ACTION_WIRELESS_SETTINGS)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
