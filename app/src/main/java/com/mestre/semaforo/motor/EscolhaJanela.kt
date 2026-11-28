package com.mestre.semaforo.motor

/**
 * Escolha da janela a analisar (V3).
 *
 * O PROBLEMA (apontado pelo Mestre, confirmado na leitura do código):
 * até à v2, a leitura usava só a "janela activa" (a da frente). Mas as
 * ofertas da Uber/99 aparecem muitas vezes POR CIMA de outro aplicativo
 * aberto (WhatsApp, Waze, o navegador): a oferta vive numa janela do
 * pacote da Uber/99, sem ser a janela da frente. Nesses casos a v1/v2
 * lia a janela errada (a do outro app), concluía "não é dos pacotes
 * alvo" e saía em silêncio — a oferta passava invisível.
 *
 * A CORRECÇÃO: o serviço varre TODAS as janelas visíveis e entrega-as
 * aqui como [Janela]s; a escolha é feita neste motor puro (sem Android),
 * para poder ser testada na JVM:
 *
 *  1. só contam janelas dos [pacotesAlvo] (Uber/99) — a janela da
 *     frente, se for de outro app, é ignorada;
 *  2. entre as janelas alvo, manda a que tiver MARCADOR de oferta;
 *     havendo várias com marcador, ganha a ÚLTIMA da lista (a mais por
 *     cima / mais recente na ordem devolvida pelo sistema);
 *  3. sem nenhuma com marcador, ganha a última janela alvo — a análise
 *     devolve SemOferta na mesma, mas assim um ecrã pós-aceite da
 *     Uber/99 continua a esconder o pop-up, como na v2;
 *  4. sem janelas alvo, null: nada a fazer.
 */
object EscolhaJanela {

    /** Uma janela do ecrã: pacote dono + textos com posição + altura. */
    data class Janela(
        val pacote: String,
        val nos: List<NoEcra>,
        val alturaEcra: Int
    )

    /** Escolhe a janela a analisar, ou null se nenhuma for dos pacotes alvo. */
    fun escolher(
        janelas: List<Janela>,
        pacotesAlvo: Set<String>,
        regras: Regras
    ): Janela? {
        val alvo = janelas.filter { it.pacote in pacotesAlvo }
        if (alvo.isEmpty()) return null
        return alvo.lastOrNull { Padroes.temMarcador(it.nos, regras) } ?: alvo.last()
    }
}
