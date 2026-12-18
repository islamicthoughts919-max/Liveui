package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.LiveTvApp
import com.example.ui.LiveTvViewModel
import com.example.ui.theme.LiveTvTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as LiveTvApplication).container
        val viewModel = ViewModelProvider(
            this,
            LiveTvViewModel.Factory(
                addonRepository = appContainer.addonRepository,
                channelRepository = appContainer.channelRepository,
                appPreferences = appContainer.preferences
            )
        )[LiveTvViewModel::class.java]

        setContent {
            LiveTvTheme {
                LiveTvApp(
                    viewModel = viewModel,
                    okHttpClient = appContainer.apiClient.okHttpClient
                )
            }
        }
    }
}
