package com.mestre.semaforo

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.mestre.semaforo.dados.Actualizacoes
import com.mestre.semaforo.dados.Capturas
import java.io.File
import java.io.FileNotFoundException

/**
 * Provedor mínimo (só do Android, sem bibliotecas) para partilhar
 * ficheiros do app com outras apps (WhatsApp, Drive, e-mail…) e para
 * entregar o APK da auto-actualização ao instalador do Android.
 *
 * Serve duas pastas, e só ficheiros que estejam MESMO dentro delas:
 *  - a pasta das capturas (prints e textos crus das ofertas);
 *  - a pasta "update" (o APK descarregado pela auto-actualização).
 * Não está exportado: só serve a quem receber uma URI com permissão
 * temporária nossa.
 */
class FalhasProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun resolver(ctx: android.content.Context, nome: String): File? {
        val pastas = listOf(Capturas.pasta(ctx), Actualizacoes.pastaUpdate(ctx))
        for (pasta in pastas) {
            val ficheiro = File(pasta, nome)
            if (ficheiro.canonicalPath.startsWith(pasta.canonicalPath) && ficheiro.exists()) {
                return ficheiro
            }
        }
        return null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("sem contexto")
        val nome = uri.lastPathSegment ?: throw FileNotFoundException("sem nome")
        val ficheiro = resolver(ctx, nome) ?: throw FileNotFoundException(nome)
        return ParcelFileDescriptor.open(ficheiro, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = when {
        uri.lastPathSegment?.endsWith(".png") == true -> "image/png"
        uri.lastPathSegment?.endsWith(".apk") == true ->
            "application/vnd.android.package-archive"
        else -> "text/plain"
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
