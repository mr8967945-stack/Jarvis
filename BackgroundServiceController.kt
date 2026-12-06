package com.prince.jarvis.background

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

object BackgroundServiceController {
    fun start(context: Context) {
        val intent = Intent(context, JarvisForegroundService::class.java)
            .setAction(JarvisForegroundService.ACTION_START)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stop(context: Context) {
        context.startService(
            Intent(context, JarvisForegroundService::class.java)
                .setAction(JarvisForegroundService.ACTION_STOP)
        )
    }
}
