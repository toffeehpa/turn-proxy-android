package com.freeturn.app.data.vk

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Аватарки аккаунтов VK: качаются один раз при входе и дальше живут файлом -
 * лишние запросы от аккаунта к VK ни к чему. Обновляет их только повторный вход.
 */
object VkAvatars {
    // photo_100 - несколько КБ; больше - не аватарка.
    private const val MAX_BYTES = 256 * 1024

    // Декод на каждое открытие листа не нужен; ключ с mtime - повторный вход сменит его.
    private val memory = LruCache<String, ImageBitmap>(16)

    fun file(context: Context, userId: Long): File = File(context.filesDir, "vk/$userId.jpg")

    /** Скачивает [url] в файл профиля; при ошибке старый файл остаётся. */
    suspend fun save(context: Context, userId: Long, url: String, userAgent: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.setRequestProperty("User-Agent", userAgent)
                try {
                    if (connection.responseCode !in 200..299) return@runCatching false
                    val bytes = connection.inputStream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (out.size() <= MAX_BYTES) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    if (bytes.size > MAX_BYTES || BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) {
                        return@runCatching false
                    }
                    val target = file(context, userId)
                    target.parentFile?.mkdirs()
                    // Через временный файл: оборванная запись не заменит рабочую аватарку.
                    val tmp = File(target.parentFile, "${target.name}.tmp")
                    tmp.writeBytes(bytes)
                    tmp.renameTo(target)
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(false)
        }

    suspend fun load(context: Context, userId: Long): ImageBitmap? = withContext(Dispatchers.IO) {
        val f = file(context, userId)
        if (!f.isFile) return@withContext null
        val key = "$userId:${f.lastModified()}"
        memory.get(key) ?: BitmapFactory.decodeFile(f.path)?.asImageBitmap()?.also { memory.put(key, it) }
    }

    fun delete(context: Context, userId: Long) {
        file(context, userId).delete()
    }
}
