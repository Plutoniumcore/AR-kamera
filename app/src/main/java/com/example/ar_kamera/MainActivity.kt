package com.example.ar_kamera

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ar_kamera.ui.theme.ARkameraTheme
import com.example.ar_kamera.ui.theme.navigation.ARScreen
import com.example.ar_kamera.ui.theme.navigation.HomeScreen as HomeRoute
import com.example.ar_kamera.ui.theme.navigation.OptionsScreen
import com.example.ar_kamera.ui.theme.navigation.QRScreen
import com.example.ar_kamera.ui.theme.screens.HomeScreen
import com.example.ar_kamera.ui.theme.screens.QRScannerScreen
import com.example.ar_kamera.ui.theme.screens.OptionsScreen as OptionsUI

import com.example.ar_kamera.utils.CameraExceptionHandler

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        CameraExceptionHandler.setupGlobalExceptionHandler()

        setContent {
            ARkameraTheme {
                val navController = rememberNavController()
                val context = LocalContext.current

                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->

                    NavHost(
                        navController = navController,
                        startDestination = HomeRoute,
                        modifier = Modifier.padding(innerPadding)
                    ) {

                        // HOME SCREEN
                        composable<HomeRoute> {
                            HomeScreen(navController)
                        }

                        // QR SCANNER SCREEN
                        composable<QRScreen> {
                            QRScannerScreen(
                                onQRCodeScanned = { qrData ->
                                    val intent = Intent(context, ARActivity::class.java).apply {
                                        putExtra("qrData", qrData)
                                    }
                                    context.startActivity(intent)
                                }
                            )
                        }

                        // AR CAMERA SCREEN (Launches traditional XML ARActivity)
                        composable<ARScreen> { backStackEntry ->
                            val arScreen = backStackEntry.toRoute<ARScreen>()
                            val intent = Intent(context, ARActivity::class.java).apply {
                                putExtra("qrData", arScreen.model)
                            }
                            context.startActivity(intent)
                        }

                        // OPTIONS SCREEN
                        composable<OptionsScreen> {
                            OptionsUI(navController)
                        }
                    }
                }
            }
        }
    }
}
