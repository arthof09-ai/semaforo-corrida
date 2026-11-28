package com.mestre.semaforo

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import com.mestre.semaforo.dados.Capturas
import com.mestre.semaforo.dados.Definicoes
import com.mestre.semaforo.dados.Diagnostico
import com.mestre.semaforo.dados.Historico
import com.mestre.semaforo.dados.Registo
import com.mestre.semaforo.dados.RegrasRemotas
import com.mestre.semaforo.motor.DedupeOfertas
import com.mestre.semaforo.motor.EscolhaJanela
import com.mestre.semaforo.motor.NoEcra
import com.mestre.semaforo.motor.Padroes
import com.mestre.semaforo.motor.ResultadoAnalise
import com.mestre.semaforo.motor.ResultadoLeitura
import com.mestre.semaforo.motor.Veredicto
import java.util.Locale

/**
 * Serviço de acessibilidade do Semáforo de Corrida.
 *
 * REGRA DE FERRO — LEITURA PASSIVA APENAS:
 * este serviço SÓ LÊ os textos da tela e mostra um pop-up por cima.
 * NUNCA toca, NUNCA clica, NUNCA aceita nem recusa corridas.
 * Não há aqui dispatchGesture, performAction(ACTION_CLICK) nem qualquer
 * automação. Quem aceita ou recusa é sempre o motorista.
 *
 * V2: a leitura usa a POSIÇÃO dos textos (o valor é o do cartão, não o
 * primeiro R$ da árvore), só trata como oferta ecrãs com marcador,
 * separa a busca da viagem, tem travão de sanidade (absurdo = captura
 * silenciosa, nunca um verde errado), guarda os textos crus de TODAS
 * as ofertas e deduplica (a mesma oferta = um pop-up e uma entrada).
 *
 * V3: a leitura varre TODAS as janelas visíveis, não só a da frente.
 * As ofertas aparecem muitas vezes por cima de outro app aberto (a
 * janela é da Uber/99, mas não é a "janela activa") — com a leitura
 * antiga, essas ofertas passavam invisíveis. A escolha da janela é do
 * motor puro ([EscolhaJanela]): manda a janela alvo com marcador de
 * oferta. A janela activa fica como recurso se a lista vier vazia.
 *
 * V4: autodiagnóstico ([Diagnostico]) — cada janela alvo analisada e
 * cada resultado ficam contados, para um dia sem leituras deixar de
 * ser um silêncio sem explicação. E um ecrã com cara de cartão mas
 * sem marcador conhecido já não é descartado: é guardado como
 * captura "cartao" para estudo (ver ResultadoLeitura.CartaoNaoReconhecido).
 *
 * V5: três correcções do diagnóstico de 28/11/2026 —
 *  1. a 99 mudou o pacote do app de motorista para `com.app99.driver`
 *     (a v1–v4 vigiavam os pacotes antigos e nunca viram uma janela
 *     da 99: zero leituras, zero capturas);
 *  2. o marcador ganhou higiene: "Aceitar dinheiro" nas definições
 *     da Uber já não passa por oferta (ver Regras.frasesSemOferta);
 *  3. a leitura analisa TODAS as janelas alvo e fica com o resultado
 *     mais informativo (ver EscolhaJanela.melhorIndice) — um cartão
 *     numa janela própria já não fica escondido atrás do mapa.
 */
class SemaforoService : AccessibilityService() {

    companion object {
        // V5: com.app99.driver é o pacote ACTUAL do app de motorista
        // da 99 (confirmado na página oficial da Play Store a
        // 28/11/2026); os dois antigos ficam por compatibilidade.
        val PACOTES_ALVO =
            setOf("com.ubercab.driver", "com.app99.driver", "com.taxis99.driver", "com.taxis99")
        private const val TEMPO_POPUP_MS = 12_000L
        private const val ESPERA_JUNTAR_MS = 300L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var popupView: LinearLayout? = null

    /** Deduplicação: assinatura da oferta → janela de repetição. */
    private val dedupe = DedupeOfertas(120)

    /** Assinaturas (por conteúdo) de telas já capturadas como falha/suspeita. */
    private val capturasGuardadas = mutableSetOf<Int>()

    private val removerPopup = Runnable { esconderPopup() }

    private val processarRunnable = Runnable { processarTela() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WindowManager::class.java)
        // ao ligar o serviço, tenta já refrescar as regras remotas
        RegrasRemotas.actualizarSePreciso(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pacote = event.packageName?.toString() ?: return
        if (pacote !in PACOTES_ALVO) {
            // o motorista saiu das apps de corrida: o pop-up sai também
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                esconderPopup()
            }
            return
        }
        // junta os eventos em rajada e processa uma vez, com a tela estável
        handler.removeCallbacks(processarRunnable)
        handler.postDelayed(processarRunnable, ESPERA_JUNTAR_MS)
    }

