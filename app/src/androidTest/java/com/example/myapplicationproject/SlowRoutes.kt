package com.example.myapplicationproject

import com.example.myapplicationproject.utils.RouteLookup
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** 假的路線伺服器：有人來問先不回答，要它說幾分鐘才說。用完就換回真的那一個 */
internal class SlowRoutes : AutoCloseable {
    private val real = RouteLookup.host
    private val door = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
    private val waiting = LinkedBlockingQueue<Socket>()
    private val calls = CopyOnWriteArrayList<Socket>()

    init {
        RouteLookup.host = "http://127.0.0.1:${door.localPort}"
        thread(isDaemon = true) { runCatching { while (true) door.accept().let { calls += it; waiting += it } } }
    }

    /** 等下一個人來問，聽完。回傳的東西叫一次就是回答：路上要幾分鐘 */
    fun asked(): (Int) -> Unit {
        val call = waiting.poll(20, TimeUnit.SECONDS) ?: error("沒有人來問路線")
        call.getInputStream().bufferedReader().run { while (!readLine().isNullOrEmpty()) Unit }
        return { mins ->
            val words = """{"code":"Ok","routes":[{"duration":${mins * 60}.0}]}"""
            call.use { it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${words.length}\r\nConnection: close\r\n\r\n$words".toByteArray()) }
        }
    }

    override fun close() { RouteLookup.host = real; door.close(); calls.forEach { it.close() } }
}
