package com.mestre.semaforo.motor

/**
 * Modelos do motor do Semáforo de Corrida.
 *
 * Este pacote (motor/) NÃO depende de nada do Android: é Kotlin puro.
 * Foi feito assim de propósito — se o teste resultar, este motor vai ser
 * transplantado para o app Finanças na Estrada sem ter de ser reescrito.
 */

/** Veredicto mostrado no pop-up. */
enum class Veredicto { VERDE, AMARELO, VERMELHO }

/**
 * Limites que decidem a cor. Há um conjunto destes para a Uber e outro
 * para a 99 (perfis separados, guardados nas definições do app).
 */
data class Limites(
    /** R$/km a partir do qual pode ser verde. */
    val kmVerde: Double = 2.00,
    /** R$/km abaixo do qual é vermelho. */
    val kmVermelho: Double = 1.50,
    /** R$/hora a partir do qual pode ser verde. */
    val horaVerde: Double = 60.0,
    /** R$/hora abaixo do qual é vermelho. */
    val horaVermelho: Double = 40.0,
    /** Nota mínima do passageiro: abaixo disto nunca é verde. */
    val notaMinima: Double = 4.8
)

/** Uma oferta de corrida já lida e somada (busca + viagem, conforme a chave). */
data class Oferta(
    val valor: Double,
    val kmTotal: Double,
    val minutosTotal: Int,
    /** Nota do passageiro, ou null se o cartão não a mostrava. */
    val nota: Double?,
    /** Nº de paradas intermédias indicadas no cartão (0 = sem paradas). */
    val paradas: Int = 0
)

/** Resultado completo da análise de uma oferta. */
data class ResultadoAnalise(
    val oferta: Oferta,
    val rsPorKm: Double,
    val rsPorHora: Double,
    val rsPorMin: Double,
    /** Lucro estimado = valor − (custo por km × km total). */
    val lucro: Double,
    val veredicto: Veredicto
)

// ---------------------------------------------------------------------
// v2 — leitura com a posição dos textos no ecrã
// ---------------------------------------------------------------------

/**
 * Um texto lido da tela, COM a sua posição (limites em píxeis, tal como
 * o AccessibilityService os devolve). A posição é o que permite
 * distinguir o valor do cartão (em baixo) dos ganhos do dia (no topo) —
 * foi essa confusão que estragou a leitura da v1 na corrida de 28/11.
 */
data class NoEcra(
    val texto: String,
    val esquerda: Int = 0,
    val topo: Int = 0,
    val direita: Int = 0,
    val fundo: Int = 0
) {
    /** Altura do texto em píxeis (proxy do tamanho da letra). */
    val altura: Int get() = fundo - topo

    /** Centro vertical do texto, em píxeis a partir do topo do ecrã. */
    val centroY: Int get() = (topo + fundo) / 2
}

/** Detalhe de como a oferta foi lida: busca separada da viagem. */
data class DetalheLeitura(
    val kmBusca: Double,
    val minBusca: Int,
    val kmViagem: Double,
    val minViagem: Int,
    /**
     * Assinatura da oferta (valor + totais da VIAGEM — a busca, que
     * muda ao vivo, fica de fora). É a chave da deduplicação.
     */
    val assinatura: String
)

/**
 * Resultado da análise de um ecrã (v2):
 * - [SemOferta]: o ecrã não é um cartão de oferta (sem marcador) —
 *   ecrãs pós-aceite e de navegação caem aqui e não geram nada;
 * - [CartaoNaoReconhecido]: o ecrã TEM cara de cartão (valor + km +
 *   minutos plausíveis) mas nenhum marcador de oferta conhecido —
 *   guarda-se a captura para estudo (v4; antes era silêncio total);
 * - [Lida]: oferta lida e com veredicto;
 * - [Suspeita]: os números saíram implausíveis (travão de sanidade) —
 *   NÃO se mostra veredicto; guarda-se a captura para estudo;
 * - [Ilegivel]: é oferta mas falta peça (valor/km/tempo da viagem) —
 *   guarda-se a captura para estudo.
 */
sealed class ResultadoLeitura {
    object SemOferta : ResultadoLeitura()
    data class CartaoNaoReconhecido(val motivo: String) : ResultadoLeitura()
    data class Lida(val analise: ResultadoAnalise, val detalhe: DetalheLeitura) : ResultadoLeitura()
    data class Suspeita(val motivo: String, val analise: ResultadoAnalise?) : ResultadoLeitura()
    data class Ilegivel(val motivo: String) : ResultadoLeitura()
}
