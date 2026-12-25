package com.ululazq.gowescompanion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Text("Gowes Companion") }
    }

    companion object {
        const val EXTRA_RIDE_ID = "ride_id"
    }
}
