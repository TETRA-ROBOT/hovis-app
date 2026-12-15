package io.github.tetrarobot.hovis.link

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import io.github.tetrarobot.hovis.data.Prefs
import io.github.tetrarobot.hovis.protocol.Control
import io.github.tetrarobot.hovis.protocol.Drc
import io.github.tetrarobot.hovis.protocol.HovisBluetooth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Connection state shown by the status chip. */
sealed interface LinkState {
    data object Idle : LinkState
    data class Connecting(val name: String, val attempt: Int, val max: Int, val reconnect: Boolean) : LinkState
    data class Connected(val name: String, val address: String) : LinkState
    data class Failed(val name: String, val address: String) : LinkState
    data object Demo : LinkState
}

/** One line in the 패킷 보기 drawer. */
class LogEntry(
    val id: Long,
    val timeMs: Long,
    val direction: Direction,
    val bytes: ByteArray,
    val label: String,
    val status: Status,
) {
    enum class Direction { TX, RX }
    enum class Status { SENT, DEMO, NOT_CONNECTED, FAILED, RECEIVED }
}

/**
 * Bluetooth classic SPP link to the DRI-0010 module.
 *
 * All socket work runs on [Dispatchers.IO]; one writer coroutine drains a queue and sleeps
 * [HovisBluetooth.SEND_SPACING_MS] after every packet, so the UI thread never blocks.
 * When the link drops while the user still wants it, it reconnects by itself.
 */
