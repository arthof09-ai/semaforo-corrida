package com.mestre.semaforo.dados

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Autodiagnóstico (v4): o que o serviço viu, contado em
 * SharedPreferences.
 *
 * Porquê: na v2/v3, um dia inteiro sem nenhuma leitura era um silêncio
 * sem explicação — não se sabia se o serviço estava morto, se não
 * tinha havido ofertas, ou se os cartões não estavam a ser
 * reconhecidos. Agora o serviço regista, a cada análise:
 *
 *  - a última hora a que viu QUALQUER janela da Uber/99;
 *  - contadores de HOJE: janelas alvo analisadas, ofertas lidas com
 *    veredicto, cartões não reconhecidos e leituras com problema
 *    (falhadas + suspeitas).
 *
 * A tela principal mostra estes números em linguagem simples, e é
 * assim que se distingue "serviço morto" (zero janelas) de "serviço
 * vivo mas sem reconhecer cartões" (janelas > 0, cartões > 0).
 *
 * Os contadores são do dia corrente: ao mudar o dia, recomeçam do
 * zero (a data fica guardada ao lado deles).
 */
object Diagnostico {

    private const val PREFS = "diagnostico"

    data class Resumo(
        /** Última vez (epoch ms) que o serviço viu uma janela da Uber/99; 0 = nunca. */
        val ultimaJanelaMs: Long,
        val janelasHoje: Int,
        val lidasHoje: Int,
        val cartoesHoje: Int,
        val problemasHoje: Int
    )

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun hoje(): String =
        SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())

    @Synchronized
    private fun registar(ctx: Context, chave: String, marcarUltima: Boolean = false) {
        val p = prefs(ctx)
        val mesmoDia = p.getString("dia", "") == hoje()
        val e = p.edit()
        if (!mesmoDia) {
            e.putString("dia", hoje())
            e.putInt("janelas", 0)
            e.putInt("lidas", 0)
            e.putInt("cartoes", 0)
            e.putInt("problemas", 0)
        }
        e.putInt(chave, (if (mesmoDia) p.getInt(chave, 0) else 0) + 1)
        if (marcarUltima) {
            e.putLong("ultima_janela_ms", System.currentTimeMillis())
        }
        e.apply()
    }

    /** O serviço analisou uma janela da Uber/99. */
    fun registarJanela(ctx: Context) = registar(ctx, "janelas", marcarUltima = true)

    /** Uma oferta foi lida e mostrada com veredicto (nova, pós-dedupe). */
    fun registarLida(ctx: Context) = registar(ctx, "lidas")

    /** Um ecrã com cara de cartão mas sem marcador foi guardado para estudo. */
    fun registarCartao(ctx: Context) = registar(ctx, "cartoes")

    /** Uma leitura falhada ou suspeita foi guardada para estudo. */
    fun registarProblema(ctx: Context) = registar(ctx, "problemas")

    fun resumo(ctx: Context): Resumo {
        val p = prefs(ctx)
        val mesmoDia = p.getString("dia", "") == hoje()
        fun contador(chave: String) = if (mesmoDia) p.getInt(chave, 0) else 0
        return Resumo(
            ultimaJanelaMs = p.getLong("ultima_janela_ms", 0L),
            janelasHoje = contador("janelas"),
            lidasHoje = contador("lidas"),
            cartoesHoje = contador("cartoes"),
            problemasHoje = contador("problemas")
        )
    }
}
