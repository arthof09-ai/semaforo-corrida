package com.mestre.semaforo

import android.app.Activity
import android.content.Intent
import android.graphics.Color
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
import com.mestre.semaforo.dados.Diagnostico
import com.mestre.semaforo.dados.Historico
import com.mestre.semaforo.dados.RegrasRemotas
import com.mestre.semaforo.motor.Limites
import com.mestre.semaforo.motor.Padroes
import com.mestre.semaforo.motor.Veredicto
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ecrã principal do Semáforo de Corrida.
 *
 * V4 — visual novo, com a REGRA DE OURO do Mestre: "avisos só aparecem
 * quando precisa". Quando está tudo certo (acessibilidade ligada,
 * sobreposição permitida, sem versão nova), a frente da tela é QUIETA:
 * só a linha discreta "🟢 Vigiando · versão X". Os cartões de acção
 * (activar acessibilidade, permitir sobreposição, actualizar) só
 * existem no ecrã enquanto a condição correspondente estiver por
 * resolver — resolvida, somem.
 *
 * A versão instalada está sempre visível, e quando ela muda em
 * relação à última abertura, o app confirma uma vez:
 * "✔ Atualizado para a versão X".
 *
 * O autodiagnóstico ([Diagnostico]) mostra o que o serviço viu hoje —
 * é o fim do silêncio sem explicação.
 *
 * A interface é montada por código, de propósito: o projeto não usa
 * bibliotecas externas, para o build ser leve.
 */
class MainActivity : Activity() {

    companion object {
        private const val PREFS_ESTADO = "estado_app"
        private const val CHAVE_VERSAO_VISTA = "versao_vista"
    }

    private var perfilAtual = Definicoes.APP_UBER

    // ---- topo: estado discreto + diagnóstico + cartões de acção ----
    private lateinit var txtLinhaEstado: TextView
    private lateinit var txtAvisoActualizado: TextView
    private lateinit var txtDiagnostico: TextView
    private lateinit var cartaoAcessibilidade: LinearLayout
    private lateinit var cartaoSobreposicao: LinearLayout
    private lateinit var cartaoActualizacao: LinearLayout
    private lateinit var txtActualizacao: TextView
    private lateinit var btnActualizar: Button
    private var infoNovaVersao: Actualizacoes.InfoVersao? = null

    // ---- limites e definições ----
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

