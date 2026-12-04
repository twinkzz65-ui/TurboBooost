package com.ghostnet.game

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.ghostnet.game.ui.DesktopScreen
import com.ghostnet.game.ui.GameViewModel
import com.ghostnet.game.ui.GhostNetTheme
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GhostNetTheme {
                val vm: GameViewModel = viewModel()
                DesktopScreen(vm)
            }
        }
    }
}
