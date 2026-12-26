package com.riangle.nimbra.features.setup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.SurfaceHolder
import java.util.concurrent.Executor
import kotlin.math.abs

/** The camera that reads the code: the back one, else any, and the size its pictures are taken at. */
class CodeLens(val id: String, val size: Size, /** Clockwise, from the phone's natural way up. */ val orientation: Int, val facesFront: Boolean, val focuses: Boolean) {
    companion object {
        /** A code fills enough of a picture this size to be read across a desk, and it is read fast. */
        private val WANTED = Size(1280, 720)

        /** The phone's, or null without a camera that can be used. */
        fun of(context: Context): CodeLens? = try {
            val manager = context.getSystemService(CameraManager::class.java)
            val lenses = manager.cameraIdList.mapNotNull { id -> lens(id, manager.getCameraCharacteristics(id)) }
            lenses.firstOrNull { !it.facesFront } ?: lenses.firstOrNull()
        } catch (_: CameraAccessException) {
            null
        }

        private fun lens(id: String, facts: CameraCharacteristics): CodeLens? {
            val sizes = facts[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP] ?: return null
            val read = sizes.getOutputSizes(ImageFormat.YUV_420_888)?.toSet().orEmpty()
            // One size for both, so what is on screen is what is read.
            val size = closest(sizes.getOutputSizes(SurfaceHolder::class.java).orEmpty().filter { it in read }) ?: return null
            return CodeLens(
                id = id,
                size = size,
                orientation = facts[CameraCharacteristics.SENSOR_ORIENTATION] ?: 0,
                facesFront = facts[CameraCharacteristics.LENS_FACING] == CameraMetadata.LENS_FACING_FRONT,
                focuses = CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE in
                    (facts[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES] ?: IntArray(0)),
            )
        }

        private fun closest(sizes: List<Size>): Size? =
            sizes.minByOrNull { abs(it.width * it.height - WANTED.width * WANTED.height) }
    }

    /** Whether its pictures lie on their side on a screen turned by [display] degrees. */
    fun isSideways(display: Int): Boolean = (orientation + display) % 180 != 0
}

/**
 * The [lens] on, showing on [surface] and handing each QR code it sees to [onCode], until
 * [close]. [onLost] once when it cannot be used (another app has it, or it failed). Both are
 * called on [main]. Nothing it sees is kept.
 */
@SuppressLint("MissingPermission") // The screen opens it once the person allowed the camera.
class CodeCamera(context: Context, private val lens: CodeLens, private val surface: Surface, private val main: Executor, private val onCode: (String) -> Unit, private val onLost: () -> Unit) {
    private val thread = HandlerThread("nimbra-camera").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }
    private val reader = QrReader()
    private val frames = ImageReader.newInstance(lens.size.width, lens.size.height, ImageFormat.YUV_420_888, 2)

    // The camera's thread's alone.
    private var device: CameraDevice? = null
    private var isClosed = false

    init {
        frames.setOnImageAvailableListener({ source ->
            // The newest: one that came while the last was read is skipped.
            source.acquireLatestImage()?.use { image ->
                if (isClosed) return@use
                val plane = image.planes[0]
                reader.read(plane.buffer, image.width, image.height, plane.rowStride)?.let { code -> main.execute { onCode(code) } }
            }
        }, handler)
        handler.post {
            if (isClosed) return@post
            try {
                context.getSystemService(CameraManager::class.java).openCamera(lens.id, executor, Opened())
            } catch (_: Exception) {
                // In use, turned off by the phone's owner, or no longer allowed.
                lose()
            }
        }
    }

    /** Turns it off. The surface may go right after. */
    fun close() {
        handler.post {
            isClosed = true
            device?.close()
            device = null
            frames.close()
            thread.quitSafely()
        }
        // The surface's owner destroys it once this returns.
        thread.join(CLOSING_MS)
    }

    private fun lose() {
        device?.close()
        device = null
        if (!isClosed) main.execute(onLost)
    }

    private inner class Opened : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            if (isClosed) return camera.close()
            device = camera
            try {
                val outputs = listOf(OutputConfiguration(surface), OutputConfiguration(frames.surface))
                camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor, Started(camera)))
            } catch (_: Exception) {
                lose()
            }
        }

        override fun onDisconnected(camera: CameraDevice) {
            device = camera
            lose()
        }

        override fun onError(camera: CameraDevice, error: Int) {
            device = camera
            lose()
        }
    }

    private inner class Started(private val camera: CameraDevice) : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            if (isClosed) return
            try {
                val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
                request.addTarget(surface)
                request.addTarget(frames.surface)
                if (lens.focuses) request.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                session.setRepeatingRequest(request.build(), null, handler)
            } catch (_: Exception) {
                lose()
            }
        }

        override fun onConfigureFailed(session: CameraCaptureSession) = lose()
    }

    private companion object {
        /** The most the main thread waits for the camera to let go of the surface. */
        const val CLOSING_MS = 500L
    }
}
