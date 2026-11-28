package com.mestre.semaforo.dados

import android.content.Context
import com.mestre.semaforo.motor.Limites
import com.mestre.semaforo.motor.Veredicto

/**
 * Definições guardadas em SharedPreferences.
 *
 * Os limites são SEPARADOS por app: perfil "uber" e perfil "n99".
 * O custo por km é global (é o mesmo carro nas duas apps).
 * Os alertas (som/vibração) são ligáveis por cor.
 */
object Definicoes {

    private const val PREFS = "definicoes"

    const val APP_UBER = "uber"
    const val APP_99 = "n99"

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------- limites por app ----------

    fun limites(ctx: Context, app: String): Limites {
        val p = prefs(ctx)
        return Limites(
            kmVerde = p.getFloat("${app}_km_verde", 2.00f).toDouble(),
            kmVermelho = p.getFloat("${app}_km_vermelho", 1.50f).toDouble(),
            horaVerde = p.getFloat("${app}_hora_verde", 60f).toDouble(),
            horaVermelho = p.getFloat("${app}_hora_vermelho", 40f).toDouble(),
            notaMinima = p.getFloat("${app}_nota_minima", 4.8f).toDouble()
        )
    }

    fun guardarLimites(ctx: Context, app: String, l: Limites) {
        prefs(ctx).edit()
            .putFloat("${app}_km_verde", l.kmVerde.toFloat())
            .putFloat("${app}_km_vermelho", l.kmVermelho.toFloat())
            .putFloat("${app}_hora_verde", l.horaVerde.toFloat())
            .putFloat("${app}_hora_vermelho", l.horaVermelho.toFloat())
            .putFloat("${app}_nota_minima", l.notaMinima.toFloat())
            .apply()
    }

    // ---------- definições globais ----------

    /** Custo por km do carro, para o lucro estimado. Omissão: R$ 0,90. */
    fun custoKm(ctx: Context): Double =
        prefs(ctx).getFloat("custo_km", 0.90f).toDouble()

    fun guardarCustoKm(ctx: Context, valor: Double) {
        prefs(ctx).edit().putFloat("custo_km", valor.toFloat()).apply()
    }

    /** Chave "contar a busca": soma busca + viagem. Ligada por omissão. */
    fun contarBusca(ctx: Context): Boolean =
        prefs(ctx).getBoolean("contar_busca", true)

    fun guardarContarBusca(ctx: Context, valor: Boolean) {
        prefs(ctx).edit().putBoolean("contar_busca", valor).apply()
    }

    // ---------- alertas por cor ----------

    fun somLigado(ctx: Context, v: Veredicto): Boolean =
        prefs(ctx).getBoolean("som_${v.name}", true)

    fun guardarSom(ctx: Context, v: Veredicto, ligado: Boolean) {
        prefs(ctx).edit().putBoolean("som_${v.name}", ligado).apply()
    }

    fun vibracaoLigada(ctx: Context, v: Veredicto): Boolean =
        prefs(ctx).getBoolean("vib_${v.name}", true)

    fun guardarVibracao(ctx: Context, v: Veredicto, ligado: Boolean) {
        prefs(ctx).edit().putBoolean("vib_${v.name}", ligado).apply()
    }
}
