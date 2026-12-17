package com.aispace.ar.camera

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraController(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var analysisExecutor: ExecutorService? = null

    fun startCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        frontCamera: Boolean,
        analyzer: ImageAnalysis.Analyzer?,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                provider.unbindAll()

                val lensFacing = if (frontCamera) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture

                if (analyzer != null) {
                    if (analysisExecutor == null || analysisExecutor!!.isShutdown) {
                        analysisExecutor = Executors.newSingleThreadExecutor()
                    }
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(analysisExecutor!!, analyzer) }
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, imageAnalysis)
                } else {
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                }
                onReady()
            } catch (t: Throwable) {
                onError(t.localizedMessage ?: "Could not start the camera.")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun takeSnapshot(onComplete: (Boolean, String) -> Unit) {
        val capture = imageCapture
        if (capture == null) {
            onComplete(false, "Start the camera first, then tap Snap.")
            return
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "AI_SPACE_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AI SPACE")
            }
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onComplete(
                        true,
                        "Saved to Pictures › AI SPACE (camera view only, without panels)."
                    )
                }

                override fun onError(exception: ImageCaptureException) {
                    onComplete(
                        false,
                        exception.localizedMessage ?: "Could not save camera snapshot."
                    )
                }
            }
        )
    }

    fun stopCamera() {
        try {
            cameraProvider?.unbindAll()
        } catch (_: Throwable) {
        }
        imageCapture = null
    }

    fun shutdown() {
        stopCamera()
        analysisExecutor?.shutdown()
        analysisExecutor = null
    }
}
