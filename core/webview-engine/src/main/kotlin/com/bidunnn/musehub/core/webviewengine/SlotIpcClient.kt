package com.bidunnn.musehub.core.webviewengine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class SlotIpcClient(private val context: Context, private val slotIndex: Int) {
    private val serviceClass: Class<*> = when (slotIndex) {
        1 -> Slot1Service::class.java
        2 -> Slot2Service::class.java
        3 -> Slot3Service::class.java
        4 -> Slot4Service::class.java
        5 -> Slot5Service::class.java
        6 -> Slot6Service::class.java
        7 -> Slot7Service::class.java
        8 -> Slot8Service::class.java
        else -> error("Invalid slot index: $slotIndex")
    }

    suspend fun configureProxy(proxyRule: String): Boolean = sendAndAwait(
        what = SlotIpcProtocol.MSG_CONFIGURE_PROXY,
        extras = Bundle().apply { putString(SlotIpcProtocol.KEY_PROXY_URL, proxyRule) },
    )

    suspend fun clearProxy(): Boolean = sendAndAwait(SlotIpcProtocol.MSG_CLEAR_PROXY, Bundle())

    private suspend fun sendAndAwait(what: Int, extras: Bundle): Boolean = suspendCancellableCoroutine { cont ->
        var conn: ServiceConnection? = null
        val replyMessenger = Messenger(object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                val ok = msg.data.getBoolean(SlotIpcProtocol.KEY_OK, false)
                conn?.let { try { context.unbindService(it) } catch (_: Exception) {} }
                if (cont.isActive) cont.resume(ok)
            }
        })
        conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                val msg = Message.obtain(null, what).apply { data = extras; replyTo = replyMessenger }
                try { Messenger(service).send(msg) } catch (_: Exception) { if (cont.isActive) cont.resume(false) }
            }
            override fun onServiceDisconnected(name: ComponentName) {
                if (cont.isActive) cont.resume(false)
            }
        }
        val bound = context.bindService(Intent(context, serviceClass), conn, Context.BIND_AUTO_CREATE)
        if (!bound && cont.isActive) cont.resume(false)
        cont.invokeOnCancellation { try { context.unbindService(conn) } catch (_: Exception) {} }
    }
}
