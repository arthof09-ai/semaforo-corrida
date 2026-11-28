package com.mestre.semaforo.dados

import android.content.Context
import android.graphics.Bitmap
import com.mestre.semaforo.motor.NoEcra
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Capturas de ecrãs de oferta (v2).
 *
 * Na v1 só se guardava a tela quando a leitura FALHAVA por completo —
 * e a leitura errada da corrida de 28/11 (que "leu" R$ 93,66 / 0,5 km)
 * passou sem deixar rasto útil. Agora guarda-se SEMPRE:
 *
 *  - em TODA a oferta detetada, um .txt com os textos crus E as suas
 *    posições no ecrã (é esta matéria que permite corrigir o leitor
 *    com o cartão real);
 *  - print (PNG) quando a leitura falha ou é suspeita.
 *
 * Tipos: "ok" (leu bem), "falha" (não deu para ler), "suspeita"
 * (leu mas os números eram absurdos — travão de sanidade).
 *
 * Rotação: no máximo [MAX_TXT] capturas e [MAX_PNG] prints
 * (apaga os mais antigos).
 */
object Capturas {

    const val MAX_TXT = 100
    const val MAX_PNG = 50

    const val TIPO_OK = "ok"
    const val TIPO_FALHA = "falha"
    const val TIPO_SUSPEITA = "suspeita"

    fun pasta(ctx: Context): File {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        return File(base, "capturas").apply { mkdirs() }
    }

    /**
     * Guarda uma captura e devolve o nome base (sem extensão).
     * Nome: `AAAAmmDD-HHMMSS-tipo-hash` — a ordem alfabética é a
     * cronológica, o que torna a rotação e a listagem triviais.
     */
    fun guardar(
        ctx: Context,
        pacote: String,
        nos: List<NoEcra>,
        tipo: String,
        print: Bitmap?
    ): String {
        val agora = Date()
        val carimbo = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(agora)
        val hash = Integer.toHexString(nos.joinToString("|") { it.texto }.hashCode()).takeLast(4)
        val nome = "$carimbo-$tipo-$hash"
        val dir = pasta(ctx)

        if (print != null) {
            try {
                FileOutputStream(File(dir, "$nome.png")).use { out ->
                    print.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } catch (e: Exception) {
                // sem print, guarda-se na mesma o .txt
            }
        }

        val conteudo = StringBuilder()
            .appendLine("pacote: $pacote")
            .appendLine("tipo: $tipo")
            .appendLine(
                "quando: " + SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale("pt", "BR")).format(agora)
            )
            .appendLine("--- textos crus lidos da tela (posição: esq,topo,dir,fundo) ---")
            .apply {
                nos.forEach {
                    appendLine("[${it.esquerda},${it.topo},${it.direita},${it.fundo}] ${it.texto}")
                }
            }
            .toString()
        try {
            File(dir, "$nome.txt").writeText(conteudo)
        } catch (e: Exception) {
            // sem espaço ou sem permissão: não há mais nada a fazer
        }
        rodar(ctx)
        return nome
    }

    /** O tipo de uma captura a partir do nome base. */
    fun tipoDe(base: String): String = base.split("-").getOrNull(2) ?: ""

    /** Bases (sem extensão) de todas as capturas, da mais recente para a mais antiga. */
    fun listar(ctx: Context): List<String> {
        val ficheiros = pasta(ctx).listFiles() ?: return emptyList()
        return ficheiros
            .filter { it.extension == "png" || it.extension == "txt" }
            .map { it.nameWithoutExtension }
            .distinct()
            .sortedDescending()
    }

    /** Só as capturas que precisam de estudo: falhas e suspeitas. */
    fun listarProblemas(ctx: Context): List<String> =
        listar(ctx).filter { tipoDe(it) == TIPO_FALHA || tipoDe(it) == TIPO_SUSPEITA }

    fun ficheiro(ctx: Context, base: String, extensao: String): File =
        File(pasta(ctx), "$base.$extensao")

    private fun rodar(ctx: Context) {
        val dir = pasta(ctx)
        val bases = listar(ctx) // recentes primeiro
        if (bases.size > MAX_TXT) {
            for (base in bases.drop(MAX_TXT)) {
                File(dir, "$base.txt").delete()
                File(dir, "$base.png").delete()
            }
        }
        val pngs = (dir.listFiles { f -> f.extension == "png" } ?: emptyArray())
            .map { it.nameWithoutExtension }
            .sortedDescending()
        if (pngs.size > MAX_PNG) {
            for (base in pngs.drop(MAX_PNG)) {
                File(dir, "$base.png").delete()
            }
        }
    }
}
