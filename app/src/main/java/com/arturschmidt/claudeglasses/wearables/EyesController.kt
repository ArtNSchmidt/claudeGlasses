package com.arturschmidt.claudeglasses.wearables

import android.util.Log
import com.meta.wearable.dat.camera.Camera
import com.meta.wearable.dat.camera.addCamera
import com.meta.wearable.dat.camera.photo.Photo
import com.meta.wearable.dat.camera.photo.types.PhotoQuality
import com.meta.wearable.dat.camera.photo.types.PhotoResolution
import com.meta.wearable.dat.camera.photo.types.PhotoState
import com.meta.wearable.dat.camera.types.StreamConfiguration
import com.meta.wearable.dat.core.session.DeviceSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "O que estou vendo?" - a single still from the glasses camera.
 *
 * Camera and Photo are kept alive across captures. Photo is terminal after stop(), and rebuilding
 * it means removing and re-adding the Camera, which costs seconds the wearer would feel on every
 * question. Nothing here ever starts a video stream: Stream and standalone Photo compete for the
 * same camera hardware.
 */
class EyesController(private val scope: CoroutineScope) {

  private val lock = Mutex()
  private var camera: Camera? = null
  private var photo: Photo? = null
  private var errorJob: Job? = null

  /** JPEG bytes ready for the API, or null if the capture failed, timed out or did not decode. */
  suspend fun capture(session: DeviceSession): ByteArray? =
      lock.withLock {
        val ready = ensureReady(session) ?: return@withLock null

        // Subscribe before triggering: UNDISPATCHED runs the collector up to its first suspension
        // point synchronously, so the photo cannot land before anyone is listening.
        val pending = scope.async(start = CoroutineStart.UNDISPATCHED) { ready.photoStream.first() }

        ready.capturePhoto(resolution = PhotoResolution.MEDIUM, quality = PhotoQuality.MEDIUM)

        val capture = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) { pending.await() }
        if (capture == null) {
          pending.cancel()
          Log.w(TAG, "Photo capture timed out after " + CAPTURE_TIMEOUT_MS + "ms")
          return@withLock null
        }
        PhotoEncoder.toJpeg(capture.imageData)
      }

  private suspend fun ensureReady(session: DeviceSession): Photo? {
    photo?.let { existing ->
      if (existing.state.value == PhotoState.STARTED) return existing
    }

    val attachedCamera =
        camera
            ?: session
                .addCamera(StreamConfiguration())
                .fold(
                    onSuccess = { it },
                    onFailure = { error, _ ->
                      Log.w(TAG, "addCamera failed: " + error.description)
                      null
                    })
                ?.also { camera = it }
            ?: return null

    // Touching `photo` lazily creates and starts the standalone capture child.
    val attachedPhoto = attachedCamera.photo
    if (errorJob == null) {
      errorJob = scope.launch { attachedPhoto.errors.collect { Log.w(TAG, it.description) } }
    }
    photo = attachedPhoto

    val started =
        withTimeoutOrNull(READY_TIMEOUT_MS) {
          attachedPhoto.state.first { it == PhotoState.STARTED }
        }
    return if (started == null) {
      Log.w(TAG, "Photo never reached STARTED")
      null
    } else {
      attachedPhoto
    }
  }

  fun release() {
    errorJob?.cancel()
    errorJob = null
    photo?.stop()
    photo = null
    camera?.stop()
    camera = null
  }

  private companion object {
    const val TAG = "EyesController"
    const val READY_TIMEOUT_MS = 10_000L
    const val CAPTURE_TIMEOUT_MS = 20_000L
  }
}
