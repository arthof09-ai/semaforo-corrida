package com.mestre.semaforo

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.mestre.semaforo.dados.Actualizacoes
import com.mestre.semaforo.dados.Capturas
import com.mestre.semaforo.dados.Definicoes
import com.mestre.semaforo.dados.Historico
import com.mestre.semaforo.dados.RegrasRemotas
import com.mestre.semaforo.motor.Limites
import com.mestre.semaforo.motor.Padroes
import com.mestre.semaforo.motor.Veredicto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ecrã principal do Semáforo de Corrida: estado das permissões, limites
 * (separados para Uber e 99), custo por km, alertas por cor, histórico
 * de ofertas e leituras falhadas.
 *
 * A interface é montada por código, de propósito: o projeto não usa
 * bibliotecas externas, para o build ser leve.
 */
class MainActivity : Activity() {

    private var perfilAtual = Definicoes.APP_UBER

    private lateinit var txtEstadoAcessibilidade: TextView
    private lateinit var txtEstadoSobreposicao: TextView

    private lateinit var campoKmVerde: EditText
    private lateinit var campoKmVermelho: EditText
    private lateinit var campoHoraVerde: EditText
    private lateinit var campoHoraVermelho: EditText
    private lateinit var campoNotaMinima: EditText
    private lateinit var campoCustoKm: EditText
    private lateinit var chaveContarBusca: Switch

    private lateinit var somVerde: CheckBox
    private lateinit var somAmarelo: CheckBox
    private lateinit var somVermelho: CheckBox
    private lateinit var vibVerde: CheckBox
    private lateinit var vibAmarelo: CheckBox
    private lateinit var vibVermelho: CheckBox

    private lateinit var txtResumoHistorico: TextView
    private lateinit var txtHistorico: TextView
    private lateinit var txtFalhas: TextView

