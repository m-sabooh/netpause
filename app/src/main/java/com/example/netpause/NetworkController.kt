package com.example.netpause

import androidx.core.content.edit

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal enum class NetworkOperation { Connect, Refresh, ChangePause }

internal data class NetworkState(
    val devices: List<RouterDevice> = emptyList(), val pause: RouterPause? = null,
    val operation: NetworkOperation? = null, val connected: Boolean = false, val stale: Boolean = true, val error: Int? = null,
    val connectionRevision: Int = 0,
    val checkedAt: Long = 0L,
) {
    val busy get() = operation != null
}
internal data class RouterPause(val id: String, val target: String, val deadline: Long)

internal class NetworkController(private val application: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val operations = Mutex()
    private val storage = AppStorage(application)
    val preferences get() = storage.preferences
    var state by mutableStateOf(NetworkState())
        private set
    var address by mutableStateOf(preferences.getString("address", "192.168.1.1")!!)
        private set
    var names by mutableStateOf(storage.names(address))
        private set
    var hasRememberedLogin by mutableStateOf(storage.hasCredentials)
        private set
    private var client: RouterClient? = null

    init {
        if (hasRememberedLogin) execute(NetworkOperation.Connect) { readState() }
        else updateWidgets()
    }

    private suspend fun restoreClient(credentials: RouterCredentials): RouterClient {
        val host = routerHost(credentials.address)
        val router = RouterClient(application, credentials)
        client = router
        withContext(Dispatchers.Main) {
            address = host
            preferences.edit { putString("address", host) }
            names = storage.names(host)
        }
        return router
    }

    fun connect(value: RouterCredentials, remember: Boolean) = execute(NetworkOperation.Connect) {
        val credentials = value.copy(address = routerHost(value.address))
        val candidate = RouterClient(application, credentials)
        val devices = parseDevices(candidate.read("/html/bbsp/common/GetLanUserDevInfo.asp", "USERDevice"), candidate.localIps())
        val pause = RouterPauses(candidate).status()
        storage.saveCredentials(credentials, remember)
        withContext(Dispatchers.Main) {
            client = candidate
            address = credentials.address
            preferences.edit { putString("address", address) }
            names = storage.names(address)
            hasRememberedLogin = storage.hasCredentials
            state = state.copy(devices = devices, pause = pause, connected = true, stale = false,
                connectionRevision = state.connectionRevision + 1, checkedAt = System.currentTimeMillis())
        }
    }

    fun refresh() = execute(NetworkOperation.Refresh) { readState() }
    private suspend fun readState() {
        val router = client ?: storage.loadCredentials()?.let { restoreClient(it) } ?: return
        val devices = parseDevices(router.read("/html/bbsp/common/GetLanUserDevInfo.asp", "USERDevice"), router.localIps())
        val pause = RouterPauses(router).status()
        withContext(Dispatchers.Main) { state = state.copy(devices = devices, pause = pause, connected = true,
            stale = false, checkedAt = System.currentTimeMillis()) }
    }

    fun changePause(target: String?, minutes: Int?) {
        val expected = state.pause
        if (state.stale || !state.connected) {
            state = state.copy(error = R.string.stale_status)
            return
        }
        execute(NetworkOperation.ChangePause) {
            val router = client ?: throw RouterException(R.string.error_session)
            val pause = RouterPauses(router).change(target, minutes, expected)
            withContext(Dispatchers.Main) { state = state.copy(pause = pause, stale = false, checkedAt = System.currentTimeMillis()) }
        }
    }

    fun widgetAction(
        action: WidgetAction, expected: String, host: String, issuedAt: Long, minutes: Int,
    ) = execute(if (action == WidgetAction.Refresh) NetworkOperation.Refresh else NetworkOperation.ChangePause) {
        if (!storage.hasCredentials) throw RouterException(R.string.widget_setup_note)
        if (client == null) {
            val credentials = storage.loadCredentials() ?: throw RouterException(R.string.widget_setup_note)
            restoreClient(credentials)
        }
        readState()
        if (action != WidgetAction.Refresh) {
            if (!widgetRequestMatches(action, expected, state.pause, host, address, issuedAt, System.currentTimeMillis()))
                throw RouterException(R.string.error_conflict)
            val pause = RouterPauses(client!!).change(if (action == WidgetAction.Resume) null else "all",
                if (action == WidgetAction.Timed) minutes else null, state.pause)
            withContext(Dispatchers.Main) {
                state = state.copy(pause = pause, stale = false, checkedAt = System.currentTimeMillis())
            }
        }
    }

    fun updateWidgets() = NetPauseWidget.update(application, state, names)

    fun rename(id: String, name: String) {
        storage.rename(address, id, name)
        names = storage.names(address)
        updateWidgets()
    }

    private fun execute(operation: NetworkOperation, block: suspend () -> Unit) = scope.launch {
        operations.withLock {
            state = state.copy(operation = operation)
            updateWidgets()
            try {
                withContext(Dispatchers.IO) { block() }
                state = state.copy(error = null)
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (e !is RouterException) android.util.Log.e("NetPause", e.javaClass.simpleName + "\n" + e.stackTrace.take(8).joinToString("\n"))
                state = state.copy(stale = true, error = (e as? RouterException)?.messageId ?: R.string.error_network)
            }
            finally {
                state = state.copy(operation = null)
                updateWidgets()
            }
        }
    }
}
