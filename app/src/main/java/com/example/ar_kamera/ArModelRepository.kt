package com.example.ar_kamera

data class ArObjectInfo(
    val objectName: String,
    val modelName: String,
    val assetPath: String,
    val metadata: Map<String, String> = emptyMap()
)

object ArModelRepository {
    private val modelMap = mapOf(
        "test" to ArObjectInfo(
            "Test model name",
            "test_model",
            "models/test_model.glb",
            mapOf("amount" to "1", "material" to "test material", "clock" to "12.00","test type" to "test value")
        ),
        "1234" to ArObjectInfo(
            "Sphere",
            "test2",
            "models/test2.glb",
            mapOf("amount" to "1", "material" to "plastic", "clock" to "14.30")
        ),
        "5678" to ArObjectInfo(
            "Car",
            "car",
            "models/car.glb",
            mapOf("amount" to "1", "test" to "123")
        ),
        "varasto1" to ArObjectInfo(
            "Varasto Model",
            "varaston_malli",
            "models/varaston_malli.glb",
            mapOf("amount" to "25", "material" to "steel", "clock" to "16.45")
        )
    )

    fun getObjectInfo(scannedKey: String): ArObjectInfo {
        val key = scannedKey.lowercase().trim()
        modelMap[key]?.let { return it }
        for ((k, info) in modelMap) {
            if (key.contains(k)) return info
        }
        val cleanName = scannedKey.ifEmpty { "Default 3D Model" }
        val fileName = if (cleanName.endsWith(".glb", true)) cleanName else "$cleanName.glb"
        val path = if (fileName.startsWith("models/", true)) fileName else "models/$fileName"
        return ArObjectInfo(
            objectName = cleanName.replaceFirstChar { it.uppercase() },
            modelName = fileName,
            assetPath = path,
            metadata = mapOf("amount" to "1", "material" to "composite", "clock" to "12.00")
        )
    }
}
