package com.ululazq.gowescompanion

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ululazq.gowescompanion.ui.GowesNav
import com.ululazq.gowescompanion.ui.theme.GowesTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var openRideId by mutableStateOf<Long?>(null)

    /** Teks bawaan Material, misalnya di pemilih jam, ikut berbahasa Indonesia walau HP memakai bahasa lain. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        applyOverrideConfiguration(
            Configuration().apply {
                fontScale = 0f // 0 berarti tetap mengikuti ukuran huruf HP
                setLocale(Locale.forLanguageTag("id"))
            },
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readRideId(intent)
        setContent {
            GowesTheme { GowesNav(openRideId, onRideOpened = { openRideId = null }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readRideId(intent)
    }

    private fun readRideId(intent: Intent) {
        if (intent.hasExtra(EXTRA_RIDE_ID)) openRideId = intent.getLongExtra(EXTRA_RIDE_ID, 0)
    }

    companion object {
        const val EXTRA_RIDE_ID = "ride_id"
    }
}
