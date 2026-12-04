package com.monitorelectrico.app.network

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class CircuitoCatalogo(
    val nombre: String,
    val estado: String
)

data class EstadoCircuito(
    val circuito: String,
    val estado: String,
    val regresoEstimado: String,
    val proximoCorte: String,
    val regresoEstimadoUtc: String?,
    val proximoCorteUtc: String?,
    val periodoMinutos: Double?,
    val duracionApagonMinutos: Double?,
    val servicioMinutos: Int,
    val observaciones: Int,
    val prediccion: Boolean,
    val ultimaActualizacion: String,
    val zonaCalculo: String,
    val advertencia: String
) {
    val tieneDatos: Boolean
        get() = estado != "SIN_DATOS"

    val tieneHorarios: Boolean
        get() = tieneDatos &&
            (!regresoEstimadoUtc.isNullOrBlank() ||
             !proximoCorteUtc.isNullOrBlank())
}

data class CircuitoData(
    val estado: String,
    val regresoEstimado: String,
    val proximoCorte: String
)

data class MonitorData(
    val cto3: CircuitoData,
    val piedraBlanca: CircuitoData,
    val ultimaActualizacion: String
)

class MonitorApi(private val apiUrl: String) {

    companion object {
        const val URL_BASE =
            "http://209.38.244.140:25574"
    }

    // Descarga el catálogo completo de circuitos.
    fun obtenerCatalogo(
        callback: (List<CircuitoCatalogo>?, String?) -> Unit
    ) {
        Thread {
            try {
                val json = solicitarJson("$URL_BASE/api/circuitos")
                val listaJson = json.getJSONArray("circuitos")
                val lista = mutableListOf<CircuitoCatalogo>()

                for (i in 0 until listaJson.length()) {
                    val item = listaJson.getJSONObject(i)
                    val nombre = item.optString("nombre", "").trim()

                    if (nombre.isNotEmpty()) {
                        lista.add(
                            CircuitoCatalogo(
                                nombre = nombre,
                                estado = item.optString(
                                    "estado",
                                    "SIN_DATOS"
                                )
                            )
                        )
                    }
                }

                if (lista.isEmpty()) {
                    throw Exception("El servidor no entregó circuitos")
                }

                callback(lista, null)

            } catch (e: Exception) {
                callback(
                    null,
                    e.message ?: "Error al descargar el catálogo"
                )
            }
        }.start()
    }

    // Consulta las predicciones de cualquier circuito.
    fun obtenerEstado(
        nombreCircuito: String,
        callback: (EstadoCircuito?, String?) -> Unit
    ) {
        Thread {
            try {
                val nombreCodificado = URLEncoder.encode(
                    nombreCircuito,
                    "UTF-8"
                ).replace("+", "%20")

                val json = solicitarJson(
                    "$URL_BASE/api/estado/$nombreCodificado"
                )

                val datos = EstadoCircuito(
                    circuito = json.optString(
                        "circuito",
                        nombreCircuito
                    ),
                    estado = json.optString(
                        "estado",
                        "SIN_DATOS"
                    ),
                    regresoEstimado = formatearFechaHora(
                        json.optString("regreso_estimado_utc", ""),
                        json.optString("regreso_estimado", "No disponible")
                    ),
                    proximoCorte = formatearFechaHora(
                        json.optString("proximo_corte_utc", ""),
                        json.optString("proximo_corte", "No disponible")
                    ),
                    regresoEstimadoUtc = json.valorUtc(
                        "regreso_estimado_utc"
                    ),
                    proximoCorteUtc = json.valorUtc(
                        "proximo_corte_utc"
                    ),
                    periodoMinutos = json.optDoubleNullable(
                        "periodo_minutos"
                    ),
                    duracionApagonMinutos = json.optDoubleNullable(
                        "duracion_apagon_minutos"
                    ),
                    servicioMinutos = json.optInt(
                        "servicio_minutos",
                        180
                    ),
                    observaciones = json.optInt(
                        "observaciones",
                        0
                    ),
                    prediccion = json.optBoolean(
                        "prediccion",
                        false
                    ),
                    ultimaActualizacion = json.optString(
                        "ultima_actualizacion",
                        ""
                    ),
                    zonaCalculo = json.optString(
                        "zona_calculo",
                        ""
                    ),
                    advertencia = json.optString(
                        "advertencia",
                        "Predicción estadística, no confirmación oficial."
                    )
                )

                callback(datos, null)

            } catch (e: Exception) {
                callback(
                    null,
                    e.message ?: "Error al consultar el circuito"
                )
            }
        }.start()
    }

