package com.mestre.semaforo.dados

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Um registo do histórico de ofertas lidas. */
data class Registo(
    val instante: Long,
    val app: String, // "Uber" ou "99"
    val valor: Double,
    val km: Double,
    val minutos: Int,
    val nota: Double?,
    val rsPorKm: Double,
    val rsPorHora: Double,
    val lucro: Double,
    val veredicto: String, // VERDE / AMARELO / VERMELHO
    val paradas: Int,
    /**
     * Nome base (sem extensão) da captura com os textos crus desta
     * oferta, na pasta das capturas — partilhável para estudo (v2).
     * Vazio nos registos antigos (v1).
     */
    val ficheiroCrus: String = ""
)

/**
 * Histórico de ofertas: um ficheiro JSON-lines na memória interna do app.
 * Sobrevive a fechar o app. Guarda no máximo [MAX] registos (apaga os
 * mais antigos).
 */
object Historico {

    private const val NOME_FICHEIRO = "historico.jsonl"
    private const val MAX = 500

    private fun ficheiro(ctx: Context) = File(ctx.filesDir, NOME_FICHEIRO)

    @Synchronized
    fun adicionar(ctx: Context, r: Registo) {
        val f = ficheiro(ctx)
        val json = JSONObject()
            .put("ts", r.instante)
            .put("app", r.app)
            .put("valor", r.valor)
            .put("km", r.km)
            .put("min", r.minutos)
            .put("nota", r.nota ?: JSONObject.NULL)
            .put("rsKm", r.rsPorKm)
            .put("rsHora", r.rsPorHora)
            .put("lucro", r.lucro)
            .put("veredicto", r.veredicto)
            .put("paradas", r.paradas)
            .put("crus", r.ficheiroCrus)
            .toString()
        f.appendText(json + "\n")
        // rotação simples: se passou do limite, reescreve só com os últimos MAX
        val linhas = f.readLines().filter { it.isNotBlank() }
        if (linhas.size > MAX) {
            f.writeText(linhas.takeLast(MAX).joinToString("\n") + "\n")
        }
    }

    /** Todos os registos, do mais recente para o mais antigo. */
    fun listar(ctx: Context): List<Registo> {
        val f = ficheiro(ctx)
        if (!f.exists()) return emptyList()
        val resultado = mutableListOf<Registo>()
        for (linha in f.readLines()) {
            if (linha.isBlank()) continue
            try {
                val j = JSONObject(linha)
                resultado.add(
                    Registo(
                        instante = j.getLong("ts"),
                        app = j.getString("app"),
                        valor = j.getDouble("valor"),
                        km = j.getDouble("km"),
                        minutos = j.getInt("min"),
                        nota = if (j.isNull("nota")) null else j.getDouble("nota"),
                        rsPorKm = j.getDouble("rsKm"),
                        rsPorHora = j.getDouble("rsHora"),
                        lucro = j.getDouble("lucro"),
                        veredicto = j.getString("veredicto"),
                        paradas = j.optInt("paradas", 0),
                        ficheiroCrus = j.optString("crus", "")
                    )
                )
            } catch (e: Exception) {
                // linha danificada: ignora e continua
            }
        }
        return resultado.reversed()
    }

    /** Resumo de hoje: (verdes, amarelas, vermelhas). */
    fun resumoHoje(ctx: Context): Triple<Int, Int, Int> {
        val hoje = java.util.Calendar.getInstance()
        var verdes = 0
        var amarelas = 0
        var vermelhas = 0
        for (r in listar(ctx)) {
            val c = java.util.Calendar.getInstance().apply { timeInMillis = r.instante }
            val mesmoDia = c.get(java.util.Calendar.YEAR) == hoje.get(java.util.Calendar.YEAR) &&
                c.get(java.util.Calendar.DAY_OF_YEAR) == hoje.get(java.util.Calendar.DAY_OF_YEAR)
            if (!mesmoDia) continue
            when (r.veredicto) {
                "VERDE" -> verdes++
                "AMARELO" -> amarelas++
                "VERMELHO" -> vermelhas++
            }
        }
        return Triple(verdes, amarelas, vermelhas)
    }

    fun limpar(ctx: Context) {
        ficheiro(ctx).delete()
    }
}
