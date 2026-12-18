package io.github.hazymorning.ginko.ha

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HaImagesTest {
    @Test
    fun `a slow image does not hold up its page, and its late answer serves the next page without a new request`() {
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val requests = AtomicInteger()
        val answer = CountDownLatch(1)
        val image = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: 3\r\n\r\npng".toByteArray()
        thread {
            try {
                while (true) {
                    val socket = server.accept()
                    requests.incrementAndGet()
                    thread {
                        socket.use {
                            it.getInputStream().bufferedReader().lineSequence().takeWhile(String::isNotEmpty).count()
                            answer.await()
                            it.getOutputStream().write(image)
                        }
                    }
                }
            } catch (_: SocketException) {
                // The test closed the server.
            }
        }
        val http = HaHttp(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build())
        val client = HaClient(http, LocalNetwork(enforced = false) { true })
        val home = HaConnection("http://127.0.0.1:${server.localPort}/".toHttpUrl(), "token")
        val images = HaImages(client) { home }

        val started = System.nanoTime()
        val first = images.fetch("/api/camera_proxy/camera.door", timeoutMillis = 200)
        val waitedMillis = (System.nanoTime() - started) / 1_000_000
        answer.countDown()
        val next = images.fetch("/api/camera_proxy/camera.door", timeoutMillis = 5_000)
        server.close()

        assertThat(first).isEqualTo(HaImage.Unavailable(504, "Home Assistant too slow"))
        assertThat(waitedMillis).isLessThan(2_000)
        assertThat((next as HaImage.Image).bytes.decodeToString()).isEqualTo("png")
        assertThat(requests.get()).isEqualTo(1)
    }
}
