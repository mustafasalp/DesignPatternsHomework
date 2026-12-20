package com.puzzlequest

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.puzzlequest.ui.navigation.PuzzleQuestApp
import com.puzzlequest.ui.theme.PuzzleQuestTheme
import com.puzzlequest.ui.viewmodel.GameViewModel
import com.puzzlequest.ui.viewmodel.GameViewModelFactory

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PuzzleQuestTheme {
                val gameViewModel: GameViewModel = viewModel(
                    factory = GameViewModelFactory(applicationContext)
                )
                PuzzleQuestApp(viewModel = gameViewModel)
            }
        }
    }
}
