package com.cinelume.iptv

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.cinelume.iptv.data.DataStoreDisplayPreferencesRepository
import com.cinelume.iptv.data.RoomCatalogRepository
import com.cinelume.iptv.data.local.CineLumeDatabase
import com.cinelume.iptv.ui.CineLumeApp
import com.cinelume.iptv.ui.DeviceFormFactor
import com.cinelume.iptv.ui.state.CineLumeViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val isTv = DeviceFormFactor.isTelevision(this)
        val database = CineLumeDatabase.getInstance(applicationContext)
        val catalogRepository = RoomCatalogRepository(database.dao())
        val displayPreferencesRepository = DataStoreDisplayPreferencesRepository(applicationContext)
        val viewModel = ViewModelProvider(
            this,
            CineLumeViewModel.factory(catalogRepository, displayPreferencesRepository)
        )[CineLumeViewModel::class.java]

        setContent {
            CineLumeApp(
                viewModel = viewModel,
                isTv = isTv
            )
        }
    }
}
