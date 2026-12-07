package com.example.ar_kamera.ui.theme.navigation

import kotlinx.serialization.Serializable

@Serializable
object HomeScreen

@Serializable
data class ARScreen(
    val model: String
)

@Serializable
object OptionsScreen

@Serializable
object QRScreen