    private lateinit var txtActualizacao: TextView
    private lateinit var btnActualizar: Button
    private var infoNovaVersao: Actualizacoes.InfoVersao? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        montarEcran()
        carregarCampos(perfilAtual)
        carregarGlobais()
        // regras novas e versão nova apanham-se sozinhas (máx. 1×/dia)
        RegrasRemotas.actualizarSePreciso(this)
        Actualizacoes.verificar(this) { info ->
            if (info != null) {
                infoNovaVersao = info
                txtActualizacao.text =
                    "⬆ Há uma versão nova do Semáforo (${info.versionName})!\n${info.notas}"
                txtActualizacao.visibility = View.VISIBLE
                btnActualizar.visibility = View.VISIBLE
            }
        }
    }

    override fun onResume() {
        super.onResume()
        atualizarEstados()
        atualizarHistorico()
        atualizarFalhas()
    }

    // ---------------- montagem do ecrã ----------------

    private fun montarEcran() {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply { addView(raiz) }
        setContentView(scroll)

        raiz.addView(titulo("🚦 Semáforo de Corrida", 24f))
        raiz.addView(texto(
            "Lê a oferta na Uber e na 99 e mostra um pop-up: VERDE = pega, " +
                "AMARELO = pensa, VERMELHO = não pega. O app NÃO aceita nem " +
                "recusa nada — quem decide és tu."
        ))

        // ---- aviso de versão nova (escondido até haver uma) ----
        txtActualizacao = texto("").apply { visibility = View.GONE }
        raiz.addView(txtActualizacao)
        btnActualizar = botao("⬆ Tocar para atualizar") {
            val info = infoNovaVersao ?: return@botao
            toast("A descarregar a versão nova…")
            Actualizacoes.descarregarEInstalar(this, info) { ok ->
                if (!ok) toast("Não consegui descarregar. Tenta outra vez com internet.")
            }
        }
        btnActualizar.visibility = View.GONE
        raiz.addView(btnActualizar)

        // ---- permissões ----
        raiz.addView(titulo("Permissões", 19f))
        txtEstadoAcessibilidade = texto("")
        raiz.addView(txtEstadoAcessibilidade)
        raiz.addView(botao("Abrir definições de acessibilidade") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        raiz.addView(texto(
            "Se o interruptor do Semáforo estiver cinzento (Android 13 ou mais novo): " +
                "Definições → Apps → Semáforo de Corrida → ⋮ (três pontinhos) → " +
                "“Permitir definições restritas”. Depois volta aqui e ativa a acessibilidade."
        ))
        txtEstadoSobreposicao = texto("")
        raiz.addView(txtEstadoSobreposicao)
        raiz.addView(botao("Permitir aparecer por cima das outras apps") {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        })

        // ---- limites por app ----
        raiz.addView(titulo("Limites — escolhe a app", 19f))
        val grupo = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rbUber = RadioButton(this).apply { text = "Uber"; textSize = 17f }
        val rb99 = RadioButton(this).apply { text = "99"; textSize = 17f }
        grupo.addView(rbUber)
        grupo.addView(rb99)
        rbUber.isChecked = true
        grupo.setOnCheckedChangeListener { _, id ->
            perfilAtual = if (id == rbUber.id) Definicoes.APP_UBER else Definicoes.APP_99
            carregarCampos(perfilAtual)
        }
        raiz.addView(grupo)

        campoKmVerde = campoNumerico()
        campoKmVermelho = campoNumerico()
        campoHoraVerde = campoNumerico()
        campoHoraVermelho = campoNumerico()
        campoNotaMinima = campoNumerico()
        raiz.addView(rotulo("R$/km para ser VERDE (pelo menos)"))
        raiz.addView(campoKmVerde)
        raiz.addView(rotulo("R$/km para ser VERMELHO (abaixo de)"))
        raiz.addView(campoKmVermelho)
        raiz.addView(rotulo("R$/hora para ser VERDE (pelo menos)"))
        raiz.addView(campoHoraVerde)
        raiz.addView(rotulo("R$/hora para ser VERMELHO (abaixo de)"))
        raiz.addView(campoHoraVermelho)
        raiz.addView(rotulo("Nota mínima do passageiro (abaixo disto nunca é verde)"))
        raiz.addView(campoNotaMinima)

        // ---- definições globais ----
        raiz.addView(titulo("O teu carro e a busca", 19f))
        campoCustoKm = campoNumerico()
        raiz.addView(rotulo("Custo por km do teu carro (R$) — para o lucro no pop-up"))
        raiz.addView(campoCustoKm)
        chaveContarBusca = Switch(this).apply {
            text = "Contar a busca (somar a ida até ao passageiro)"
            textSize = 16f
        }
        raiz.addView(chaveContarBusca)

        // ---- alertas por cor ----
        raiz.addView(titulo("Alertas por cor", 19f))
        raiz.addView(texto("Som e vibração diferentes para cada cor, para nem precisares de olhar logo."))
        somVerde = caixa("🟢 Som no VERDE")
        somAmarelo = caixa("🟡 Som no AMARELO")
        somVermelho = caixa("🔴 Som no VERMELHO")
        vibVerde = caixa("🟢 Vibração no VERDE")
        vibAmarelo = caixa("🟡 Vibração no AMARELO")
        vibVermelho = caixa("🔴 Vibração no VERMELHO")
        raiz.addView(somVerde); raiz.addView(somAmarelo); raiz.addView(somVermelho)
        raiz.addView(vibVerde); raiz.addView(vibAmarelo); raiz.addView(vibVermelho)

        raiz.addView(botao("💾 Guardar definições") { guardarTudo() })

        // ---- histórico ----
        raiz.addView(titulo("Histórico de ofertas de hoje", 19f))
        txtResumoHistorico = texto("")
        txtHistorico = texto("")
        raiz.addView(txtResumoHistorico)
        raiz.addView(txtHistorico)
        raiz.addView(botao("Limpar histórico") {
            Historico.limpar(this)
            atualizarHistorico()
            toast("Histórico limpo.")
        })
        raiz.addView(botao("Partilhar os textos crus da última oferta") {
            val ultimo = Historico.listar(this).firstOrNull()
            when {
                ultimo == null -> toast("Ainda não há ofertas lidas.")
                ultimo.ficheiroCrus.isBlank() ->
                    toast("Essa oferta é da versão antiga e não tem textos crus guardados.")
                else -> partilharFicheiros(listOf(ultimo.ficheiroCrus to "txt"))
            }
        })

        // ---- leituras falhadas e suspeitas ----
        raiz.addView(titulo("Leituras falhadas e suspeitas", 19f))
        raiz.addView(texto(
            "Quando uma oferta aparece mas o app não consegue lê-la — ou os " +
                "números saem absurdos — ele guarda sozinho um print da tela e " +
                "os textos crus. Partilha esses ficheiros com o Muse para o " +
                "leitor ser corrigido."
        ))
        txtFalhas = texto("")
        raiz.addView(txtFalhas)
        raiz.addView(botao("Partilhar a leitura com problema mais recente") {
            val bases = Capturas.listarProblemas(this)
            if (bases.isEmpty()) toast("Ainda não há leituras com problema guardadas.")
            else partilharFicheiros(
                listOf(bases.first() to "png", bases.first() to "txt")
            )
        })
    }

    // ---------------- carregar / guardar ----------------

    private fun carregarCampos(perfil: String) {
        val l = Definicoes.limites(this, perfil)
        campoKmVerde.setText(fmt(l.kmVerde))
        campoKmVermelho.setText(fmt(l.kmVermelho))
        campoHoraVerde.setText(fmtInt(l.horaVerde))
        campoHoraVermelho.setText(fmtInt(l.horaVermelho))
        campoNotaMinima.setText(fmt(l.notaMinima))
    }

    private fun carregarGlobais() {
        campoCustoKm.setText(fmt(Definicoes.custoKm(this)))
        chaveContarBusca.isChecked = Definicoes.contarBusca(this)
        somVerde.isChecked = Definicoes.somLigado(this, Veredicto.VERDE)
        somAmarelo.isChecked = Definicoes.somLigado(this, Veredicto.AMARELO)
        somVermelho.isChecked = Definicoes.somLigado(this, Veredicto.VERMELHO)
        vibVerde.isChecked = Definicoes.vibracaoLigada(this, Veredicto.VERDE)
        vibAmarelo.isChecked = Definicoes.vibracaoLigada(this, Veredicto.AMARELO)
        vibVermelho.isChecked = Definicoes.vibracaoLigada(this, Veredicto.VERMELHO)
    }

    private fun guardarTudo() {
        val limites = Limites(
            kmVerde = lerNumero(campoKmVerde, 2.00),
            kmVermelho = lerNumero(campoKmVermelho, 1.50),
            horaVerde = lerNumero(campoHoraVerde, 60.0),
            horaVermelho = lerNumero(campoHoraVermelho, 40.0),
            notaMinima = lerNumero(campoNotaMinima, 4.8)
        )
        Definicoes.guardarLimites(this, perfilAtual, limites)
        Definicoes.guardarCustoKm(this, lerNumero(campoCustoKm, 0.90))
        Definicoes.guardarContarBusca(this, chaveContarBusca.isChecked)
        Definicoes.guardarSom(this, Veredicto.VERDE, somVerde.isChecked)
        Definicoes.guardarSom(this, Veredicto.AMARELO, somAmarelo.isChecked)
        Definicoes.guardarSom(this, Veredicto.VERMELHO, somVermelho.isChecked)
        Definicoes.guardarVibracao(this, Veredicto.VERDE, vibVerde.isChecked)
        Definicoes.guardarVibracao(this, Veredicto.AMARELO, vibAmarelo.isChecked)
        Definicoes.guardarVibracao(this, Veredicto.VERMELHO, vibVermelho.isChecked)
        toast("Definições guardadas ✔")
    }

    private fun lerNumero(campo: EditText, omissao: Double): Double =
        try {
            Padroes.parseNumero(campo.text.toString())
        } catch (e: Exception) {
            omissao
        }

    // ---------------- estados e listas ----------------

    private fun atualizarEstados() {
        txtEstadoAcessibilidade.text =
            if (acessibilidadeLigada()) "Acessibilidade: ✅ LIGADA"
            else "Acessibilidade: ❌ DESLIGADA (é ela que lê a tela da oferta)"
        txtEstadoSobreposicao.text =
            if (Settings.canDrawOverlays(this)) "Aparecer por cima: ✅ PERMITIDO"
            else "Aparecer por cima: ❌ NÃO PERMITIDO (é o pop-up da cor)"
    }

    private fun acessibilidadeLigada(): Boolean {
        val esperado = "$packageName/${SemaforoService::class.java.name}"
        val ativados = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return ativados.split(':').any { it.equals(esperado, ignoreCase = true) }
    }

    private fun atualizarHistorico() {
        val (v, a, r) = Historico.resumoHoje(this)
        txtResumoHistorico.text =
            "Hoje: 🟢 $v verdes · 🟡 $a amarelas · 🔴 $r vermelhas (${v + a + r} ofertas lidas)"
        val registos = Historico.listar(this).take(60)
        if (registos.isEmpty()) {
            txtHistorico.text = "Ainda não há ofertas lidas."
            return
        }
        val hora = SimpleDateFormat("HH:mm", Locale("pt", "BR"))
        txtHistorico.text = registos.joinToString("\n") { reg ->
            val cor = when (reg.veredicto) {
                "VERDE" -> "🟢"; "AMARELO" -> "🟡"; else -> "🔴"
            }
            "$cor ${hora.format(Date(reg.instante))} · ${reg.app} · R$ ${fmt(reg.valor)} · " +
                "${fmt(reg.km)} km · ${reg.minutos} min · R$ ${fmt(reg.rsPorKm)}/km"
        }
    }

    private fun atualizarFalhas() {
        val bases = Capturas.listarProblemas(this)
        txtFalhas.text = if (bases.isEmpty()) {
            "Nenhuma leitura com problema guardada. 👍"
        } else {
            "${bases.size} leitura(s) com problema guardada(s). " +
                "A mais recente: ${bases.first()}"
        }
    }

    /** Partilha ficheiros das capturas (pares nome-base → extensão). */
    private fun partilharFicheiros(pares: List<Pair<String, String>>) {
        val uris = arrayListOf<Uri>()
        for ((base, ext) in pares) {
            if (Capturas.ficheiro(this, base, ext).exists()) {
                uris.add(Uri.parse("content://com.mestre.semaforo.falhas/$base.$ext"))
            }
        }
        if (uris.isEmpty()) {
            toast("Nada para partilhar.")
            return
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = if (uris[0].toString().endsWith(".png")) "image/png" else "text/plain"
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, "Partilhar leitura falhada"))
    }

    // ---------------- peças de interface ----------------

    private fun titulo(t: String, tamanho: Float): TextView = TextView(this).apply {
        text = t
        textSize = tamanho
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(14), 0, dp(6))
    }

    private fun texto(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 15f
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun rotulo(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 14f
        setPadding(0, dp(8), 0, 0)
    }

    private fun campoNumerico(): EditText = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        textSize = 18f
        setSingleLine(true)
    }

    private fun caixa(t: String): CheckBox = CheckBox(this).apply {
        text = t
        textSize = 16f
    }

    private fun botao(t: String, acao: (View) -> Unit): Button = Button(this).apply {
        text = t
        textSize = 16f
        setOnClickListener(acao)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fmt(v: Double): String = String.format(Locale("pt", "BR"), "%.2f", v)

    private fun fmtInt(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else fmt(v)
}
