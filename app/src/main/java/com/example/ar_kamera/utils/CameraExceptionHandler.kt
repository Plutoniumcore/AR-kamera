package com.example.ar_kamera.utils

import android.util.Log

object CameraExceptionHandler {
    private const val TAG = "CameraExceptionHandler"

    /**
     * Checks if a given Throwable or any of its cause chain / stack trace originates from
     * non-fatal Camera2 or ARCore session teardown race conditions (e.g. stopRepeating on closed session).
     */
    fun isCameraOrArCoreSessionException(throwable: Throwable?): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            val msg = current.message ?: ""
            val className = current.javaClass.name
            val stringVal = current.toString()
            val stackTraceStr = Log.getStackTraceString(current)
            if (msg.contains("Session has been closed", ignoreCase = true) ||
                msg.contains("stopRepeating", ignoreCase = true) ||
                msg.contains("stopping repeating", ignoreCase = true) ||
                msg.contains("cancelRequest", ignoreCase = true) ||
                msg.contains("CameraAccessException", ignoreCase = true) ||
                msg.contains("CAMERA_ERROR", ignoreCase = true) ||
                msg.contains("Function not implemented", ignoreCase = true) ||
                msg.contains("Error clearing streaming request", ignoreCase = true) ||
                msg.contains("-38") ||
                stringVal.contains("CameraAccessException", ignoreCase = true) ||
                stringVal.contains("stopping repeating", ignoreCase = true) ||
                stringVal.contains("cancelRequest", ignoreCase = true) ||
                className.contains("CameraAccessException", ignoreCase = true) ||
                stackTraceStr.contains("stopRepeating", ignoreCase = true) ||
                stackTraceStr.contains("stopping repeating", ignoreCase = true) ||
                stackTraceStr.contains("cancelRequest", ignoreCase = true) ||
                stackTraceStr.contains("CameraCaptureSessionImpl", ignoreCase = true) ||
                stackTraceStr.contains("CameraDeviceImpl", ignoreCase = true) ||
                stackTraceStr.contains("ICameraDeviceUserWrapper", ignoreCase = true) ||
                (stackTraceStr.contains("CameraCaptureSession", ignoreCase = true) &&
                        (stackTraceStr.contains("closed", ignoreCase = true) ||
                         stackTraceStr.contains("error", ignoreCase = true) ||
                         stackTraceStr.contains("cancel", ignoreCase = true) ||
                         stackTraceStr.contains("stop", ignoreCase = true)))
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    /**
     * Sets up global uncaught exception handler to catch and log harmless background thread
     * exceptions (such as DefaultDispatcher-worker) resulting from Camera2/ARCore session teardown.
     */
    fun setupGlobalExceptionHandler() {
        val existingHandler = Thread.getDefaultUncaughtExceptionHandler()
        // Prevent duplicate handler wrapping if already set to CameraExceptionHandler
        if (existingHandler?.javaClass?.name?.contains("CameraExceptionHandler") == true) {
            return
        }

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (isCameraOrArCoreSessionException(throwable)) {
                Log.w(TAG, "Suppressed non-fatal Camera2 / ARCore session exception on thread '${thread.name}'", throwable)
            } else {
                existingHandler?.uncaughtException(thread, throwable)
            }
        }
    }
}