    // ---- histórico, capturas, actualizações ----
    private lateinit var txtResumoHistorico: TextView
    private lateinit var historicoContainer: LinearLayout
    private lateinit var txtCapturas: TextView
    private lateinit var txtVersaoActual: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        montarEcran()
        carregarCampos(perfilAtual)
        carregarGlobais()
        verificarMudancaDeVersao()
        // regras novas e versão nova apanham-se sozinhas (máx. 1×/dia)
        RegrasRemotas.actualizarSePreciso(this)
        Actualizacoes.verificar(this) { info ->
            if (info != null) {
                infoNovaVersao = info
                mostrarCartaoActualizacao()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // o estado é relido a cada abertura/regresso: permissões que
        // tenham sido ligadas nas Definições fazem o cartão sumir
        atualizarEstados()
        atualizarHistorico()
        atualizarCapturas()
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

        // ---- linha discreta de estado + confirmação de actualização ----
        txtLinhaEstado = TextView(this).apply {
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, dp(2))
        }
        raiz.addView(txtLinhaEstado)
        txtAvisoActualizado = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(24, 128, 56))
            setPadding(0, dp(2), 0, dp(2))
            visibility = View.GONE
        }
        raiz.addView(txtAvisoActualizado)
        txtDiagnostico = texto("")
        raiz.addView(txtDiagnostico)

        // ---- cartão: acessibilidade desligada (só aparece nesse caso) ----
        cartaoAcessibilidade = cartao(Color.rgb(254, 226, 226))
        cartaoAcessibilidade.addView(textoCartao(
            "⚠️ A acessibilidade está DESLIGADA — é ela que lê a tela da oferta. " +
                "Sem ela, o Semáforo não vê corrida nenhuma."
        ))
        cartaoAcessibilidade.addView(botao("Abrir definições de acessibilidade") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        cartaoAcessibilidade.addView(textoCartao(
            "Se o interruptor do Semáforo estiver cinzento (Android 13 ou mais novo): " +
                "Definições → Apps → Semáforo de Corrida → ⋮ (três pontinhos) → " +
                "“Permitir definições restritas”. Depois volta aqui e ativa a acessibilidade."
        ))
        raiz.addView(cartaoAcessibilidade)

        // ---- cartão: sobreposição em falta (só aparece nesse caso) ----
        cartaoSobreposicao = cartao(Color.rgb(254, 226, 226))
        cartaoSobreposicao.addView(textoCartao(
            "⚠️ Falta permitir APARECER POR CIMA das outras apps — é o pop-up da cor."
        ))
        cartaoSobreposicao.addView(botao("Permitir aparecer por cima das outras apps") {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        })
        raiz.addView(cartaoSobreposicao)

        // ---- cartão: versão nova (só aparece quando há uma) ----
        cartaoActualizacao = cartao(Color.rgb(220, 252, 231))
        txtActualizacao = textoCartao("")
        cartaoActualizacao.addView(txtActualizacao)
        btnActualizar = botao("⬆ Tocar para atualizar") {
            val info = infoNovaVersao ?: return@botao
            toast("A descarregar a versão nova…")
            Actualizacoes.descarregarEInstalar(this, info) { ok ->
                if (!ok) toast("Não consegui descarregar. Tenta outra vez com internet.")
            }
        }
        cartaoActualizacao.addView(btnActualizar)
        raiz.addView(cartaoActualizacao)

        // ---- os seus limites ----
        raiz.addView(titulo("Os seus limites", 20f))
        raiz.addView(texto("Escolhe a app — os limites são guardados em separado para cada uma."))
        val grupo = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rbUber = RadioButton(this).apply {
            text = "Uber"; textSize = 18f; minHeight = dp(48)
            setPadding(0, 0, dp(24), 0)
        }
        val rb99 = RadioButton(this).apply {
            text = "99"; textSize = 18f; minHeight = dp(48)
        }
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

        raiz.addView(titulo("O teu carro e a busca", 18f))
        campoCustoKm = campoNumerico()
        raiz.addView(rotulo("Custo por km do teu carro (R$) — para o lucro no pop-up"))
        raiz.addView(campoCustoKm)
        chaveContarBusca = Switch(this).apply {
            text = "Contar a busca (somar a ida até ao passageiro)"
            textSize = 17f
            minHeight = dp(48)
        }
        raiz.addView(chaveContarBusca)

        // ---- som e vibração ----
        raiz.addView(titulo("Som e vibração", 20f))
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

        // ---- histórico de hoje ----
        raiz.addView(titulo("Histórico de hoje", 20f))
        txtResumoHistorico = texto("")
        historicoContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        raiz.addView(txtResumoHistorico)
        raiz.addView(historicoContainer)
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

        // ---- capturas para estudo ----
        raiz.addView(titulo("Capturas para estudo", 20f))
        raiz.addView(texto(
            "Quando uma oferta aparece mas o app não consegue lê-la — ou os " +
                "números saem absurdos — ele guarda sozinho um print da tela e " +
                "os textos crus. O mesmo acontece quando um cartão aparece sem " +
                "as palavras que o app conhece (cartão não reconhecido). " +
                "Partilha esses ficheiros com o Muse para o leitor ser corrigido."
        ))
        txtCapturas = texto("")
        raiz.addView(txtCapturas)
        raiz.addView(botao("Partilhar a captura para estudo mais recente") {
            val bases = Capturas.listarProblemas(this)
            if (bases.isEmpty()) toast("Ainda não há capturas para estudo guardadas.")
            else partilharFicheiros(
                listOf(bases.first() to "png", bases.first() to "txt")
            )
        })

        // ---- actualizações ----
        raiz.addView(titulo("Atualizações", 20f))
        txtVersaoActual = texto("")
        raiz.addView(txtVersaoActual)
        raiz.addView(texto(
            "O app procura versões novas sozinho quando abre — e as regras " +
                "de leitura também se atualizam sozinhas. Quando houver uma " +
                "versão nova, aparece um aviso no topo desta tela."
        ))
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

    // ---------------- estado, diagnóstico, versão ----------------

    /**
     * Relê o estado (permissões + versão nova pendente) e mostra SÓ o
     * que precisa de acção — a regra de ouro da v4. Com tudo certo, os
     * três cartões ficam invisíveis e a frente da tela é só a linha
     * discreta "🟢 Vigiando · versão X".
     */
    private fun atualizarEstados() {
        val acessOk = acessibilidadeLigada()
        val sobreOk = Settings.canDrawOverlays(this)
        val versao = Actualizacoes.versionNameInstalado(this)
        txtLinhaEstado.text =
            if (acessOk && sobreOk) "🟢 Vigiando · versão $versao"
            else "🔴 Parado · versão $versao"
        cartaoAcessibilidade.visibility = if (acessOk) View.GONE else View.VISIBLE
        cartaoSobreposicao.visibility = if (sobreOk) View.GONE else View.VISIBLE
        mostrarCartaoActualizacao()
        txtVersaoActual.text = "Você está na versão $versao."
        atualizarDiagnostico()
    }

    private fun mostrarCartaoActualizacao() {
        val info = infoNovaVersao
        if (info == null) {
            cartaoActualizacao.visibility = View.GONE
            return
        }
        txtActualizacao.text =
            "⬆ Há uma versão nova do Semáforo (${info.versionName})!\n${info.notas}"
        cartaoActualizacao.visibility = View.VISIBLE
    }

    /**
     * Se a versão instalada mudou desde a última abertura, confirma
     * uma vez: "✔ Atualizado para a versão X". Numa instalação nova
     * (sem dados de versões anteriores), não diz nada — não houve
     * actualização nenhuma.
     */
    private fun verificarMudancaDeVersao() {
        val instalada = Actualizacoes.versionCodeInstalado(this)
        if (instalada <= 0) return
        val prefs = getSharedPreferences(PREFS_ESTADO, MODE_PRIVATE)
        val vista = prefs.getInt(CHAVE_VERSAO_VISTA, 0)
        if (vista == instalada) return
        val tinhaDados = vista != 0 ||
            Historico.listar(this).isNotEmpty() ||
            Capturas.listar(this).isNotEmpty()
        if (tinhaDados) {
            txtAvisoActualizado.text =
                "✔ Atualizado para a versão ${Actualizacoes.versionNameInstalado(this)}"
            txtAvisoActualizado.visibility = View.VISIBLE
        }
        prefs.edit().putInt(CHAVE_VERSAO_VISTA, instalada).apply()
    }

    private fun atualizarDiagnostico() {
        val d = Diagnostico.resumo(this)
        if (d.janelasHoje == 0) {
            txtDiagnostico.text = if (d.ultimaJanelaMs > 0) {
                val formato = SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR"))
                "Hoje ainda não viu nenhuma tela da Uber/99. " +
                    "A última foi vista em ${formato.format(Date(d.ultimaJanelaMs))}."
            } else {
                "Hoje ainda não viu nenhuma tela da Uber/99."
            }
            return
        }
        val texto = StringBuilder(
            "Hoje: viu ${d.janelasHoje} telas da Uber/99 · leu ${d.lidasHoje} ofertas"
        )
        if (d.cartoesHoje > 0) {
            texto.append(" · ${d.cartoesHoje} cartões não reconhecidos (guardados para estudo)")
        }
        if (d.problemasHoje > 0) {
            texto.append(" · ${d.problemasHoje} leituras com problema (guardadas)")
        }
        texto.append(".")
        if (d.ultimaJanelaMs > 0) {
            val hora = SimpleDateFormat("HH:mm", Locale("pt", "BR"))
            texto.append(" Última tela vista às ${hora.format(Date(d.ultimaJanelaMs))}.")
        }
        txtDiagnostico.text = texto.toString()
    }

    private fun acessibilidadeLigada(): Boolean {
        val esperado = "$packageName/${SemaforoService::class.java.name}"
        val ativados = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return ativados.split(':').any { it.equals(esperado, ignoreCase = true) }
    }

    // ---------------- histórico e capturas ----------------

    private fun atualizarHistorico() {
        val (v, a, r) = Historico.resumoHoje(this)
        txtResumoHistorico.text =
            "Hoje: 🟢 $v verdes · 🟡 $a amarelas · 🔴 $r vermelhas (${v + a + r} ofertas lidas)"
        historicoContainer.removeAllViews()
        val registos = Historico.listar(this).take(60)
        if (registos.isEmpty()) {
            historicoContainer.addView(texto("Ainda não há ofertas lidas."))
            return
        }
        val hora = SimpleDateFormat("HH:mm", Locale("pt", "BR"))
        for (reg in registos) {
            val cor = when (reg.veredicto) {
                "VERDE" -> "🟢"; "AMARELO" -> "🟡"; else -> "🔴"
            }
            // uma oferta por entrada, em duas linhas curtas — os
            // valores nunca partem a meio da linha
            historicoContainer.addView(TextView(this).apply {
                textSize = 15f
                setPadding(0, dp(5), 0, dp(5))
                text = "$cor ${hora.format(Date(reg.instante))} · ${reg.app} · " +
                    "R$ ${fmt(reg.valor)}\n" +
                    "     ${fmt(reg.km)} km · ${reg.minutos} min · " +
                    "R$ ${fmt(reg.rsPorKm)}/km · lucro ≈ R$ ${fmt(reg.lucro)}"
            })
        }
    }

    private fun atualizarCapturas() {
        val problemas = Capturas.listarProblemas(this)
        if (problemas.isEmpty()) {
            txtCapturas.text = "Nenhuma captura para estudo guardada. 👍"
            return
        }
        val falhas = problemas.count { Capturas.tipoDe(it) == Capturas.TIPO_FALHA }
        val suspeitas = problemas.count { Capturas.tipoDe(it) == Capturas.TIPO_SUSPEITA }
        val cartoes = problemas.count { Capturas.tipoDe(it) == Capturas.TIPO_CARTAO }
        txtCapturas.text =
            "${problemas.size} captura(s) para estudo: $falhas com falha · " +
                "$suspeitas suspeitas · $cartoes cartões não reconhecidos. " +
                "A mais recente: ${problemas.first()}"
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
        startActivity(Intent.createChooser(intent, "Partilhar captura para estudo"))
    }

    // ---------------- peças de interface ----------------

    private fun titulo(t: String, tamanho: Float): TextView = TextView(this).apply {
        text = t
        textSize = tamanho
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(20), 0, dp(6))
    }

    private fun texto(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 15f
        setPadding(0, dp(2), 0, dp(6))
    }

    /** Cartão de acção: só entra no ecrã quando a condição o exige. */
    private fun cartao(corFundo: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(corFundo)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        visibility = View.GONE
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(8), 0, dp(8)) }
    }

    private fun textoCartao(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 16f
        setPadding(0, dp(2), 0, dp(6))
    }

    private fun rotulo(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 15f
        setPadding(0, dp(10), 0, 0)
    }

    private fun campoNumerico(): EditText = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        textSize = 20f
        minHeight = dp(56)
        setPadding(dp(10), 0, dp(10), 0)
        setSingleLine(true)
    }

    private fun caixa(t: String): CheckBox = CheckBox(this).apply {
        text = t
        textSize = 17f
        minHeight = dp(48)
    }

    private fun botao(t: String, acao: (View) -> Unit): Button = Button(this).apply {
        text = t
        textSize = 16f
        minHeight = dp(52)
        setOnClickListener(acao)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fmt(v: Double): String = String.format(Locale("pt", "BR"), "%.2f", v)

    private fun fmtInt(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else fmt(v)
}
