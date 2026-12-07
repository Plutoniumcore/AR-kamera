package com.example.ar_kamera

import android.app.Application
import com.example.ar_kamera.utils.CameraExceptionHandler

class ARApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CameraExceptionHandler.setupGlobalExceptionHandler()
    }
}
