package com.bidunnn.musehub.core.networkvpn

import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ClashPortScanner {
    val COMMON_LOCAL_PORTS = listOf(7890, 7891, 10808, 10809)

    suspend fun findOpenLocalPorts(
        ports: List<Int> = COMMON_LOCAL_PORTS,
        timeoutMs: Int = 250,
    ): List<Int> = withContext(Dispatchers.IO) {
        ports.filter { port ->
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                    true
                }
            } catch (_: Exception) {
                false
            }
        }
    }
}
