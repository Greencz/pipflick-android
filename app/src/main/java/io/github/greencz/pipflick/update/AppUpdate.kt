package io.github.greencz.pipflick.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.app.ApiClientController
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** What a server says about the app it gives to people. See PhoneAppController.cs in the server. */
@Serializable
data class OfferedApp(
    @SerialName("Version") val version: String = "",
    @SerialName("VersionCode") val versionCode: Long = 0,
    @SerialName("Package") val packageName: String = "",
    @SerialName("Size") val size: Long = 0,
    @SerialName("Sha256") val sha256: String = "",
    @SerialName("WhatsNew") val whatsNew: Map<String, String> = emptyMap(),
) {
    /** Another PipFlick may offer an app under another name, which would not replace this one. */
    fun isUpdateFor(ownName: String, ownVersion: Long) = packageName == ownName && versionCode > ownVersion

    fun getNews(language: String): String? = whatsNew[language] ?: whatsNew["en-us"] ?: whatsNew["en"]

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): OfferedApp = json.decodeFromString(text)
    }
}

/**
 * Finds a newer version of the app at the server and hands it to Android, which asks before it installs anything. Android
 * also refuses a file that was not signed with the key of the app that is installed.
 */
class AppUpdate(
    private val context: Context,
    private val apiClientController: ApiClientController,
    private val httpClient: OkHttpClient,
) {
    enum class Step { IDLE, LOADING, INSTALLING, FAILED }

    data class State(val step: Step = Step.IDLE, val percent: Int = 0)

    private val lock = Mutex()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** The newer version, if there is one. */
    suspend fun find(): OfferedApp? = withContext(Dispatchers.IO) {
        if (!BuildConfig.UPDATES_ITSELF) return@withContext null
        val server = apiClientController.loadSavedServer()?.hostname?.trimEnd('/') ?: return@withContext null
        try {
            httpClient.newCall(Request.Builder().url("$server/PhoneApp").build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                OfferedApp.parse(response.body?.string().orEmpty())
                    .takeIf { it.isUpdateFor(context.packageName, BuildConfig.VERSION_CODE.toLong()) }
            }
        } catch (e: IOException) {
            Timber.w(e, "The server did not say whether there is a newer version")
            null
        } catch (e: IllegalArgumentException) {
            Timber.w(e, "The server said something else about the app")
            null
        }
    }

    fun mayInstall() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Where somebody allows this app to install its updates. Some TVs only have the list of all apps, or not even that. */
    @RequiresApi(Build.VERSION_CODES.O)
    fun getPermissionScreen() = listOf(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null)),
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        Intent(Settings.ACTION_SECURITY_SETTINGS),
    ).firstOrNull { it.resolveActivity(context.packageManager) != null } ?: Intent(Settings.ACTION_SETTINGS)

    /** Loads it and asks Android to install it. */
    suspend fun install() {
        if (!lock.tryLock()) return
        val file = File(context.cacheDir, "update.apk")
        try {
            withContext(Dispatchers.IO) {
                _state.value = State(Step.LOADING)
                val offered = find() ?: throw IOException("There is no newer version")
                load(offered, file)
                check(file)
                _state.value = State(Step.INSTALLING, FULL)
                handOver(file)
            }
        } catch (e: IOException) {
            Timber.w(e, "The newer version was not installed")
            _state.value = State(Step.FAILED)
        } finally {
            file.delete()
            lock.unlock()
        }
    }

    /** Somebody said no, or Android did. */
    fun onEnd(isFailure: Boolean) {
        _state.value = State(if (isFailure) Step.FAILED else Step.IDLE)
    }

    private suspend fun load(offered: OfferedApp, file: File) {
        val server = apiClientController.loadSavedServer()?.hostname?.trimEnd('/') ?: throw IOException("No server")
        val digest = MessageDigest.getInstance("SHA-256")
        httpClient.newCall(Request.Builder().url("$server/PhoneApp/File").build()).execute().use { response ->
            val body = response.body
            if (!response.isSuccessful || body == null) throw IOException("The server answered ${response.code}")
            file.outputStream().use { out ->
                val input = body.byteStream()
                val buffer = ByteArray(BUFFER)
                var done = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    done += count
                    if (done > MAX_SIZE) throw IOException("The file is too big")
                    out.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    if (offered.size > 0) _state.value = State(Step.LOADING, (done * FULL / offered.size).toInt().coerceAtMost(FULL))
                }
            }
        }
        val sum = digest.digest().joinToString("") { "%02x".format(it) }
        if (!sum.equals(offered.sha256, ignoreCase = true)) throw IOException("The file did not arrive whole")
    }

    /** Never offers to install some other app. */
    private fun check(file: File) {
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: throw IOException("This is not an app")
        if (info.packageName != context.packageName || PackageInfoCompat.getLongVersionCode(info) <= BuildConfig.VERSION_CODE) {
            throw IOException("This is not a newer version of this app")
        }
    }

    private fun handOver(file: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        UpdatedReceiver.expect(context)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("app", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                // Android writes into it what happened
                val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val answer = Intent(context, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION_RESULT)
                session.commit(PendingIntent.getBroadcast(context, id, answer, PendingIntent.FLAG_UPDATE_CURRENT or mutable).intentSender)
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        } catch (e: SecurityException) {
            installer.abandonSession(id)
            throw IOException("Android does not take it", e)
        }
    }

    private companion object {
        const val FULL = 100
        const val BUFFER = 64 * 1024
        const val MAX_SIZE = 500L * 1024 * 1024
    }
}
