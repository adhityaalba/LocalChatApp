package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.ChatScreen
import com.example.ui.SettingsScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.viewmodel.ChatViewModel

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize central database, datastore, repositories and inference singletons
        ServiceLocator.initialize(applicationContext)

        enableEdgeToEdge()

        setContent {
            MyApplicationTheme {
                // Initialize the Shared ViewModel
                val chatViewModel: ChatViewModel = viewModel()
                val navController = rememberNavController()

                NavHost(
                    navController = navController,
                    startDestination = "chat",
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable("chat") {
                        ChatScreen(
                            viewModel = chatViewModel,
                            onNavigateToSettings = {
                                navController.navigate("settings")
                            }
                        )
                    }

                    composable("settings") {
                        SettingsScreen(
                            viewModel = chatViewModel,
                            onNavigateBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                }


            }
        }
    }
}
