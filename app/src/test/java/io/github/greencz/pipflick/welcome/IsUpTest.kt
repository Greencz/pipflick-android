package io.github.greencz.pipflick.welcome

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

class IsUpTest {
    private fun ask(answer: String?, path: String = ""): Pair<Boolean, String?> {
        val socket = ServerSocket(0)
        var asked: String? = null
        if (answer == null) socket.close() else thread(isDaemon = true) {
            socket.accept().use {
                asked = it.getInputStream().bufferedReader().readLine()
                it.getOutputStream().write("HTTP/1.1 $answer".toByteArray())
            }
        }
        val isUp = runBlocking { OkHttpClient().isUp("http://127.0.0.1:${socket.localPort}$path") }
        socket.close()
        return isUp to asked
    }

    @Test
    fun `only a server that is ready is up`() {
        ask("200 OK\r\nContent-Length: 7\r\nConnection: close\r\n\r\nHealthy") shouldBe (true to "GET /health HTTP/1.1")
        ask("503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").first shouldBe false
        ask("200 OK\r\nContent-Length: 8\r\nConnection: close\r\n\r\nDegraded").first shouldBe false
        ask(null).first shouldBe false
    }

    @Test
    fun `an address with a folder keeps it`() {
        ask("200 OK\r\nContent-Length: 7\r\nConnection: close\r\n\r\nHealthy", "/films").second shouldBe "GET /films/health HTTP/1.1"
    }
}
