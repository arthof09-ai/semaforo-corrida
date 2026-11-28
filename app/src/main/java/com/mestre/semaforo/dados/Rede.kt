package com.mestre.semaforo.dados

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Descargas HTTP mínimas (sem bibliotecas): texto e ficheiros.
 * Usado pelas regras remotas e pela auto-actualização do app.
 * Todas as funções bloqueiam — chamar sempre fora da thread principal.
 */
object Rede {

    fun getTexto(url: String): String? {
        var lig: HttpURLConnection? = null
        return try {
            lig = URL(url).openConnection() as HttpURLConnection
            lig.connectTimeout = 6_000
            lig.readTimeout = 6_000
            lig.instanceFollowRedirects = true
            if (lig.responseCode != HttpURLConnection.HTTP_OK) return null
            lig.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            lig?.disconnect()
        }
    }

    fun descarregarFicheiro(url: String, destino: File): Boolean {
        var lig: HttpURLConnection? = null
        return try {
            lig = URL(url).openConnection() as HttpURLConnection
            lig.connectTimeout = 8_000
            lig.readTimeout = 30_000
            lig.instanceFollowRedirects = true
            if (lig.responseCode != HttpURLConnection.HTTP_OK) return false
            destino.parentFile?.mkdirs()
            lig.inputStream.use { entrada ->
                destino.outputStream().use { saida -> entrada.copyTo(saida) }
            }
            destino.length() > 0
        } catch (e: Exception) {
            false
        } finally {
            lig?.disconnect()
        }
    }
}
