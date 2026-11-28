package com.mestre.semaforo.motor

/**
 * Deduplicação de ofertas (v2). Kotlin puro, testável na JVM.
 *
 * Na v1, cada actualização ao vivo da distância da busca (0,38 → 0,40 →
 * 0,43 km…) criava uma "oferta" nova no histórico e repetia o pop-up:
 * 11 entradas para UMA corrida. Agora cada oferta tem uma assinatura
 * (valor + totais da VIAGEM; a busca fica de fora porque é ela que muda
 * ao vivo) e a mesma assinatura dentro da janela é UMA só.
 */
class DedupeOfertas(var janelaSeg: Int) {

    /** assinatura → último instante (ms) em que foi vista. */
    private val vistos = mutableMapOf<String, Long>()

    /**
     * Regista uma leitura com esta assinatura.
     * @return true se é oferta NOVA (mostrar pop-up e guardar no
     *         histórico); false se é repetição dentro da janela.
     * O instante fica sempre actualizado: enquanto a oferta estiver no
     * ecrã, a janela não expira.
     */
    @Synchronized
    fun registar(assinatura: String, agoraMs: Long): Boolean {
        val anterior = vistos[assinatura]
        vistos[assinatura] = agoraMs
        if (vistos.size > 200) {
            val limite = agoraMs - janelaSeg * 1000L * 4
            vistos.entries.removeIf { it.value < limite }
        }
        return anterior == null || agoraMs - anterior > janelaSeg * 1000L
    }

    /** Esquece uma assinatura (ex.: a oferta saiu do ecrã). */
    @Synchronized
    fun esquecer(assinatura: String) {
        vistos.remove(assinatura)
    }

    /** Esquece tudo. */
    @Synchronized
    fun limpar() {
        vistos.clear()
    }
}
