package com.reiniertutoriales.vireobrowsertv.service.downloads

import com.reiniertutoriales.vireobrowsertv.VireoBrowserTVApp
import com.reiniertutoriales.vireobrowsertv.model.Download
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(application = VireoBrowserTVApp::class, sdk = [28])
class DownloadBackoffCancellationTest {
    @Test fun cancellationDuringUnavailableResponseNeverOpensAnotherConnection() {
        val received = CountDownLatch(1)
        val requests = AtomicInteger()
        val errors = AtomicInteger()
        val done = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            exchange.responseHeaders.add("Retry-After", "30")
            exchange.sendResponseHeaders(503, -1)
            exchange.close()
            received.countDown()
        }
        server.start()
        val download = Download().apply {
            incognito = true
            url = "http://127.0.0.1:${server.address.port}/file"
            filename = "cancel-backoff.bin"
            filepath = File(VireoBrowserTVApp.instance.cacheDir, filename).absolutePath
        }
        val callback = object : Transfer.Callback {
            override fun onProgress(task: Transfer) {}
            override fun onError(task: Transfer, responseCode: Int, responseMessage: String) { errors.incrementAndGet() }
            override fun onDone(task: Transfer) { done.incrementAndGet() }
        }
        val worker = Thread(FileTransfer(download, "network-test", callback))
        try {
            worker.start()
            assertTrue(received.await(5, TimeUnit.SECONDS))
            download.cancelled = true
            worker.join(3_000)
            assertFalse("Cancelled backoff must not wait 30 seconds", worker.isAlive)
            assertEquals(1, requests.get())
            assertEquals(0, errors.get())
            assertEquals(1, done.get())
            assertEquals(Download.SIZE_CANCELLED, download.size)
        } finally {
            download.cancelled = true
            worker.interrupt()
            worker.join(1_000)
            server.stop(0)
        }
    }

    @Test fun cancellingDoesNotWaitForAServerThatHasNotAnswered() {
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)
        val requests = AtomicInteger()
        val done = AtomicInteger()
        val pool = java.util.concurrent.Executors.newCachedThreadPool()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { executor = pool }
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            asked.countDown()
            answer.await(30, TimeUnit.SECONDS)
            exchange.close()
        }
        server.start()
        val download = Download().apply {
            incognito = true
            url = "http://127.0.0.1:${server.address.port}/export"
            filename = "cancel-waiting.bin"
            filepath = File(VireoBrowserTVApp.instance.cacheDir, filename).absolutePath
        }
        val transfer = FileTransfer(download, "network-test", object : Transfer.Callback {
            override fun onProgress(task: Transfer) {}
            override fun onError(task: Transfer, responseCode: Int, responseMessage: String) {}
            override fun onDone(task: Transfer) { done.incrementAndGet() }
        })
        val worker = Thread(transfer)
        try {
            worker.start()
            assertTrue(asked.await(5, TimeUnit.SECONDS))
            transfer.cancel()
            worker.join(5_000)
            assertFalse("Cancelling must not wait for the read timeout", worker.isAlive)
            assertEquals(1, requests.get())
            assertEquals(1, done.get())
            assertEquals(Download.SIZE_CANCELLED, download.size)
        } finally {
            answer.countDown()
            worker.interrupt()
            worker.join(1_000)
            server.stop(0)
            pool.shutdownNow()
        }
    }
}
