package com.arturschmidt.claudeglasses.wearables

import android.app.Activity
import android.content.Context
import android.util.Log
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.session.DeviceSession
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.types.DatError
import com.meta.wearable.dat.core.types.DeviceSessionError
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Owns the one [DeviceSession] the assistant talks through. */
class WearablesController(
    private val scope: CoroutineScope,
    private val appContext: Context,
) {

  private val _session = MutableStateFlow<DeviceSession?>(null)
  val session: StateFlow<DeviceSession?> = _session.asStateFlow()

  private val _sessionState = MutableStateFlow(DeviceSessionState.STOPPED)
  val sessionState: StateFlow<DeviceSessionState> = _sessionState.asStateFlow()

  private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val errors: SharedFlow<String> = _errors.asSharedFlow()

  private val _glassesUpdateRequired = MutableStateFlow(false)
  /**
   * True once a session was refused because the DAT app on the glasses is too old. Only Meta AI
   * can update it; [openGlassesAppUpdate] takes the wearer to that screen.
   */
  val glassesUpdateRequired: StateFlow<Boolean> = _glassesUpdateRequired.asStateFlow()

  private val _sessionLost = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
  /**
   * Fires when the glasses end the session on their own (folded, taken off, out of range), as
   * opposed to [stopSession]. Everything attached to that session is dead from this point.
   */
  val sessionLost: SharedFlow<Unit> = _sessionLost.asSharedFlow()

  val registrationState = Wearables.registrationState
  val devices = Wearables.devices

  private val lock = Mutex()
  private var watchers = mutableListOf<Job>()

  fun startRegistration(activity: Activity) = Wearables.startRegistration(activity)

  fun startUnregistration(activity: Activity) = Wearables.startUnregistration(activity)

  /** Opens Meta AI on the page that updates the DAT app on the glasses. */
  fun openGlassesAppUpdate(activity: Activity) {
    Wearables.openDATGlassesAppUpdate(activity).onFailure { error, _ ->
      report(error, "Não consegui abrir a atualização no Meta AI")
    }
  }

  /**
   * Asks Meta AI whether [permission] is granted. A failed check is not a refusal: reporting it as
   * "missing permission" would send the wearer to grant something that is already granted.
   */
  suspend fun checkPermission(permission: Permission): PermissionCheck =
      Wearables.checkPermissionStatus(permission)
          .fold(
              onSuccess = {
                if (it == PermissionStatus.Granted) PermissionCheck.Granted
                else PermissionCheck.NotGranted
              },
              onFailure = { error, _ ->
                Log.w(TAG, "checkPermissionStatus($permission): ${error.description}")
                PermissionCheck.Failed(error.getLocalizedDescription(appContext))
              })

  /**
   * Returns a session in [DeviceSessionState.STARTED], creating one if needed.
   *
   * A STOPPED session is terminal, so this replaces it rather than trying to restart it.
   */
  suspend fun awaitStartedSession(): DeviceSession? =
      lock.withLock {
        val existing = _session.value
        if (existing != null && _sessionState.value == DeviceSessionState.STARTED) {
          return@withLock existing
        }
        if (existing != null) {
          teardown(existing)
        }

        val created =
            Wearables.createSession(AutoDeviceSelector())
                .fold(
                    onSuccess = { it },
                    onFailure = { error, _ ->
                      report(error, "Não consegui criar a sessão")
                      null
                    }) ?: return@withLock null

        // Subscribe before start() so no transition is missed; start() is fire-and-forget and
        // reports its own failures through session.errors.
        watchers +=
            scope.launch {
              created.state.collect { state ->
                _sessionState.value = state
                // teardown() cancels this watcher before stopping, so reaching STOPPED here
                // means the device ended the session, not us.
                if (state == DeviceSessionState.STOPPED && _session.value === created) {
                  _session.value = null
                  _sessionLost.tryEmit(Unit)
                }
              }
            }
        watchers +=
            scope.launch {
              created.errors.collect { error -> report(error) }
            }

        _session.value = created
        created.start()

        // STOPPED is terminal, so a session that dies while connecting gives up now instead of
        // sitting out the timeout; session.errors has already said why.
        val settled =
            withTimeoutOrNull(SESSION_TIMEOUT_MS) {
              created.state.first {
                it == DeviceSessionState.STARTED || it == DeviceSessionState.STOPPED
              }
            }
        when (settled) {
          DeviceSessionState.STARTED -> {
            _glassesUpdateRequired.value = false
            created
          }
          DeviceSessionState.STOPPED -> null
          else -> {
            report("Os óculos não responderam. Estão conectados e desdobrados?")
            null
          }
        }
      }

  suspend fun stopSession() =
      lock.withLock {
        _session.value?.let { teardown(it) }
        Unit
      }

  private fun teardown(session: DeviceSession) {
    watchers.forEach { it.cancel() }
    watchers = mutableListOf()
    session.stop()
    _session.value = null
    _sessionState.value = DeviceSessionState.STOPPED
  }

  private fun report(message: String) {
    Log.w(TAG, message)
    _errors.tryEmit(message)
  }

  /** Logs the SDK's English description and shows the wearer the localized one. */
  private fun report(error: DatError, prefix: String? = null) {
    if (error == DeviceSessionError.DAT_APP_ON_THE_GLASSES_UPDATE_REQUIRED) {
      _glassesUpdateRequired.value = true
    }
    Log.w(TAG, listOfNotNull(prefix, error.description).joinToString(": "))
    val shown = error.getLocalizedDescription(appContext)
    _errors.tryEmit(if (prefix == null) shown else "$prefix: $shown")
  }

  private companion object {
    const val TAG = "WearablesController"
    const val SESSION_TIMEOUT_MS = 20_000L
  }
}

/** Outcome of [WearablesController.checkPermission]. */
sealed interface PermissionCheck {
  data object Granted : PermissionCheck

  data object NotGranted : PermissionCheck

  /** The check itself failed; [reason] is the SDK's localized explanation. */
  data class Failed(val reason: String) : PermissionCheck
}
