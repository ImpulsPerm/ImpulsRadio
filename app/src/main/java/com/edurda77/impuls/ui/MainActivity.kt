package com.edurda77.impuls.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import com.edurda77.impuls.ui.navigation.NavController
import com.edurda77.impuls.ui.theme.MyApplicationTheme
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalPermissionsApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val permissions = if (Build.VERSION.SDK_INT >= 33) {
            listOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            listOf(
                Manifest.permission.RECORD_AUDIO
            )
        }

        setContent {
            val audioPermissionState = rememberMultiplePermissionsState(permissions)

            LaunchedEffect(Unit) {
                if (!audioPermissionState.allPermissionsGranted) {
                    audioPermissionState.launchMultiplePermissionRequest()
                }
            }

            MyApplicationTheme {
                NavController()
            }
        }
    }
}