    // Conserva la consulta anterior mientras migramos la pantalla.
    fun obtenerDatos(
        callback: (MonitorData?, String?) -> Unit
    ) {
        Thread {
            try {
                val json = solicitarJson(apiUrl)

                val cto3Json = json.getJSONObject("cto3")
                val piedraJson = json.getJSONObject("piedra_blanca")

                val datos = MonitorData(
                    cto3 = CircuitoData(
                        estado = cto3Json.getString("estado"),
                        regresoEstimado = formatearFechaHora(
                            cto3Json.optString(
                                "regreso_estimado_utc",
                                ""
                            ),
                            cto3Json.optString(
                                "regreso_estimado",
                                "--:--"
                            )
                        ),
                        proximoCorte = formatearFechaHora(
                            cto3Json.optString(
                                "proximo_corte_utc",
                                ""
                            ),
                            cto3Json.optString(
                                "proximo_corte",
                                "--:--"
                            )
                        )
                    ),
                    piedraBlanca = CircuitoData(
                        estado = piedraJson.getString("estado"),
                        regresoEstimado = formatearFechaHora(
                            piedraJson.optString(
                                "regreso_estimado_utc",
                                ""
                            ),
                            piedraJson.optString(
                                "regreso_estimado",
                                "--:--"
                            )
                        ),
                        proximoCorte = formatearFechaHora(
                            piedraJson.optString(
                                "proximo_corte_utc",
                                ""
                            ),
                            piedraJson.optString(
                                "proximo_corte",
                                "--:--"
                            )
                        )
                    ),
                    ultimaActualizacion = json.optString(
                        "ultima_actualizacion",
                        "Sin información"
                    )
                )

                callback(datos, null)

            } catch (e: Exception) {
                callback(null, e.message ?: "Error de conexión")
            }
        }.start()
    }

    private fun solicitarJson(direccion: String): JSONObject {
        var conexion: HttpURLConnection? = null

        try {
            conexion = URL(direccion).openConnection()
                as HttpURLConnection

            conexion.requestMethod = "GET"
            conexion.connectTimeout = 15000
            conexion.readTimeout = 15000
            conexion.setRequestProperty(
                "Accept",
                "application/json"
            )

            val codigo = conexion.responseCode

            if (codigo != HttpURLConnection.HTTP_OK) {
                throw Exception("Error del servidor: HTTP $codigo")
            }

            val respuesta = conexion.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            return JSONObject(respuesta)

        } finally {
            conexion?.disconnect()
        }
    }

    // Las fechas UTC se convierten a la zona configurada en Android.
    private fun formatearFechaHora(
        utc: String,
        alternativa: String
    ): String {
        if (utc.isBlank() || utc == "null") {
            return alternativa
        }

        return try {
            val textoUtc = utc.take(19)

            val entrada = SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss",
                Locale.US
            ).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }

            val fecha: Date = entrada.parse(textoUtc)
                ?: return alternativa

            val horaFormato = SimpleDateFormat(
                "h:mm a",
                Locale.getDefault()
            ).apply {
                timeZone = TimeZone.getDefault()
            }

            val fechaFormato = SimpleDateFormat(
                "dd/MM/yyyy",
                Locale.getDefault()
            ).apply {
                timeZone = TimeZone.getDefault()
            }

            "${horaFormato.format(fecha)}\n${fechaFormato.format(fecha)}"

        } catch (e: Exception) {
            alternativa
        }
    }

    private fun JSONObject.valorUtc(clave: String): String? {
        if (isNull(clave)) return null

        val valor = optString(clave, "")
        return valor.takeIf {
            it.isNotBlank() && it != "null"
        }
    }

    private fun JSONObject.optDoubleNullable(
        clave: String
    ): Double? {
        if (isNull(clave)) return null

        val valor = optDouble(clave, Double.NaN)
        return valor.takeIf { it.isFinite() }
    }
}
