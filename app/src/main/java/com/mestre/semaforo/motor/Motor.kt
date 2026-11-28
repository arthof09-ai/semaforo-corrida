package com.mestre.semaforo.motor

/**
 * O cálculo e o veredicto. Kotlin puro, sem Android.
 *
 * Regra do veredicto (a mesma pedida pelo Mestre):
 *  - VERMELHO se R$/km < limite vermelho, OU R$/hora < limite vermelho,
 *    OU a nota foi encontrada e é menor que a nota mínima;
 *  - VERDE se R$/km ≥ limite verde E R$/hora ≥ limite verde
 *    (e a nota, se existir, não está abaixo da mínima);
 *  - AMARELO em todos os outros casos.
 */
object Motor {

    fun calcular(oferta: Oferta, limites: Limites, custoKm: Double): ResultadoAnalise {
        val rsPorKm = oferta.valor / oferta.kmTotal
        val rsPorHora = oferta.valor / (oferta.minutosTotal / 60.0)
        val rsPorMin = oferta.valor / oferta.minutosTotal
        val lucro = oferta.valor - custoKm * oferta.kmTotal

        val notaBaixa = oferta.nota != null && oferta.nota < limites.notaMinima
        val veredicto = when {
            rsPorKm < limites.kmVermelho ||
                rsPorHora < limites.horaVermelho ||
                notaBaixa -> Veredicto.VERMELHO

            rsPorKm >= limites.kmVerde &&
                rsPorHora >= limites.horaVerde -> Veredicto.VERDE

            else -> Veredicto.AMARELO
        }

        return ResultadoAnalise(
            oferta = oferta,
            rsPorKm = rsPorKm,
            rsPorHora = rsPorHora,
            rsPorMin = rsPorMin,
            lucro = lucro,
            veredicto = veredicto
        )
    }
}
