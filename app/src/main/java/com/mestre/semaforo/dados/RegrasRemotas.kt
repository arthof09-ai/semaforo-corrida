package com.mestre.semaforo.dados

import android.content.Context
import com.mestre.semaforo.motor.Regras
import org.json.JSONObject
import java.io.File

/**
 * Regras de leitura remotas (v2).
 *
 * O app descarrega o `regras.json` do repositório público do projeto
 * ao abrir (e no máximo 1×/dia) e passa a ler os cartões com essas
 * regras. Assim, quando a Uber/99 muda o desenho do cartão, a
 * correcção é um ficheiro de texto no repositório — NÃO é preciso
 * mandar um APK novo ao Mestre. Se a descarga falhar (sem rede,
 * ficheiro inválido), valem as últimas regras boas guardadas; se nunca
 * houve descarga, valem as regras embutidas no app ([Regras.OMISSAO]).
 */
object RegrasRemotas {

    const val URL_REGRAS =
        "https://raw.githubusercontent.com/arthof09-ai/semaforo-corrida/main/regras.json"

    private const val PREFS = "definicoes"
    private const val CHAVE_ULTIMA = "regras_ultima_descarga"
    private const val NOME_FICHEIRO = "regras-remotas.json"
    private const val DIA_MS = 24L * 60 * 60 * 1000

    @Volatile
    private var cache: Regras? = null

    /** As regras a usar agora: memória → últimas guardadas → embutidas. */
    fun regrasActuais(ctx: Context): Regras {
        cache?.let { return it }
        val guardadas = lerDoFicheiro(ctx)
        val r = guardadas ?: Regras.OMISSAO
        cache = r
        return r
    }

    /** Descarrega as regras se nunca foram descarregadas ou se passou um dia. */
    fun actualizarSePreciso(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ultima = prefs.getLong(CHAVE_ULTIMA, 0L)
        val temFicheiro = File(ctx.filesDir, NOME_FICHEIRO).exists()
        if (temFicheiro && System.currentTimeMillis() - ultima < DIA_MS) return
        val appCtx = ctx.applicationContext
        Thread {
            try {
                val texto = Rede.getTexto(URL_REGRAS) ?: return@Thread
                val regras = interpretar(texto) ?: return@Thread
                File(appCtx.filesDir, NOME_FICHEIRO).writeText(texto)
                prefs.edit()
                    .putLong(CHAVE_ULTIMA, System.currentTimeMillis())
                    .apply()
                cache = regras
            } catch (e: Exception) {
                // sem rede ou ficheiro mau: fica com as regras actuais
            }
        }.start()
    }

    private fun lerDoFicheiro(ctx: Context): Regras? = try {
        val f = File(ctx.filesDir, NOME_FICHEIRO)
        if (f.exists()) interpretar(f.readText()) else null
    } catch (e: Exception) {
        null
    }

    /**
     * Converte o JSON em [Regras]. Cada campo é opcional: o que faltar
     * ou for inválido (ex.: uma expressão que não compila) cai para o
     * valor embutido. Devolve null só se o JSON nem sequer for um objeto.
     */
    fun interpretar(texto: String): Regras? {
        return try {
            val j = JSONObject(texto)
            val base = Regras.OMISSAO

            fun regexDe(chave: String, omissao: String): String {
                val v = j.optString(chave, omissao)
                return try {
                    Regex(v)
                    v
                } catch (e: Exception) {
                    omissao
                }
            }

            fun listaDe(chave: String, omissao: List<String>): List<String> {
                val arr = j.optJSONArray(chave) ?: return omissao
                val out = (0 until arr.length())
                    .map { arr.optString(it) }
                    .filter { it.isNotBlank() }
                return out.ifEmpty { omissao }
            }

            Regras(
                regexValor = regexDe("regexValor", base.regexValor),
                regexKm = regexDe("regexKm", base.regexKm),
                regexMetros = regexDe("regexMetros", base.regexMetros),
                regexMin = regexDe("regexMin", base.regexMin),
                regexHoraMin = regexDe("regexHoraMin", base.regexHoraMin),
                regexNota = regexDe("regexNota", base.regexNota),
                regexParadas = regexDe("regexParadas", base.regexParadas),
                marcadoresOferta = listaDe("marcadoresOferta", base.marcadoresOferta),
                frasesSemOferta = listaDe("frasesSemOferta", base.frasesSemOferta),
                palavrasBusca = listaDe("palavrasBusca", base.palavrasBusca),
                palavrasNavegacao = listaDe("palavrasNavegacao", base.palavrasNavegacao),
                fracaoRegiaoCartao = j.optDouble("fracaoRegiaoCartao", base.fracaoRegiaoCartao),
                fracaoTopoExcluida = j.optDouble("fracaoTopoExcluida", base.fracaoTopoExcluida),
                rsKmMax = j.optDouble("rsKmMax", base.rsKmMax),
                rsHoraMax = j.optDouble("rsHoraMax", base.rsHoraMax),
                valorMax = j.optDouble("valorMax", base.valorMax),
                minMinutosViagem = j.optInt("minMinutosViagem", base.minMinutosViagem),
                janelaDedupeSeg = j.optInt("janelaDedupeSeg", base.janelaDedupeSeg)
            )
        } catch (e: Exception) {
            null
        }
    }
}