@SuppressLint("MissingPermission") // every caller checks / catches SecurityException
class RobotLink(context: Context, private val prefs: Prefs) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sppUuid: UUID = UUID.fromString(HovisBluetooth.SPP_UUID)

    private val _state = MutableStateFlow<LinkState>(LinkState.Idle)
    val state: StateFlow<LinkState> = _state.asStateFlow()

    private val _log = MutableStateFlow<List<LogEntry>>(emptyList())
    /** Newest first. */
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()

    private val _notConnected = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Emits when the user pressed a button with no robot and no demo mode. */
    val notConnected: SharedFlow<Unit> = _notConnected.asSharedFlow()

    private class Outgoing(val bytes: ByteArray, val label: String)

    private val queue = Channel<Outgoing>(capacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val logIds = AtomicLong()

    private val lock = Any()
    private var socket: BluetoothSocket? = null
    private var connectJob: Job? = null
    private var readerJob: Job? = null
    private var target: Pair<String, String>? = null // address, name
    /** Bumped on every connect / disconnect so stale I/O errors are ignored. */
    private var generation = 0

    val adapter: BluetoothAdapter?
        get() = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    init {
        scope.launch(Dispatchers.IO) { writerLoop() }
    }

    // ---- public API ---------------------------------------------------------------------

    fun connect(address: String, name: String) {
        val gen: Int
        synchronized(lock) {
            generation++
            gen = generation
            closeSocketLocked()
            connectJob?.cancel()
            target = address to name
            connectJob = scope.launch(Dispatchers.IO) { connectLoop(gen, address, name, reconnect = false) }
        }
        prefs.setLastDevice(address, name)
    }

    /** Tries the failed / last device again. */
    fun retry() {
        val t = synchronized(lock) { target } ?: prefs.lastAddress?.let { it to (prefs.lastName ?: it) } ?: return
        connect(t.first, t.second)
    }

    fun disconnect() {
        synchronized(lock) {
            generation++
            connectJob?.cancel()
            connectJob = null
            closeSocketLocked()
            target = null
        }
        _state.value = LinkState.Idle
    }

    fun startDemo() {
        disconnect()
        _state.value = LinkState.Demo
    }

    fun sendRemocon(control: Control) = sendRemocon(control.code)

    fun sendRemocon(code: Int) {
        send(Drc.remocon(code, prefs.channel.value), "REMOCON %02X".format(code))
    }

    fun playMotion(motion: Int) {
        val flag = prefs.motionFlag.value
        val label = if (motion == Drc.STOP) "PLAY_MOTION STOP" else "PLAY_MOTION $motion"
        send(Drc.playMotion(motion, flag), "$label (flag $flag)")
    }

    fun playTask(task: Int) {
        send(Drc.playTask(task), if (task == Drc.STOP) "PLAY_TASK STOP" else "PLAY_TASK $task")
    }

    fun send(bytes: ByteArray, label: String) {
        when (_state.value) {
            is LinkState.Demo -> addLog(LogEntry.Direction.TX, bytes, label, LogEntry.Status.DEMO)
            is LinkState.Connected -> queue.trySend(Outgoing(bytes, label))
            else -> {
                addLog(LogEntry.Direction.TX, bytes, label, LogEntry.Status.NOT_CONNECTED)
                _notConnected.tryEmit(Unit)
            }
        }
    }

    fun clearLog() {
        _log.value = emptyList()
    }

    // ---- internals ----------------------------------------------------------------------

    private suspend fun connectLoop(gen: Int, address: String, name: String, reconnect: Boolean) {
        val max = HovisBluetooth.CONNECT_ATTEMPTS
        for (attempt in 1..max) {
            if (!isCurrent(gen)) return
            _state.value = LinkState.Connecting(name, attempt, max, reconnect)
            val s = tryOpen(address, attempt)
            if (s != null) {
                synchronized(lock) {
                    if (gen != generation) {
                        runCatching { s.close() }
                        return
                    }
                    socket = s
                    readerJob = scope.launch(Dispatchers.IO) { readerLoop(gen, s) }
                }
                _state.value = LinkState.Connected(name, address)
                return
            }
            if (attempt < max) delay(RETRY_DELAY_MS)
        }
        if (isCurrent(gen)) _state.value = LinkState.Failed(name, address)
    }

    private fun tryOpen(address: String, attempt: Int): BluetoothSocket? {
        val bt = adapter ?: return null
        var s: BluetoothSocket? = null
        return try {
            runCatching { bt.cancelDiscovery() }
            val device: BluetoothDevice = bt.getRemoteDevice(address)
            // The old apps used an insecure RFCOMM socket. A secure one makes Android show the
            // pairing (PIN 0000) dialog for a module that is not paired yet, so alternate them.
            val bonded = device.bondState == BluetoothDevice.BOND_BONDED
            val secure = if (bonded) attempt % 2 == 0 else attempt % 2 == 1
            s = if (secure) device.createRfcommSocketToServiceRecord(sppUuid)
            else device.createInsecureRfcommSocketToServiceRecord(sppUuid)
            s.connect()
            s
        } catch (e: IOException) {
            runCatching { s?.close() }
            null
        } catch (e: SecurityException) {
            runCatching { s?.close() }
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun readerLoop(gen: Int, s: BluetoothSocket) {
        val buf = ByteArray(256)
        try {
            val input = s.inputStream
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) addLog(LogEntry.Direction.RX, buf.copyOf(n), "RX", LogEntry.Status.RECEIVED)
            }
        } catch (_: IOException) {
        }
        onLinkLost(gen)
    }

    private suspend fun writerLoop() {
        for (out in queue) {
            val (s, gen) = synchronized(lock) { socket to generation }
            if (s == null) {
                addLog(LogEntry.Direction.TX, out.bytes, out.label, LogEntry.Status.NOT_CONNECTED)
                continue
            }
            try {
                s.outputStream.write(out.bytes)
                s.outputStream.flush()
                addLog(LogEntry.Direction.TX, out.bytes, out.label, LogEntry.Status.SENT)
            } catch (e: IOException) {
                addLog(LogEntry.Direction.TX, out.bytes, out.label, LogEntry.Status.FAILED)
                onLinkLost(gen)
            }
            delay(HovisBluetooth.SEND_SPACING_MS)
        }
    }

    /** The socket died: reconnect if the user did not ask to disconnect. */
    private fun onLinkLost(gen: Int) {
        synchronized(lock) {
            if (gen != generation) return
            generation++
            val newGen = generation
            closeSocketLocked()
            val t = target ?: run {
                _state.value = LinkState.Idle
                return
            }
            _state.value = LinkState.Connecting(t.second, 1, HovisBluetooth.CONNECT_ATTEMPTS, reconnect = true)
            connectJob?.cancel()
            connectJob = scope.launch(Dispatchers.IO) {
                delay(RETRY_DELAY_MS)
                connectLoop(newGen, t.first, t.second, reconnect = true)
            }
        }
    }

    private fun isCurrent(gen: Int) = synchronized(lock) { gen == generation }

    private fun closeSocketLocked() {
        readerJob?.cancel()
        readerJob = null
        socket?.let { runCatching { it.close() } }
        socket = null
        // Drop packets queued for the old socket.
        @OptIn(ExperimentalCoroutinesApi::class)
        while (!queue.isEmpty) if (queue.tryReceive().isFailure) break
    }

    private fun addLog(dir: LogEntry.Direction, bytes: ByteArray, label: String, status: LogEntry.Status) {
        val e = LogEntry(logIds.incrementAndGet(), System.currentTimeMillis(), dir, bytes, label, status)
        _log.update { (listOf(e) + it).take(MAX_LOG) }
    }

    companion object {
        private const val RETRY_DELAY_MS = 1500L
        private const val MAX_LOG = 200
    }
}
