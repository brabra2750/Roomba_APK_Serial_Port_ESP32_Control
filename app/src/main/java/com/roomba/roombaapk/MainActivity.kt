package com.roomba.roombaapk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.roomba.roombaapk.notifications.RoombaAppVisibility
import com.roomba.roombaapk.ui.RoombaApp

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        RoombaAppVisibility.isForeground = true
    }

    override fun onStop() {
        RoombaAppVisibility.isForeground = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RoombaApp()
        }
    }
}
