package com.monitorelectrico.app.network

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class RegistroPrediccion(
    val circuito: String,
    val estado: String,
    val regresoEstimado: String,
    val proximoCorte: String,
    val fechaRegistro: Long
)

class AlmacenEstadoLocal(context: Context) {

    private val preferencias = context.getSharedPreferences(
        "almacen_estado_local",
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun guardar(estado: EstadoCircuito) {
        val clave = "estado_${estado.circuito}"
        val anterior = preferencias.getString(clave, null)

        val nuevo = JSONObject().apply {
            put("circuito", estado.circuito)
            put("estado", estado.estado)
            put("regresoEstimado", estado.regresoEstimado)
            put("proximoCorte", estado.proximoCorte)
            put("regresoEstimadoUtc", estado.regresoEstimadoUtc ?: JSONObject.NULL)
            put("proximoCorteUtc", estado.proximoCorteUtc ?: JSONObject.NULL)
            put("periodoMinutos", estado.periodoMinutos ?: JSONObject.NULL)
            put("duracionApagonMinutos", estado.duracionApagonMinutos ?: JSONObject.NULL)
            put("servicioMinutos", estado.servicioMinutos)
            put("observaciones", estado.observaciones)
            put("prediccion", estado.prediccion)
            put("ultimaActualizacion", estado.ultimaActualizacion)
            put("zonaCalculo", estado.zonaCalculo)
            put("advertencia", estado.advertencia)
        }

        preferencias.edit().putString(clave, nuevo.toString()).apply()

        if (estado.estado == "SIN_DATOS") return

        val cambio = try {
            if (anterior == null) {
                true
            } else {
                val viejo = JSONObject(anterior)
                viejo.optString("estado") != estado.estado ||
                    viejo.optString("regresoEstimado") != estado.regresoEstimado ||
                    viejo.optString("proximoCorte") != estado.proximoCorte
            }
        } catch (_: Exception) {
            true
        }

        if (cambio) agregarRegistro(estado)
    }

    fun cargar(circuito: String): EstadoCircuito? {
        val texto = preferencias.getString("estado_$circuito", null)
            ?: return null

        return try {
            val json = JSONObject(texto)

            EstadoCircuito(
                circuito = json.optString("circuito", circuito),
                estado = json.optString("estado", "SIN_DATOS"),
                regresoEstimado = json.optString("regresoEstimado", "No disponible"),
                proximoCorte = json.optString("proximoCorte", "No disponible"),
                regresoEstimadoUtc = json.optNullableString("regresoEstimadoUtc"),
                proximoCorteUtc = json.optNullableString("proximoCorteUtc"),
                periodoMinutos = json.optNullableDouble("periodoMinutos"),
                duracionApagonMinutos = json.optNullableDouble("duracionApagonMinutos"),
                servicioMinutos = json.optInt("servicioMinutos", 180),
                observaciones = json.optInt("observaciones", 0),
                prediccion = json.optBoolean("prediccion", false),
                ultimaActualizacion = json.optString("ultimaActualizacion", ""),
                zonaCalculo = json.optString("zonaCalculo", ""),
                advertencia = json.optString(
                    "advertencia",
                    "Predicción estadística, no confirmación oficial."
                )
            )
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    private fun agregarRegistro(estado: EstadoCircuito) {
        val historial = JSONArray(
            preferencias.getString("historial_predicciones", "[]")
        )

        val registro = JSONObject().apply {
            put("circuito", estado.circuito)
            put("estado", estado.estado)
            put("regresoEstimado", estado.regresoEstimado)
            put("proximoCorte", estado.proximoCorte)
            put("fechaRegistro", System.currentTimeMillis())
        }

        val nuevoHistorial = JSONArray()
        nuevoHistorial.put(registro)

        val inicio = (historial.length() - 199).coerceAtLeast(0)
        for (i in inicio until historial.length()) {
            nuevoHistorial.put(historial.getJSONObject(i))
        }

        preferencias.edit()
            .putString("historial_predicciones", nuevoHistorial.toString())
            .apply()
    }

    fun obtenerHistorial(): List<RegistroPrediccion> {
        return try {
            val json = JSONArray(
                preferencias.getString("historial_predicciones", "[]")
            )
            val resultado = mutableListOf<RegistroPrediccion>()

            for (i in json.length() - 1 downTo 0) {
                val item = json.getJSONObject(i)
                resultado.add(
                    RegistroPrediccion(
                        circuito = item.optString("circuito"),
                        estado = item.optString("estado"),
                        regresoEstimado = item.optString("regresoEstimado"),
                        proximoCorte = item.optString("proximoCorte"),
                        fechaRegistro = item.optLong("fechaRegistro")
                    )
                )
            }

            resultado
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun JSONObject.optNullableString(clave: String): String? {
        if (!has(clave) || isNull(clave)) return null
        return optString(clave).takeIf { it.isNotBlank() && it != "null" }
    }

    private fun JSONObject.optNullableDouble(clave: String): Double? {
        if (!has(clave) || isNull(clave)) return null
        return optDouble(clave).takeIf { it.isFinite() }
    }
}
