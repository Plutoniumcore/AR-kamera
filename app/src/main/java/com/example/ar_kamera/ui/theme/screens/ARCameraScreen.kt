package com.example.ar_kamera.ui.theme.screens

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.ar_kamera.ArModelRepository
import com.example.ar_kamera.utils.CameraExceptionHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.ar.core.ArCoreApk
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Config
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.UnavailableException
import io.github.sceneview.ar.ARScene
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.ar.rememberARCameraNode
import io.github.sceneview.node.ModelNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelLoader
import io.github.sceneview.rememberNodes



@Composable
fun ARCameraScreen(qrData: String) {
    val context = LocalContext.current
    val activity = context as? Activity

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    if (!hasCameraPermission) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Camera permission is required to display AR content.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                ) {
                    Text("Grant Permission")
                }
            }
        }
        return
    }

    var isArCoreReady by remember { mutableStateOf(false) }
    var arCoreErrorMessage by remember { mutableStateOf<String?>(null) }
    var userRequestedInstall by remember { mutableStateOf(true) }

    fun checkArCoreAvailability() {
        if (activity == null) return

        // 1. Native Check: Verify GPU OpenGL ES 3.0 Hardware Support
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val configInfo = activityManager?.deviceConfigurationInfo
        val openGlEsVersion = configInfo?.reqGlEsVersion ?: 0
        if (openGlEsVersion < 0x00030000) {
            arCoreErrorMessage = "Your GPU driver does not support OpenGL ES 3.0 required for 3D rendering."
            return
        }

        // 2. Native Check: Verify ARCore Availability
        try {
            ArCoreApk.getInstance().checkAvailabilityAsync(context) { availability ->
                if (availability.isSupported) {
                    try {
                        when (ArCoreApk.getInstance().requestInstall(activity, userRequestedInstall)) {
                            ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                                userRequestedInstall = false
                                arCoreErrorMessage = "Google Play Services for AR installation requested. Please complete installation and tap Continue."
                            }
                            ArCoreApk.InstallStatus.INSTALLED -> {
                                isArCoreReady = true
                                arCoreErrorMessage = null
                            }
                        }
                    } catch (e: Exception) {
                        arCoreErrorMessage = "ARCore installation failed: ${e.localizedMessage}"
                    }
                } else {
                    arCoreErrorMessage = "Augmented Reality (ARCore) is not supported on this device hardware."
                }
            }
        } catch (e: UnavailableException) {
            arCoreErrorMessage = "ARCore installation required: ${e.localizedMessage}"
        } catch (_: Exception) {
            arCoreErrorMessage = "Could not initialize ARCore native services."
        }
    }

    LaunchedEffect(Unit) {
        CameraExceptionHandler.setupGlobalExceptionHandler()
        checkArCoreAvailability()
    }

    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val cameraNode = rememberARCameraNode(engine)
    val childNodes = rememberNodes()

    val objectInfo = remember(qrData) { ArModelRepository.getObjectInfo(qrData) }
    val modelFile = objectInfo.assetPath

    var statusText by remember {
        mutableStateOf("Move your phone to detect the floor surface, then tap to place the model.")
    }

    var isModelAnchoredToMarker by remember { mutableStateOf(false) }
    var showFloorGrid by remember { mutableStateOf(true) }
    var isMarkerTrackingEnabled by remember { mutableStateOf(true) }
    var selectedModelScale by remember { mutableFloatStateOf(0.5f) }
    var placementDistanceInput by remember { mutableStateOf("0.8") }
    var heightOffsetInput by remember { mutableStateOf("0.0") }
    val placementDistance = placementDistanceInput.toFloatOrNull() ?: 0.8f
    val heightOffset = heightOffsetInput.toFloatOrNull() ?: 0.0f
    var arSession by remember { mutableStateOf<com.google.ar.core.Session?>(null) }
    val currentField = remember { mutableLongStateOf(0L) } // tracking check throttle
    var currentFrame by remember { mutableStateOf<com.google.ar.core.Frame?>(null) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(300.dp),
                drawerContainerColor = Color(0xFF1A1A1A)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp)
                ) {
                    Text(
                        text = "AR Kamera Settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.4f))

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Show Floor Grid", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                            Text("Toggles surface grid.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = showFloorGrid,
                            onCheckedChange = { showFloorGrid = it }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Image Tracking", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                            Text("Auto-anchors model on target image.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = isMarkerTrackingEnabled,
                            onCheckedChange = { isMarkerTrackingEnabled = it }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(16.dp))

                    Text("Model Scale Size", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedModelScale == 0.2f,
                            onClick = { selectedModelScale = 0.2f },
                            label = { Text("Small (0.2x)") }
                        )
                        FilterChip(
                            selected = selectedModelScale == 0.5f,
                            onClick = { selectedModelScale = 0.5f },
                            label = { Text("Medium (0.5x)") }
                        )
                        FilterChip(
                            selected = selectedModelScale == 1.0f,
                            onClick = { selectedModelScale = 1.0f },
                            label = { Text("Large (1.0x)") }
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(16.dp))

                    Text("Placement Distance (meters)", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = placementDistanceInput,
                        onValueChange = { placementDistanceInput = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = Color(0xFF333333),
                            unfocusedContainerColor = Color(0xFF222222)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Text("Model Height Setting / Offset (meters)", color = Color.White, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedTextField(
                        value = heightOffsetInput,
                        onValueChange = { heightOffsetInput = it },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = Color(0xFF333333),
                            unfocusedContainerColor = Color(0xFF222222)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )



                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            val session = arSession
                            val frame = currentFrame
                            if (session != null && frame != null) {
                                val cameraPose = frame.camera.pose
                                val tx = cameraPose.tx()
                                val tz = cameraPose.tz()

                                val zAxis = cameraPose.zAxis
                                var fx = -zAxis[0]
                                var fz = -zAxis[2]
                                val len = kotlin.math.sqrt((fx * fx + fz * fz).toDouble()).toFloat()
                                if (len > 0.0001f) {
                                    fx /= len
                                    fz /= len
                                } else {
                                    fx = 0f
                                    fz = -1f
                                }

                                val posX = tx + fx * placementDistance
                                val posZ = tz + fz * placementDistance
                                val posY = heightOffset

                                val finalPose = com.google.ar.core.Pose.makeTranslation(posX, posY, posZ)

                                try {
                                    val anchor = session.createAnchor(finalPose)
                                    val anchorNode = AnchorNode(engine = engine, anchor = anchor)

                                    val modelInstance = try {
                                        modelLoader.createModelInstance(assetFileLocation = modelFile)
                                    } catch (_: Exception) {
                                        try {
                                            modelLoader.createModelInstance(assetFileLocation = "models/test_model.glb")
                                        } catch (_: Exception) {
                                            null
                                        }
                                    }

                                    if (modelInstance != null) {
                                        val modelNode = ModelNode(
                                            modelInstance = modelInstance,
                                            scaleToUnits = selectedModelScale
                                        ).apply {
                                            centerOrigin()
                                            isShadowCaster = false
                                            isShadowReceiver = false
                                        }
                                        anchorNode.addChildNode(modelNode)
                                        childNodes.add(anchorNode)
                                        statusText = "Model placed on floor at ${String.format(java.util.Locale.US, "%.1f", placementDistance)}m!"
                                    }
                                } catch (_: Exception) {}
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Place Model In Front of Camera", color = Color.White)
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Button(
                        onClick = {
                            childNodes.clear()
                            isModelAnchoredToMarker = false
                            statusText = "All placed 3D models cleared."
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC3333)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear All Placed Models")
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Close Settings", color = Color.White)
                    }
                }
            }
        }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            ARScene(
                modifier = Modifier.fillMaxSize(),
                engine = engine,
                modelLoader = modelLoader,
                cameraNode = cameraNode,
                childNodes = childNodes,
                planeRenderer = showFloorGrid,
                mainLightNode = remember {
                    io.github.sceneview.node.LightNode(
                        engine = engine,
                        builder = com.google.android.filament.LightManager.Builder(com.google.android.filament.LightManager.Type.DIRECTIONAL)
                            .color(1.0f, 1.0f, 1.0f)
                            .intensity(50_000f)
                            .direction(0.0f, -1.0f, -0.5f)
                            .castShadows(false)
                    )
                },
                sessionConfiguration = { session, config ->
                    try {
                        // Disable depth mode to prevent Camera2 stopRepeating (-38) error on emulators/devices
                        config.depthMode = Config.DepthMode.DISABLED
                    } catch (_: Exception) {
                        config.depthMode = Config.DepthMode.DISABLED
                    }
                    try {
                        config.lightEstimationMode = Config.LightEstimationMode.ENVIRONMENTAL_HDR
                    } catch (_: Exception) {
                        try {
                            config.lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
                        } catch (_: Exception) {
                            try {
                                config.lightEstimationMode = Config.LightEstimationMode.DISABLED
                            } catch (_: Exception) {}
                        }
                    }
                    try {
                        val imageDatabase = AugmentedImageDatabase(session)
                        var addedCount = 0
                        try {
                            context.assets.open("tracking_images/abstract_tracking_image.png").use { stream ->
                                val bmp = android.graphics.BitmapFactory.decodeStream(stream)
                                if (bmp != null) {
                                    imageDatabase.addImage("abstract_tracking_image", bmp, 0.15f)
                                    addedCount++
                                    android.util.Log.i("ARCameraScreen", "[IMAGE TRACKING] Added abstract_tracking_image to database")
                                }
                            }
                        } catch (_: Exception) {}

                        try {
                            val qrBmp = try {
                                context.assets.open("tracking_images/qr_test_tracking_image.jpg").use { android.graphics.BitmapFactory.decodeStream(it) }
                            } catch (_: Exception) {
                                try {
                                    context.assets.open("tracking_images/qr_test_tracking_image.png").use { android.graphics.BitmapFactory.decodeStream(it) }
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            if (qrBmp != null) {
                                imageDatabase.addImage("qr_test_tracking_image", qrBmp, 0.15f)
                                addedCount++
                                android.util.Log.i("ARCameraScreen", "[IMAGE TRACKING] Added qr_test_tracking_image to database")
                            }
                        } catch (_: Exception) {}

                        if (addedCount > 0) {
                            config.augmentedImageDatabase = imageDatabase
                        }
                    } catch (_: Exception) {}
                },
                onSessionCreated = { session ->
                    arSession = session
                },
                onSessionUpdated = { session, frame ->
                    arSession = session
                    currentFrame = frame
                    if (isMarkerTrackingEnabled) {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - currentField.longValue > 250) {
                            currentField.longValue = currentTime
                            val allTrackedImages = frame.getUpdatedTrackables(AugmentedImage::class.java)
                            if (allTrackedImages.isNotEmpty()) {
                                allTrackedImages.forEach { img ->
                                    android.util.Log.d("ARCameraScreen", "[IMAGE TRACKING] Image: '${img.name}' | State: ${img.trackingState} | Method: ${img.trackingMethod}")
                                }
                            }
                            if (!isModelAnchoredToMarker) {
                                val activeImages = allTrackedImages.filter {
                                    it.trackingState == TrackingState.TRACKING
                                }
                                activeImages.forEach { augmentedImage ->
                                    try {
                                        android.util.Log.i("ARCameraScreen", "[IMAGE TRACKING] TARGET DETECTED: '${augmentedImage.name}'! Automatically placing model...")
                                        val anchor = augmentedImage.createAnchor(augmentedImage.centerPose)
                                        val anchorNode = AnchorNode(engine = engine, anchor = anchor)

                                        val modelInstance = try {
                                            modelLoader.createModelInstance(assetFileLocation = modelFile)
                                        } catch (_: Exception) {
                                            try {
                                                modelLoader.createModelInstance(assetFileLocation = "models/test_model.glb")
                                            } catch (_: Exception) {
                                                null
                                            }
                                        }

                                        if (modelInstance != null) {
                                            val modelNode = ModelNode(
                                                modelInstance = modelInstance,
                                                scaleToUnits = selectedModelScale
                                            ).apply {
                                                centerOrigin()
                                                isShadowCaster = false
                                                isShadowReceiver = false
                                            }
                                            anchorNode.addChildNode(modelNode)
                                            childNodes.add(anchorNode)
                                            isModelAnchoredToMarker = true
                                            statusText = "Target '${augmentedImage.name}' tracked! Model automatically placed."
                                            android.util.Log.i("ARCameraScreen", "[IMAGE TRACKING] SUCCESS: Placed 3D model on '${augmentedImage.name}'")
                                        }
                                    } catch (e: Exception) {
                                        android.util.Log.e("ARCameraScreen", "[IMAGE TRACKING] Exception automatically placing model", e)
                                    }
                                }
                            }
                        }
                    }
                },
                onSessionFailed = { exception ->
                    if (CameraExceptionHandler.isCameraOrArCoreSessionException(exception)) {
                        android.util.Log.w("ARCameraScreen", "Suppressed non-fatal Camera2 / ARCore stopRepeating session exception", exception)
                    } else {
                        isArCoreReady = false
                        arCoreErrorMessage = "ARCore session failed: ${exception.localizedMessage}. Tap below to reinstall AR services."
                    }
                },
                onViewCreated = {
                    val activeIndirectLight = indirectLight ?: environment.indirectLight ?: try {
                        com.google.android.filament.IndirectLight.Builder()
                            .irradiance(3, floatArrayOf(
                                1.0f, 1.0f, 1.0f,
                                0.0f, 0.0f, 0.0f,
                                0.0f, 0.0f, 0.0f,
                                0.0f, 0.0f, 0.0f
                            ))
                            .intensity(50_000f)
                            .build(engine)
                    } catch (_: Exception) {
                        null
                    }
                    if (activeIndirectLight != null) {
                        indirectLight = activeIndirectLight
                        scene.indirectLight = activeIndirectLight
                    }
                    onTouchEvent = { motionEvent, _ ->
                        if (motionEvent.action == MotionEvent.ACTION_UP) {
                            val frame = currentFrame
                            val trackedImages = frame?.getUpdatedTrackables(AugmentedImage::class.java)?.filter {
                                it.trackingState == TrackingState.TRACKING
                            } ?: emptyList()

                            if (trackedImages.isNotEmpty()) {
                                val augmentedImage = trackedImages.first()
                                try {
                                    val session = arSession
                                    if (session != null) {
                                        val anchor = augmentedImage.createAnchor(augmentedImage.centerPose)
                                        val anchorNode = AnchorNode(engine = engine, anchor = anchor)

                                        val modelInstance = try {
                                            modelLoader.createModelInstance(assetFileLocation = modelFile)
                                        } catch (_: Exception) {
                                            try {
                                                modelLoader.createModelInstance(assetFileLocation = "models/test_model.glb")
                                            } catch (_: Exception) {
                                                null
                                            }
                                        }

                                        if (modelInstance != null) {
                                            val modelNode = ModelNode(
                                                modelInstance = modelInstance,
                                                scaleToUnits = selectedModelScale
                                            ).apply {
                                                centerOrigin()
                                                isShadowCaster = false
                                                isShadowReceiver = false
                                            }
                                            anchorNode.addChildNode(modelNode)
                                            childNodes.add(anchorNode)
                                            isModelAnchoredToMarker = true
                                            statusText = "Model placed on target image!"
                                        }
                                    }
                                } catch (_: Exception) {}
                            } else {
                                statusText = "Please point camera at a target image to place model."
                            }
                        }
                        true
                    }
                }
            )

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.Black.copy(alpha = 0.7f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            coroutineScope.launch { drawerState.open() }
                        },
                        contentPadding = PaddingValues(8.dp),
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Text("⚙ Settings", color = Color.White)
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Object: ${objectInfo.objectName}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Model: ${objectInfo.modelName}",
                            color = Color.LightGray,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = statusText,
                            color = Color.LightGray,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            Card(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .width(160.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color.Black.copy(alpha = 0.7f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text(
                        text = "Details",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = Color.Gray.copy(alpha = 0.4f))
                    Spacer(modifier = Modifier.height(6.dp))
                    objectInfo.metadata.forEach { (key, value) ->
                        Text(
                            text = "$key: $value",
                            color = Color.LightGray,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (!isArCoreReady) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black.copy(alpha = 0.9f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = arCoreErrorMessage ?: "Checking Google Play Services for AR...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(
                                onClick = {
                                    userRequestedInstall = true
                                    checkArCoreAvailability()
                                }
                            ) {
                                Text(if (arCoreErrorMessage != null) "Retry / Install AR Services" else "Check Again")
                            }
                        }
                    }
                }
            }
        }
    }
}