    override fun onInterrupt() {
        esconderPopup()
    }

    override fun onDestroy() {
        esconderPopup()
        super.onDestroy()
    }

    // ---------------- leitura da tela ----------------

    private fun processarTela() {
        val regras = RegrasRemotas.regrasActuais(this)

        // V3: varrer todas as janelas — a oferta pode estar numa
        // janela da Uber/99 por cima de outro app, sem ser a janela
        // activa (ver EscolhaJanela).
        val janelas = recolherJanelas()
        if (janelas.isEmpty()) return
        // V4: o serviço viu janelas da Uber/99 — fica registado no
        // autodiagnóstico (é a prova de vida do serviço). Conta UMA
        // vez por varredura, como na v4, mesmo analisando várias.
        Diagnostico.registarJanela(this)
        if (dedupe.janelaSeg != regras.janelaDedupeSeg) {
            dedupe.janelaSeg = regras.janelaDedupeSeg
        }

        // V5: analisar TODAS as janelas alvo (cada uma com os limites
        // da sua app) e ficar com o resultado mais informativo — um
        // cartão numa janela própria da 99 já não fica escondido
        // atrás da janela do mapa (ver EscolhaJanela.melhorIndice).
        val resultados = janelas.map { janela ->
            val perfilJanela =
                if (janela.pacote.startsWith("com.ubercab")) Definicoes.APP_UBER
                else Definicoes.APP_99
            Padroes.analisarEcra(
                nos = janela.nos,
                alturaEcra = janela.alturaEcra,
                regras = regras,
                limites = Definicoes.limites(this, perfilJanela),
                contarBusca = Definicoes.contarBusca(this),
                custoKm = Definicoes.custoKm(this)
            )
        }
        val idx = EscolhaJanela.melhorIndice(resultados) ?: return
        val escolhida = janelas[idx]
        val pacote = escolhida.pacote
        val nos = escolhida.nos

        val appNome = if (pacote.startsWith("com.ubercab")) "Uber" else "99"

        when (val res = resultados[idx]) {
            is ResultadoLeitura.SemOferta -> {
                // não é cartão de oferta (pós-aceite, navegação, menus):
                // não gera leitura nem histórico; o pop-up sai se estava
                if (popupView != null) esconderPopup()
            }

            is ResultadoLeitura.CartaoNaoReconhecido -> {
                // V4: cara de cartão, mas nenhum marcador conhecido —
                // guarda-se para estudo e conta-se no autodiagnóstico.
                // Sem pop-up e sem histórico: ainda não é uma leitura.
                if (guardarCapturaProblema(pacote, nos, Capturas.TIPO_CARTAO)) {
                    Diagnostico.registarCartao(this)
                }
            }

            is ResultadoLeitura.Ilegivel -> {
                if (guardarCapturaProblema(pacote, nos, Capturas.TIPO_FALHA)) {
                    Diagnostico.registarProblema(this)
                }
            }

            is ResultadoLeitura.Suspeita -> {
                // travão de sanidade: silêncio, nunca um verde errado
                if (guardarCapturaProblema(pacote, nos, Capturas.TIPO_SUSPEITA)) {
                    Diagnostico.registarProblema(this)
                }
            }

            is ResultadoLeitura.Lida -> {
                val chave = "$appNome|${res.detalhe.assinatura}"
                val ehNova = dedupe.registar(chave, System.currentTimeMillis())
                if (!ehNova) return // mesma oferta: sem pop-up nem histórico novos

                // captura SEMPRE: os textos crus desta oferta ficam
                // guardados e associados à entrada do histórico
                val baseCrus = Capturas.guardar(this, pacote, nos, Capturas.TIPO_OK, null)

                mostrarPopup(res.analise)
                tocarSom(res.analise.veredicto)
                vibrar(res.analise.veredicto)
                Historico.adicionar(
                    this,
                    Registo(
                        instante = System.currentTimeMillis(),
                        app = appNome,
                        valor = res.analise.oferta.valor,
                        km = res.analise.oferta.kmTotal,
                        minutos = res.analise.oferta.minutosTotal,
                        nota = res.analise.oferta.nota,
                        rsPorKm = res.analise.rsPorKm,
                        rsPorHora = res.analise.rsPorHora,
                        lucro = res.analise.lucro,
                        veredicto = res.analise.veredicto.name,
                        paradas = res.analise.oferta.paradas,
                        ficheiroCrus = baseCrus
                    )
                )
                Diagnostico.registarLida(this)
            }
        }
    }

