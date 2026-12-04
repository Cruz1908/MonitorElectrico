package com.monitorelectrico.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

data class Actualizacion(
    val versionCode: Int,
    val versionName: String,
    val notas: String,
    val apkUrl: String,
    val sha256: String
)

class ActualizadorApp(private val activity: Activity) {

    companion object {
        private const val TAG = "ActualizadorApp"
        private const val MANIFEST_URL =
            "https://raw.githubusercontent.com/Cruz1908/MonitorElectrico/main/manifest.json"
        private const val MAX_APK_BYTES = 150L * 1024L * 1024L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var apkPendiente: File? = null

    fun comprobar(onDisponible: (Actualizacion) -> Unit) {
        thread {
            var conexion: HttpURLConnection? = null
            try {
                conexion = URL(MANIFEST_URL).openConnection() as HttpURLConnection
                conexion.connectTimeout = 12000
                conexion.readTimeout = 12000
                conexion.setRequestProperty("Cache-Control", "no-cache")

                if (conexion.responseCode != HttpURLConnection.HTTP_OK) {
                    throw Exception("HTTP ${conexion.responseCode}")
                }

                val json = conexion.inputStream.bufferedReader().use { it.readText() }
                val datos = JSONObject(json)

                val actualizacion = Actualizacion(
                    versionCode = datos.getInt("versionCode"),
                    versionName = datos.getString("versionName"),
                    notas = datos.optString("notes", "Mejoras y correcciones"),
                    apkUrl = datos.getString("apkUrl"),
                    sha256 = datos.getString("sha256").lowercase()
                )

                val instalado = if (Build.VERSION.SDK_INT >= 28) {
                    activity.packageManager
                        .getPackageInfo(activity.packageName, 0).longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    activity.packageManager
                        .getPackageInfo(activity.packageName, 0).versionCode.toLong()
                }

                if (actualizacion.versionCode > instalado &&
                    actualizacion.apkUrl.startsWith("https://") &&
                    actualizacion.sha256.matches(Regex("[a-f0-9]{64}"))
                ) {
                    handler.post {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            onDisponible(actualizacion)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo comprobar la actualización", e)
            } finally {
                conexion?.disconnect()
            }
        }
    }

    fun descargarEInstalar(
        actualizacion: Actualizacion,
        onEstado: (String) -> Unit
    ) {
        if (!actualizacion.apkUrl.startsWith("https://") ||
            !actualizacion.sha256.matches(Regex("[a-f0-9]{64}"))
        ) {
            onEstado("Datos de actualización no válidos")
            return
        }

        onEstado("Descargando actualización...")

        thread {
            var conexion: HttpURLConnection? = null
            try {
                conexion = URL(actualizacion.apkUrl)
                    .openConnection() as HttpURLConnection
                conexion.connectTimeout = 15000
                conexion.readTimeout = 30000
                conexion.instanceFollowRedirects = true

                if (conexion.responseCode != HttpURLConnection.HTTP_OK) {
                    throw Exception("Error HTTP ${conexion.responseCode}")
                }

                val archivo = File(
                    activity.cacheDir,
                    "monitor-electrico-update.apk"
                )

                val resumen = MessageDigest.getInstance("SHA-256")
                var total = 0L

                BufferedInputStream(conexion.inputStream).use { entrada ->
                    BufferedOutputStream(archivo.outputStream()).use { salida ->
                        val buffer = ByteArray(8192)

                        while (true) {
                            val cantidad = entrada.read(buffer)
                            if (cantidad == -1) break

                            total += cantidad
                            if (total > MAX_APK_BYTES) {
                                throw Exception("El APK supera el tamaño permitido")
                            }

                            resumen.update(buffer, 0, cantidad)
                            salida.write(buffer, 0, cantidad)
                        }
                    }
                }

                val hash = resumen.digest().joinToString("") {
                    "%02x".format(it)
                }

                if (hash != actualizacion.sha256) {
                    archivo.delete()
                    throw Exception("La verificación SHA-256 ha fallado")
                }

                handler.post {
                    apkPendiente = archivo
                    onEstado("Descarga verificada")
                    instalarSiPermitido()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error de actualización", e)
                handler.post {
                    onEstado("No se pudo actualizar: ${e.message}")
                }
            } finally {
                conexion?.disconnect()
            }
        }
    }

    fun reanudarInstalacionPendiente() {
        if (apkPendiente?.exists() == true) {
            instalarSiPermitido()
        }
    }

    private fun instalarSiPermitido() {
        val archivo = apkPendiente ?: return

        if (!archivo.exists()) {
            apkPendiente = null
            return
        }

        if (Build.VERSION.SDK_INT >= 26 &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            AlertDialog.Builder(activity)
                .setTitle("Permitir actualización")
                .setMessage(
                    "Activa «Permitir desde esta fuente» para que Android " +
                    "pueda instalar la actualización."
                )
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("ABRIR AJUSTES") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${activity.packageName}")
                    )
                    activity.startActivity(intent)
                }
                .show()
            return
        }

        try {
            val uri = FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                archivo
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(
                    uri,
                    "application/vnd.android.package-archive"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            activity.startActivity(intent)
            apkPendiente = null
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo abrir el instalador", e)
            Toast.makeText(
                activity,
                "Error al abrir el instalador: ${e.message}",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
