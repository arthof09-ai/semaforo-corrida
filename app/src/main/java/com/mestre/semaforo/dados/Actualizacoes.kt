package com.mestre.semaforo.dados

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File

/**
 * Auto-actualização do app (v2) — o fim do "mandar outro APK".
 *
 * Ao abrir, o app lê o `versao.json` do repositório público do projeto.
 * Se houver uma versão mais nova, mostra um aviso dentro do app:
 * "Há uma versão nova — tocar para atualizar". Ao tocar, o app
 * descarrega o APK novo e abre o instalador do Android; o toque final
 * em "Instalar" é do Mestre — é o mínimo que o Android permite fora de
 * uma loja, e é também a garantia de que nada se instala sem ele ver.
 *
 * A actualização instala POR CIMA da versão anterior (mesmo pacote,
 * mesma assinatura), sem perder definições nem histórico.
 */
object Actualizacoes {

    const val URL_VERSAO =
        "https://raw.githubusercontent.com/arthof09-ai/semaforo-corrida/main/versao.json"

    const val NOME_APK = "semaforo-update.apk"

    data class InfoVersao(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val notas: String
    )

    /** Pasta onde fica o APK descarregado (partilhada pelo FalhasProvider). */
    fun pastaUpdate(ctx: Context): File {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        return File(base, "update").apply { mkdirs() }
    }

    /** O versionCode da versão instalada neste telefone. */
    fun versionCodeInstalado(ctx: Context): Int = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionCode
    } catch (e: Exception) {
        0
    }

    /** O nome da versão instalada neste telefone ("4.0"), ou "" se não der para ler. */
    fun versionNameInstalado(ctx: Context): String = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    /**
     * Verifica (em segundo plano) se há versão nova.
     * O callback corre na thread principal; recebe a [InfoVersao] nova
     * ou null (sem rede, sem novidade, ou ficheiro inválido).
     */
    fun verificar(ctx: Context, callback: (InfoVersao?) -> Unit) {
        val appCtx = ctx.applicationContext
        val principal = Handler(Looper.getMainLooper())
        Thread {
            val info = try {
                val texto = Rede.getTexto(URL_VERSAO)
                if (texto == null) {
                    null
                } else {
                    val j = JSONObject(texto)
                    val remota = InfoVersao(
                        versionCode = j.getInt("versionCode"),
                        versionName = j.optString("versionName", ""),
                        apkUrl = j.getString("apkUrl"),
                        notas = j.optString("notas", "")
                    )
                    if (remota.versionCode > versionCodeInstalado(appCtx)) remota else null
                }
            } catch (e: Exception) {
                null
            }
            principal.post { callback(info) }
        }.start()
    }

    /**
     * Descarrega o APK da versão nova e abre o instalador do Android.
     * O callback corre na thread principal com o resultado da descarga.
     */
    fun descarregarEInstalar(ctx: Context, info: InfoVersao, callback: (Boolean) -> Unit) {
        val appCtx = ctx.applicationContext
        val principal = Handler(Looper.getMainLooper())
        Thread {
            val destino = File(pastaUpdate(appCtx), NOME_APK)
            val ok = Rede.descarregarFicheiro(info.apkUrl, destino)
            principal.post {
                if (ok) abrirInstalador(appCtx, destino)
                callback(ok)
            }
        }.start()
    }

    private fun abrirInstalador(ctx: Context, apk: File) {
        // servido pelo FalhasProvider (autoridade já declarada no manifesto)
        val uri = Uri.parse("content://com.mestre.semaforo.falhas/${apk.name}")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            // sem actividade capaz de instalar: o Mestre abre o ficheiro à mão
        }
    }
}