    /**
     * Recolhe as janelas visíveis como candidatas do motor: para cada
     * janela de um pacote alvo, o pacote + os textos com posição + a
     * altura do ecrã. (A configuração do serviço tem
     * flagRetrieveInteractiveWindows, que é o que permite ver as raízes
     * de todas as janelas, e não só a da frente.)
     *
     * Se a lista de janelas vier vazia ou indisponível, cai para a
     * janela activa — o comportamento da v2.
     */
    private fun recolherJanelas(): List<EscolhaJanela.Janela> {
        val resultado = mutableListOf<EscolhaJanela.Janela>()
        try {
            val lista = windows
            if (lista != null) {
                for (janela in lista) {
                    val raiz = try {
                        janela?.root
                    } catch (e: Exception) {
                        null
                    } ?: continue
                    val pacote = raiz.packageName?.toString() ?: ""
                    if (pacote !in PACOTES_ALVO) {
                        raiz.recycle()
                        continue
                    }
                    resultado.add(janelaDe(raiz, pacote))
                }
            }
        } catch (e: Exception) {
            resultado.clear()
        }
        if (resultado.isEmpty()) {
            val raiz = try {
                rootInActiveWindow
            } catch (e: Exception) {
                null
            }
            if (raiz != null) {
                val pacote = raiz.packageName?.toString() ?: ""
                if (pacote in PACOTES_ALVO) {
                    resultado.add(janelaDe(raiz, pacote))
                } else {
                    raiz.recycle()
                }
            }
        }
        return resultado
    }

    /** Converte a raiz de uma janela numa candidata do motor (e recicla a raiz). */
    private fun janelaDe(raiz: AccessibilityNodeInfo, pacote: String): EscolhaJanela.Janela {
        val limites = Rect()
        raiz.getBoundsInScreen(limites)
        val nos = mutableListOf<NoEcra>()
        coletarNos(raiz, nos)
        raiz.recycle()
        return EscolhaJanela.Janela(pacote, nos, limites.bottom)
    }

    /** Junta todos os textos (e descrições) da árvore, COM as posições no ecrã. */
    private fun coletarNos(no: AccessibilityNodeInfo?, saida: MutableList<NoEcra>) {
        if (no == null) return
        val r = Rect()
        try {
            no.getBoundsInScreen(r)
        } catch (e: Exception) {
            // sem posição: fica com zeros (a leitura degrada para a da v1)
        }
        no.text?.toString()?.takeIf { it.isNotBlank() }
            ?.let { saida.add(NoEcra(it, r.left, r.top, r.right, r.bottom)) }
        no.contentDescription?.toString()?.takeIf { it.isNotBlank() }
            ?.let { saida.add(NoEcra(it, r.left, r.top, r.right, r.bottom)) }
        for (i in 0 until no.childCount) {
            val filho = no.getChild(i)
            coletarNos(filho, saida)
            filho?.recycle()
        }
    }

    // ---------------- capturas de problema: print + textos ----------------

