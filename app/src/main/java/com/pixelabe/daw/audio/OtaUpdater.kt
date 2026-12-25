package com.pixelabe.daw.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pixelabe.daw.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

data class OtaVersionInfo(
    val version: String,
    val buildTimestamp: Long,
    val buildDate: String,
    val apkFilename: String,
    val changelog: String,
)

class OtaUpdater(private val context: Context) {

    private val prefs = context.getSharedPreferences("pixel_abe_ota", Context.MODE_PRIVATE)

    fun getServerHost(): String =
        prefs.getString("server_host", "192.168.1.137:8081") ?: "192.168.1.137:8081"

    fun saveServerHost(host: String) {
        val clean = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        if (clean.isNotEmpty()) {
            prefs.edit().putString("server_host", clean).apply()
        }
    }

    suspend fun discoverLanServer(timeoutMs: Int = 2500): String? = withContext(Dispatchers.IO) {
        var sock: DatagramSocket? = null
        try {
            sock = DatagramSocket().apply {
                broadcast = true
                soTimeout = timeoutMs
            }
            val probe = "PIXELABE_DISCOVER".toByteArray()
            val pkt = DatagramPacket(probe, probe.size, InetAddress.getByName("255.255.255.255"), 8090)
            sock.send(pkt)

            val buf = ByteArray(1024)
            val reply = DatagramPacket(buf, buf.size)
            sock.receive(reply)
            val json = JSONObject(String(reply.data, 0, reply.length))
            val host = json.optString("server_host", "").trim()
            if (host.isNotEmpty()) {
                saveServerHost(host)
                host
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            sock?.close()
        }
    }

    suspend fun checkForUpdate(hostOverride: String? = null): Result<Pair<Boolean, OtaVersionInfo>> =
        withContext(Dispatchers.IO) {
            val primary = (hostOverride ?: getServerHost()).trim().removePrefix("http://").trimEnd('/')
            saveServerHost(primary)
            val candidates = listOf(primary, "127.0.0.1:8081").distinct()
            var lastErr: Exception? = null
            for (host in candidates) {
                try {
                    val conn = (URL("http://$host/version.json").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                        requestMethod = "GET"
                    }
                    val code = conn.responseCode
                    if (code != 200) {
                        conn.disconnect()
                        lastErr = IllegalStateException("Server HTTP $code")
                        continue
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    conn.disconnect()

                    val obj = JSONObject(body)
                    val info = OtaVersionInfo(
                        version = obj.optString("version", "0.5.0"),
                        buildTimestamp = obj.optLong("build_timestamp", 0L),
                        buildDate = obj.optString("build_date", ""),
                        apkFilename = obj.optString("apk_filename", "pixelabe-debug.apk"),
                        changelog = obj.optString("changelog", ""),
                    )
                    saveServerHost(host)
                    val hasNewer = info.buildTimestamp > BuildConfig.BUILD_TIMESTAMP
                    return@withContext Result.success(hasNewer to info)
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            Result.failure(lastErr ?: IllegalStateException("OTA server unreachable"))
        }

    suspend fun downloadAndInstall(
        info: OtaVersionInfo,
        hostOverride: String? = null,
        onProgress: (Int) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        val host = (hostOverride ?: getServerHost()).trim().removePrefix("http://").trimEnd('/')
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "pixelabe_update.apk")

            val conn = (URL("http://$host/${info.apkFilename}").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 20000
            }
            if (conn.responseCode != 200) {
                return@withContext Result.failure(IllegalStateException("APK download HTTP ${conn.responseCode}"))
            }
            val total = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { inp ->
                apkFile.outputStream().use { out ->
                    val buf = ByteArray(32768)
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        if (total > 0) {
                            onProgress(((downloaded * 100L) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            conn.disconnect()

            withContext(Dispatchers.Main) {
                launchInstaller(apkFile)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun launchInstaller(apkFile: File): Result<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return Result.success("Enable 'Allow from this source', then tap UPDATE again")
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        return Result.success("Installer opened")
    }
}
