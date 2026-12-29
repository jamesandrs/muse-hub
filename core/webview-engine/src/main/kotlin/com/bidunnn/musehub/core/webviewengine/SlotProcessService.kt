package com.bidunnn.musehub.core.webviewengine

import android.app.Application
import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature

abstract class BaseSlotProcessService : Service() {
    private val messenger by lazy { Messenger(SlotHandler()) }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private inner class SlotHandler : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            val replyTo = msg.replyTo
            when (msg.what) {
                SlotIpcProtocol.MSG_CONFIGURE_PROXY -> {
                    val url = msg.data.getString(SlotIpcProtocol.KEY_PROXY_URL).orEmpty()
                    if (url.isNotBlank() && WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                        val cfg = ProxyConfig.Builder().addProxyRule(url).removeImplicitRules().build()
                        ProxyController.getInstance().setProxyOverride(cfg, { r -> post(r) }) {
                            sendAck(replyTo, ok = true)
                        }
                    } else {
                        sendAck(replyTo, ok = false)
                    }
                }
                SlotIpcProtocol.MSG_CLEAR_PROXY -> {
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                        ProxyController.getInstance().clearProxyOverride({ r -> post(r) }) {
                            sendAck(replyTo, ok = true)
                        }
                    } else {
                        sendAck(replyTo, ok = false)
                    }
                }
                else -> super.handleMessage(msg)
            }
        }
    }

    private fun sendAck(target: Messenger?, ok: Boolean) {
        if (target == null) return
        val ack = Message.obtain(null, SlotIpcProtocol.MSG_ACK).apply {
            data = Bundle().apply {
                putBoolean(SlotIpcProtocol.KEY_OK, ok)
                putString(SlotIpcProtocol.KEY_PROCESS, Application.getProcessName())
            }
        }
        try { target.send(ack) } catch (_: Exception) {}
    }
}

class Slot1Service : BaseSlotProcessService()
class Slot2Service : BaseSlotProcessService()
class Slot3Service : BaseSlotProcessService()
class Slot4Service : BaseSlotProcessService()
class Slot5Service : BaseSlotProcessService()
class Slot6Service : BaseSlotProcessService()
class Slot7Service : BaseSlotProcessService()
class Slot8Service : BaseSlotProcessService()
