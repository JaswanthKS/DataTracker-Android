package com.datatrackerapp.usage

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import com.datatrackerapp.usage.data.Prefs
import com.datatrackerapp.usage.service.LiveSpeedService
import com.datatrackerapp.usage.ui.TrackerApp
import com.datatrackerapp.usage.ui.TrackerTheme
import com.datatrackerapp.usage.ui.applyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyTheme(Prefs.amoled(this), Prefs.accent(this))
        enableEdgeToEdge()
        // Restart the live notification if the user left it on.
        val notifOk = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (Prefs.liveOn(this) && notifOk) LiveSpeedService.start(this)
        setContent { TrackerTheme { TrackerApp() } }
    }
}