    /**
     * Guarda a captura (print + textos crus) de uma leitura com
     * problema — falhada, suspeita ou cartão não reconhecido — no
     * máximo uma vez por conteúdo de tela nesta sessão.
     * Devolve true se a captura foi mesmo iniciada agora (serve para
     * os contadores do autodiagnóstico não contarem repetições).
     */
    private fun guardarCapturaProblema(pacote: String, nos: List<NoEcra>, tipo: String): Boolean {
        val assinatura = tipo.hashCode() * 31 + nos.joinToString("|") { it.texto }.hashCode()
        if (!capturasGuardadas.add(assinatura)) return false // esta tela já foi guardada
        if (android.os.Build.VERSION.SDK_INT < 30) {
            Capturas.guardar(this, pacote, nos, tipo, null)
            return true
        }
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(resultado: ScreenshotResult) {
                        var bmp: Bitmap? = null
                        try {
                            val buffer = resultado.hardwareBuffer
                            val embrulhado = Bitmap.wrapHardwareBuffer(buffer, resultado.colorSpace)
                            if (embrulhado != null) {
                                bmp = embrulhado.copy(Bitmap.Config.ARGB_8888, false)
                                embrulhado.recycle()
                            }
                            buffer.close()
                        } catch (e: Exception) {
                            // fica só o .txt
                        }
                        Capturas.guardar(this@SemaforoService, pacote, nos, tipo, bmp)
                    }

                    override fun onFailure(errorCode: Int) {
                        Capturas.guardar(this@SemaforoService, pacote, nos, tipo, null)
                    }
                }
            )
        } catch (e: Exception) {
            Capturas.guardar(this, pacote, nos, tipo, null)
        }
        return true
    }

    // ---------------- pop-up ----------------

    private fun mostrarPopup(r: ResultadoAnalise) {
        esconderPopup()
        val wm = windowManager ?: return

        val (cor, titulo) = when (r.veredicto) {
            Veredicto.VERDE -> Color.rgb(24, 128, 56) to "🟢 PEGA"
            Veredicto.AMARELO -> Color.rgb(207, 142, 0) to "🟡 PENSA"
            Veredicto.VERMELHO -> Color.rgb(183, 28, 28) to "🔴 NÃO PEGA"
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cor)
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        layout.addView(TextView(this).apply {
            text = titulo
            textSize = 36f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        layout.addView(TextView(this).apply {
            text = "R$ ${fmt(r.rsPorKm)}/km · R$ ${fmt(r.rsPorHora)}/h · R$ ${fmt(r.rsPorMin)}/min"
            textSize = 21f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        val detalhe = StringBuilder("Valor R$ ${fmt(r.oferta.valor)} · Lucro ≈ R$ ${fmt(r.lucro)}")
        r.oferta.nota?.let { detalhe.append(" · Nota ${fmt(it)}") }
        if (r.oferta.paradas > 0) detalhe.append(" · ⚠ com parada(s)")
        layout.addView(TextView(this).apply {
            text = detalhe.toString()
            textSize = 17f
            setTextColor(Color.WHITE)
        })

        // 1ª tentativa: janela do próprio serviço de acessibilidade;
        // se o sistema recusar, tenta a janela de sobreposição normal.
        val tipos = listOf(
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        )
        for (tipo in tipos) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                tipo,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP
                y = dp(10)
            }
            try {
                wm.addView(layout, params)
                popupView = layout
                handler.removeCallbacks(removerPopup)
                handler.postDelayed(removerPopup, TEMPO_POPUP_MS)
                return
            } catch (e: Exception) {
                // tenta o próximo tipo de janela
            }
        }
    }

    private fun esconderPopup() {
        handler.removeCallbacks(removerPopup)
        val view = popupView ?: return
        popupView = null
        try {
            windowManager?.removeView(view)
        } catch (e: Exception) {
            // já tinha saído
        }
    }

    // ---------------- som e vibração por cor ----------------

    private fun tocarSom(veredicto: Veredicto) {
        if (!Definicoes.somLigado(this, veredicto)) return
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            when (veredicto) {
                Veredicto.VERDE -> tg.startTone(ToneGenerator.TONE_PROP_ACK, 220)
                Veredicto.AMARELO -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 220)
                Veredicto.VERMELHO -> tg.startTone(ToneGenerator.TONE_PROP_NACK, 500)
            }
            handler.postDelayed({ try { tg.release() } catch (e: Exception) {} }, 800)
        } catch (e: Exception) {
            // sem som desta vez
        }
    }

    private fun vibrar(veredicto: Veredicto) {
        if (!Definicoes.vibracaoLigada(this, veredicto)) return
        try {
            val vib = getSystemService(Vibrator::class.java) ?: return
            val padrao = when (veredicto) {
                Veredicto.VERDE -> longArrayOf(0, 70, 60, 70)          // dois toques curtos
                Veredicto.AMARELO -> longArrayOf(0, 170)               // um toque médio
                Veredicto.VERMELHO -> longArrayOf(0, 200, 80, 200, 80, 200) // três longos
            }
            vib.vibrate(VibrationEffect.createWaveform(padrao, -1))
        } catch (e: Exception) {
            // sem vibração desta vez
        }
    }

    // ---------------- utilidades ----------------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun fmt(v: Double): String = String.format(Locale("pt", "BR"), "%.2f", v)
}
