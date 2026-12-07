package com.example.ar_kamera

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.ar.core.ArCoreApk
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Config
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.UnavailableException
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.ar.node.AnchorNode
import io.github.sceneview.model.ModelInstance
import io.github.sceneview.node.ModelNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

import com.example.ar_kamera.utils.CameraExceptionHandler

class ARActivity : AppCompatActivity() {

    private lateinit var arSceneView: ARSceneView
    private lateinit var tvArTitle: TextView
    private lateinit var tvArStatus: TextView
    private lateinit var layoutError: LinearLayout
    private lateinit var tvErrorMessage: TextView
    private lateinit var btnRetry: Button

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var btnOpenMenu: ImageButton
    private lateinit var btnCloseMenu: Button
    private lateinit var btnClearScene: Button
    private lateinit var switchShowGrid: SwitchCompat
    private lateinit var switchMarkerTracking: SwitchCompat
    private lateinit var rgModelScale: RadioGroup
    private lateinit var rgPlacementDistance: RadioGroup
    private lateinit var btnPlaceInFront: Button
    private lateinit var tvMetadataList: TextView

    private var qrData: String = ""
    private var objectInfo: ArObjectInfo = ArModelRepository.getObjectInfo("")
    private var isArCoreReady = false
    private var userRequestedInstall = true
    private var preloadedModelInstance: ModelInstance? = null
    private var modelFile: String = "models/test_model.glb"
    private var selectedModelScale = 0.5f
    private var isMarkerTrackingEnabled = true
    private var placementDistance: Float = 0.8f
    private var isModelAnchoredToMarker = false
    private var mainLightNode: io.github.sceneview.node.LightNode? = null
    private var currentSession: com.google.ar.core.Session? = null
    private var currentFrame: com.google.ar.core.Frame? = null
    private var isDatabaseConfigured = false
    private var lastTrackingCheckTime = 0L

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Log.d(TAG, "Camera permission granted by user.")
            checkAndInitializeAR()
        } else {
            Log.w(TAG, "Camera permission denied by user.")
            showError("Camera permission is required to display AR content.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CameraExceptionHandler.setupGlobalExceptionHandler()
        setContentView(R.layout.activity_ar)
        Log.d(TAG, "ARActivity onCreate started.")

        qrData = intent.getStringExtra("qrData") ?: ""
        objectInfo = ArModelRepository.getObjectInfo(qrData)
        modelFile = objectInfo.assetPath

        initViews()
        setupListeners()

        checkAndInitializeAR()
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "ARActivity onResume invoked.")
        if (!isArCoreReady) {
            Log.d(TAG, "Re-checking ARCore availability on resume...")
            checkAndInitializeAR()
        }
    }

    override fun onPause() {
        super.onPause()
        Log.d(TAG, "ARActivity onPause invoked.")
        // Note: ARSceneView handles session lifecycle automatically via arSceneView.lifecycle = lifecycle.
        // Explicitly calling session.pause() here creates race conditions in Camera2 background threads.
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "ARActivity onDestroy invoked.")
        // Note: ARSceneView handles session cleanup automatically via arSceneView.lifecycle = lifecycle.
        // Explicitly calling session.close() or removing lifecycle observer here causes CameraCaptureSessionImpl.stopRepeating race conditions.
    }

    private fun initViews() {
        arSceneView = findViewById(R.id.arSceneView)
        setupArSceneView()
        arSceneView.lifecycle = lifecycle

        tvArTitle = findViewById(R.id.tvArTitle)
        tvArStatus = findViewById(R.id.tvArStatus)
        layoutError = findViewById(R.id.layoutError)
        tvErrorMessage = findViewById(R.id.tvErrorMessage)
        btnRetry = findViewById(R.id.btnRetry)
        tvMetadataList = findViewById(R.id.tvMetadataList)

        val metadataText = objectInfo.metadata.entries.joinToString("\n") { "${it.key}: ${it.value}" }
        tvMetadataList.text = metadataText
        tvArTitle.text = "Object: ${objectInfo.objectName} | Model: ${objectInfo.modelName}"

        drawerLayout = findViewById(R.id.drawerLayout)
        btnOpenMenu = findViewById(R.id.btnOpenMenu)
        btnCloseMenu = findViewById(R.id.btnCloseMenu)
        btnClearScene = findViewById(R.id.btnClearScene)
        switchShowGrid = findViewById(R.id.switchShowGrid)
        switchMarkerTracking = findViewById(R.id.switchMarkerTracking)
        rgModelScale = findViewById(R.id.rgModelScale)
        rgPlacementDistance = findViewById(R.id.rgPlacementDistance)
        btnPlaceInFront = findViewById(R.id.btnPlaceInFront)
    }

    private fun setupListeners() {
        btnOpenMenu.setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }
        btnCloseMenu.setOnClickListener { drawerLayout.closeDrawer(GravityCompat.START) }

        switchShowGrid.setOnCheckedChangeListener { _, isChecked ->
            arSceneView.planeRenderer.isEnabled = isChecked
            Log.d(TAG, "Floor grid renderer toggled: $isChecked")
        }

        switchMarkerTracking.setOnCheckedChangeListener { _, isChecked ->
            isMarkerTrackingEnabled = isChecked
            Log.d(TAG, "Marker tracking toggled: $isChecked")
        }

        rgModelScale.setOnCheckedChangeListener { _, checkedId ->
            selectedModelScale = when (checkedId) {
                R.id.rbScaleSmall -> 0.2f
                R.id.rbScaleLarge -> 1.0f
                else -> 0.5f
            }
            Log.d(TAG, "Model scale selected: $selectedModelScale")
        }

        rgPlacementDistance.setOnCheckedChangeListener { _, checkedId ->
            placementDistance = when (checkedId) {
                R.id.rbDistClose -> 0.5f
                R.id.rbDistFar -> 1.2f
                else -> 0.8f
            }
            Log.d(TAG, "Placement distance selected: $placementDistance")
        }

        btnPlaceInFront.setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            placeModelInFrontOfCamera(placementDistance, 0.0f)
        }

        btnClearScene.setOnClickListener {
            val light = mainLightNode
            arSceneView.childNodes.filter { it != light }.forEach { node ->
                arSceneView.removeChildNode(node)
            }
            if (light != null && light !in arSceneView.childNodes) {
                arSceneView.addChildNode(light)
            }
            isModelAnchoredToMarker = false
            tvArStatus.text = "All placed 3D models cleared."
            Log.d(TAG, "Cleared all placed models from scene.")
        }

        btnRetry.setOnClickListener {
            Log.d(TAG, "Retry button clicked by user.")
            userRequestedInstall = true
            checkAndInitializeAR()
        }
    }

    private fun checkAndInitializeAR() {
        Log.d(TAG, "Checking permissions, GPU capabilities, and ARCore availability...")

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Log.d(TAG, "Camera permission missing. Launching permission request launcher.")
            permissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }

        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val openGlEsVersion = activityManager?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        Log.d(TAG, "Detected OpenGL ES version: 0x${Integer.toHexString(openGlEsVersion)}")
        if (openGlEsVersion < 0x00030000) {
            Log.e(TAG, "GPU driver does not support OpenGL ES 3.0 required by Filament.")
            showError("Your GPU driver does not support OpenGL ES 3.0 required for 3D rendering.")
            return
        }

        try {
            ArCoreApk.getInstance().checkAvailabilityAsync(this) { availability ->
                Log.d(TAG, "ARCore availability status: $availability")
                if (availability.isSupported) {
                    try {
                        when (ArCoreApk.getInstance().requestInstall(this, userRequestedInstall)) {
                            ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                                Log.i(TAG, "ARCore Play Store installation requested.")
                                userRequestedInstall = false
                                showError("Google Play Services for AR installation requested. Complete installation and tap Retry.")
                            }
                            ArCoreApk.InstallStatus.INSTALLED -> {
                                Log.i(TAG, "ARCore Play Services is installed and ready.")
                                isArCoreReady = true
                                layoutError.visibility = View.GONE
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Exception during ARCore requestInstall", e)
                        showError("ARCore installation failed: ${e.localizedMessage}")
                    }
                } else {
                    Log.e(TAG, "Device hardware does not support ARCore.")
                    showError("Augmented Reality (ARCore) is not supported on this device hardware.")
                }
            }
        } catch (e: UnavailableException) {
            Log.e(TAG, "ARCore UnavailableException caught", e)
            showError("ARCore installation required: ${e.localizedMessage}")
        } catch (e: Exception) {
            Log.e(TAG, "Native exception checking ARCore availability", e)
            showError("Could not initialize ARCore native services.")
        }
    }

    private fun setupArSceneView() {
        Log.d(TAG, "Setting up ARSceneView session and callbacks...")
        arSceneView.planeRenderer.isEnabled = true

        // Ensure ambient indirect light and main directional light are added to Filament scene
        try {
            val ambientIndirectLight = com.google.android.filament.IndirectLight.Builder()
                .irradiance(3, floatArrayOf(
                    1.0f, 1.0f, 1.0f,
                    0.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 0.0f,
                    0.0f, 0.0f, 0.0f
                ))
                .intensity(50_000f)
                .build(arSceneView.engine)
            arSceneView.indirectLight = ambientIndirectLight
            arSceneView.scene.indirectLight = ambientIndirectLight
        } catch (e: Exception) {
            Log.w(TAG, "Could not build custom indirect light", e)
        }

        try {
            val mainLight = io.github.sceneview.node.LightNode(
                engine = arSceneView.engine,
                builder = com.google.android.filament.LightManager.Builder(com.google.android.filament.LightManager.Type.DIRECTIONAL)
                    .color(1.0f, 1.0f, 1.0f)
                    .intensity(100_000f)
                    .direction(0.0f, -1.0f, -0.5f)
                    .castShadows(false)
            )
            mainLightNode = mainLight
            arSceneView.addChildNode(mainLight)
        } catch (e: Exception) {
            Log.w(TAG, "Could not add main directional light node", e)
        }

        arSceneView.onSessionCreated = { session ->
            Log.i(TAG, "ARCore Session created successfully: $session")
            if (arSceneView.indirectLight != null) {
                arSceneView.scene.indirectLight = arSceneView.indirectLight
            }
        }
        arSceneView.onSessionResumed = { session ->
            Log.i(TAG, "ARCore Session resumed: $session")
        }
        arSceneView.onSessionPaused = { session ->
            Log.i(TAG, "ARCore Session paused: $session")
        }
        arSceneView.onSessionFailed = { exception ->
            if (CameraExceptionHandler.isCameraOrArCoreSessionException(exception)) {
                Log.w(TAG, "Suppressed non-fatal Camera2 / ARCore stopRepeating session exception", exception)
            } else {
                Log.e(TAG, "ARCore Session failed with native exception", exception)
                showError("ARCore session failed: ${exception.localizedMessage}")
            }
        }

        arSceneView.onSessionConfigChanged = { session, config ->
            Log.d(TAG, "Configuring ARCore session settings...")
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
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to configure lightEstimationMode", e)
                }
            }

            // Configure Augmented Image Database if not already configured
            if (!isDatabaseConfigured) {
                configureTrackingImageDatabase(session, config)
                isDatabaseConfigured = true
            }
        }

        arSceneView.onSessionUpdated = { session, frame ->
            currentSession = session
            currentFrame = frame

            if (isMarkerTrackingEnabled) {
                val currentTime = System.currentTimeMillis()
                if (currentTime - lastTrackingCheckTime > 250) {
                    lastTrackingCheckTime = currentTime

                    val allTrackedImages = frame.getUpdatedTrackables(AugmentedImage::class.java)
                    if (allTrackedImages.isNotEmpty()) {
                        allTrackedImages.forEach { img ->
                            Log.d(TAG, "[IMAGE TRACKING] Image: '${img.name}' | State: ${img.trackingState} | Method: ${img.trackingMethod}")
                        }
                    }

                    if (!isModelAnchoredToMarker) {
                        val activeImages = allTrackedImages.filter {
                            it.trackingState == TrackingState.TRACKING
                        }

                        activeImages.forEach { augmentedImage ->
                            val name = augmentedImage.name
                            try {
                                Log.i(TAG, "[IMAGE TRACKING] TARGET DETECTED: '$name' (${augmentedImage.trackingMethod})! Automatically placing 3D model...")
                                val anchor = augmentedImage.createAnchor(augmentedImage.centerPose)
                                val anchorNode = AnchorNode(engine = arSceneView.engine, anchor = anchor)
                                val modelNode = createModelNode()

                                if (modelNode != null) {
                                    anchorNode.addChildNode(modelNode)
                                    arSceneView.addChildNode(anchorNode)
                                    isModelAnchoredToMarker = true
                                    tvArStatus.text = "Target '$name' tracked! Model automatically placed."
                                    Log.i(TAG, "[IMAGE TRACKING] SUCCESS: Automatically anchored 3D model node on target image '$name'.")
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "[IMAGE TRACKING] Exception automatically placing model on tracked image", e)
                            }
                        }
                    }
                }
            }
        }

        preloadModelAsset()

        arSceneView.onTouchEvent = { motionEvent, _ ->
            if (motionEvent.action == MotionEvent.ACTION_UP && isArCoreReady) {
                Log.d(TAG, "Screen tapped at x=${motionEvent.x}, y=${motionEvent.y}")

                val frame = currentFrame

                val trackedImages = frame?.getUpdatedTrackables(AugmentedImage::class.java)?.filter {
                    it.trackingState == TrackingState.TRACKING
                } ?: emptyList()

                if (trackedImages.isNotEmpty() && currentSession != null) {
                    val augmentedImage = trackedImages.first()
                    try {
                        val anchor = augmentedImage.createAnchor(augmentedImage.centerPose)
                        val anchorNode = AnchorNode(engine = arSceneView.engine, anchor = anchor)
                        val modelNode = createModelNode()

                        if (modelNode != null) {
                            anchorNode.addChildNode(modelNode)
                            arSceneView.addChildNode(anchorNode)
                            isModelAnchoredToMarker = true
                            tvArStatus.text = "Model anchored directly on tracked image target!"
                            Log.i(TAG, "Successfully placed model directly on tracked image target via tap.")
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error placing model via tap on tracked image", e)
                    }
                } else if (frame != null) {
                    val hitResults = frame.hitTest(motionEvent)
                    val groundHit = hitResults.firstOrNull { hit ->
                        val trackable = hit.trackable
                        trackable is Plane &&
                                trackable.isPoseInPolygon(hit.hitPose) &&
                                trackable.trackingState == TrackingState.TRACKING &&
                                (trackable.type == Plane.Type.HORIZONTAL_UPWARD_FACING || trackable.type == Plane.Type.HORIZONTAL_DOWNWARD_FACING)
                    } ?: hitResults.firstOrNull { hit ->
                        val trackable = hit.trackable
                        trackable is Plane && trackable.isPoseInPolygon(hit.hitPose) && trackable.trackingState == TrackingState.TRACKING
                    }

                    if (groundHit != null) {
                        try {
                            val anchor = groundHit.createAnchor()
                            val anchorNode = AnchorNode(engine = arSceneView.engine, anchor = anchor)
                            val modelNode = createModelNode()

                            if (modelNode != null) {
                                anchorNode.addChildNode(modelNode)
                                arSceneView.addChildNode(anchorNode)
                                isModelAnchoredToMarker = true
                                tvArStatus.text = "Model placed on detected ground surface!"
                                Log.i(TAG, "Successfully placed 3D model on detected ground plane.")
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error placing model on detected ground plane", e)
                        }
                    } else {
                        Log.i(TAG, "No ground plane detected under tap point. Placing model in front of camera.")
                        placeModelInFrontOfCamera(placementDistance)
                    }
                }
            }
            true
        }
    }

    private fun configureTrackingImageDatabase(session: com.google.ar.core.Session, config: Config) {
        try {
            val imageDatabase = AugmentedImageDatabase(session)
            var addedCount = 0

            // 1. Load abstract_tracking_image.png
            try {
                assets.open("tracking_images/abstract_tracking_image.png").use { stream ->
                    val abstractBitmap = BitmapFactory.decodeStream(stream)
                    if (abstractBitmap != null) {
                        imageDatabase.addImage("abstract_tracking_image", abstractBitmap, 0.8f)
                        addedCount++
                        Log.i(TAG, "[IMAGE TRACKING] Loaded 'abstract_tracking_image.png' into AugmentedImageDatabase")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "[IMAGE TRACKING] Failed loading Fact_tracking_image.png", e)
            }

            // 2. Load qr_test_tracking_image (.jpg or .png)
            try {
                val qrBitmap = try {
                    assets.open("tracking_images/qr_test_tracking_image.jpg").use { BitmapFactory.decodeStream(it) }
                } catch (_: Exception) {
                    try {
                        assets.open("tracking_images/qr_test_tracking_image.png").use { BitmapFactory.decodeStream(it) }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (qrBitmap != null) {
                    imageDatabase.addImage("qr_test_tracking_image", qrBitmap, 0.15f)
                    addedCount++
                    Log.i(TAG, "[IMAGE TRACKING] Loaded 'qr_test_tracking_image' into AugmentedImageDatabase")
                }
            } catch (e: Exception) {
                Log.w(TAG, "[IMAGE TRACKING] Failed loading qr_test_tracking_image", e)
            }

            if (addedCount > 0) {
                config.augmentedImageDatabase = imageDatabase
                Log.i(TAG, "[IMAGE TRACKING] AugmentedImageDatabase successfully configured with $addedCount target images.")
                tvArStatus.text = "Point camera at target image or surface..."
            } else {
                Log.e(TAG, "[IMAGE TRACKING] Failed to load any tracking images from assets.")
                tvArStatus.text = "Error loading tracking image asset."
            }
        } catch (e: Exception) {
            Log.e(TAG, "[IMAGE TRACKING] Exception configuring tracking image database", e)
            tvArStatus.text = "Error configuring tracking image database."
        }
    }

    private fun preloadModelAsset() {
        Log.d(TAG, "Preloading 3D model asset: $modelFile")
        try {
            preloadedModelInstance = arSceneView.modelLoader.createModelInstance(assetFileLocation = modelFile)
            Log.i(TAG, "Preloaded 3D model asset successfully: $modelFile")
        } catch (e: Exception) {
            Log.w(TAG, "Primary 3D model file $modelFile not found. Trying fallback model...", e)
            loadModelFallback()
        }
    }

    private fun loadModelFallback(): ModelInstance? {
        return try {
            val fallbackInstance = arSceneView.modelLoader.createModelInstance(assetFileLocation = "models/test_model.glb")
            preloadedModelInstance = fallbackInstance
            Log.i(TAG, "Successfully preloaded fallback 3D model: models/test_model.glb")
            fallbackInstance
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load fallback 3D model assets/models/test_model.glb", e)
            null
        }
    }

    private fun createModelNode(): ModelNode? {
        val instance = try {
            arSceneView.modelLoader.createModelInstance(assetFileLocation = modelFile)
        } catch (_: Exception) {
            try {
                arSceneView.modelLoader.createModelInstance(assetFileLocation = "models/test_model.glb")
            } catch (_: Exception) {
                null
            }
        } ?: return null

        return ModelNode(
            modelInstance = instance,
            scaleToUnits = selectedModelScale
        ).apply {
            centerOrigin()
            isShadowCaster = false
            isShadowReceiver = false
        }
    }

    private fun placeModelInFrontOfCamera(distance: Float = placementDistance, heightOffset: Float = 0.0f) {
        if (!isArCoreReady) return
        val session = currentSession ?: arSceneView.session ?: return
        val frame = currentFrame ?: return

        // 1. Try ground surface hit test at screen center
        val width = arSceneView.width.toFloat()
        val height = arSceneView.height.toFloat()
        if (width > 0 && height > 0) {
            val centerHits = frame.hitTest(width / 2f, height / 2f)
            val groundHit = centerHits.firstOrNull { hit ->
                val trackable = hit.trackable
                trackable is Plane &&
                        trackable.isPoseInPolygon(hit.hitPose) &&
                        trackable.trackingState == TrackingState.TRACKING
            }

            if (groundHit != null) {
                try {
                    val anchor = groundHit.createAnchor()
                    val anchorNode = AnchorNode(engine = arSceneView.engine, anchor = anchor)
                    val modelNode = createModelNode()

                    if (modelNode != null) {
                        anchorNode.addChildNode(modelNode)
                        arSceneView.addChildNode(anchorNode)
                        isModelAnchoredToMarker = true
                        tvArStatus.text = "Model placed on detected ground plane!"
                        Log.i(TAG, "Placed 3D model on detected ground plane via center hit test.")
                        return
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Exception placing model on ground plane via center hit test", e)
                }
            }
        }

        // 2. Fallback camera forward placement if no ground plane hit at center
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

        val posX = tx + fx * distance
        val posZ = tz + fz * distance
        val posY = heightOffset

        val finalPose = com.google.ar.core.Pose.makeTranslation(posX, posY, posZ)

        try {
            val anchor = session.createAnchor(finalPose)
            val anchorNode = AnchorNode(engine = arSceneView.engine, anchor = anchor)
            val modelNode = createModelNode()

            if (modelNode != null) {
                anchorNode.addChildNode(modelNode)
                arSceneView.addChildNode(anchorNode)
                isModelAnchoredToMarker = true
                tvArStatus.text = "Model placed at dist ${String.format(java.util.Locale.US, "%.1f", distance)}m!"
                Log.i(TAG, "Manually placed 3D model at distance $distance, height $heightOffset.")
            } else {
                tvArStatus.text = "Could not load 3D model ($modelFile)"
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception placing model on floor", e)
        }
    }

    private fun showError(message: String) {
        Log.e(TAG, "Displaying AR Error UI: $message")
        isArCoreReady = false
        tvErrorMessage.text = message
        layoutError.visibility = View.VISIBLE
    }

    companion object {
        private const val TAG = "ARActivity"
    }
}
