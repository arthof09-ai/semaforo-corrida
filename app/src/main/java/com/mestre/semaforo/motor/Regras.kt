package com.mestre.semaforo.motor

/**
 * Regras de leitura do cartão de oferta (v2).
 *
 * Na v1 estas expressões viviam enterradas no código: cada correcção
 * obrigava a um APK novo. Agora vivem NESTE objeto — e o app pode
 * substituí-las pelas que vêm do ficheiro `regras.json` publicado no
 * repositório do projeto (descarregado ao abrir, no máximo 1×/dia).
 * Se a descarga falhar, valem as regras embutidas ([OMISSAO]).
 *
 * Os campos têm exatamente os mesmos nomes no `regras.json`.
 */
data class Regras(
    /** Valor em dinheiro: "R$ 24,00", "R$ 1.234,56". Grupo 1 = o número. */
    val regexValor: String = """R\$\s*(\d{1,3}(?:\.\d{3})*,\d{2}|\d+,\d{2}|\d+)""",
    /** Distância em km: "9,0 km", "19.18 km". Grupo 1 = o número. */
    val regexKm: String = """(\d+(?:[.,]\d+)?)\s*km""",
    /** Distância em metros: "850 m" (o (?!...) evita o "m" de "min"). */
    val regexMetros: String = """(\d+(?:[.,]\d+)?)\s*m(?![a-zA-Z])""",
    /** Tempo em minutos: "22 min". Grupo 1 = os minutos. */
    val regexMin: String = """(\d+)\s*min""",
    /** Tempo composto em horas: "1 h 5 min" → grupo 1 = horas, grupo 2 = minutos (opcional). */
    val regexHoraMin: String = """(\d+)\s*h(?:\s*(\d+)\s*min)?""",
    /** Nota do passageiro: decimal 4,x–5,0. */
    val regexNota: String = """([45])[.,](\d{1,2})""",
    /** Paradas: "1 parada", "2 paradas". Grupo 1 = o número. */
    val regexParadas: String = """(\d+)\s*paradas?""",
    /**
     * Marcadores de OFERTA: um ecrã só é tratado como cartão de oferta
     * se algum texto contiver um destes (sem distinguir maiúsculas).
     * Ecrãs pós-aceite ("a caminho", navegação) não os têm.
     */
    val marcadoresOferta: List<String> =
        listOf("Aceitar", "Rejeitar", "Recusar", "Accept", "Decline"),
    /**
     * Frases que ANULAM o marcador no mesmo texto (v5): ecrãs de
     * definições contêm palavras de marcador sem serem ofertas — o
     * caso real de 28/11/2026 foi o ecrã de Preferências da Uber, com
     * "Aceitar dinheiro" (aceitar pagamento em dinheiro), que o leitor
     * tratou como cartão e guardou como "falha". Um texto que contenha
     * uma destas frases não conta para o marcador; os OUTROS textos do
     * mesmo ecrã continuam a contar normalmente.
     */
    val frasesSemOferta: List<String> =
        listOf("aceitar dinheiro"),
    /**
     * Palavras que marcam o trecho da BUSCA (a ida até ao passageiro)
     * num par km/min. Sem nenhuma palavra, com dois pares, o par menor
     * é tratado como busca.
     */
    val palavrasBusca: List<String> =
        listOf("de distância", "buscar", "até ao passageiro", "até o passageiro", "para buscar", "distância"),
    /**
     * Palavras de ecrãs PÓS-ACEITE / navegação (v4): se alguma aparecer,
     * o ecrã é uma viagem já aceite — nunca um "cartão por reconhecer",
     * mesmo que tenha R$, km e minutos plausíveis. Calibrado com a
     * captura real de 28/11/2026 ("Encontro com…", "Navegar",
     * "Iniciar Comfort", "A caminho…").
     */
    val palavrasNavegacao: List<String> =
        listOf(
            "a caminho", "encontro com", "navegar", "iniciar",
            "cheguei", "chegaste", "a bordo",
            "terminar viagem", "finalizar viagem"
        ),
    /** O cartão vive daqui para baixo (fração da altura do ecrã). */
    val fracaoRegiaoCartao: Double = 0.45,
    /** Valores acima desta fração são "topo/estado" (ganhos do dia, saldo) e ficam excluídos. */
    val fracaoTopoExcluida: Double = 0.30,
    /** Travão de sanidade: R$/km acima disto = leitura suspeita, sem veredicto. */
    val rsKmMax: Double = 15.0,
    /** Travão de sanidade: R$/hora acima disto = leitura suspeita, sem veredicto. */
    val rsHoraMax: Double = 250.0,
    /** Travão de sanidade: valor da corrida acima disto = leitura suspeita. */
    val valorMax: Double = 1000.0,
    /** Uma "viagem" com menos minutos que isto é quase de certeza a busca mal lida. */
    val minMinutosViagem: Int = 3,
    /** Janela de deduplicação: a mesma oferta dentro disto é UMA só entrada/pop-up. */
    val janelaDedupeSeg: Int = 120
) {
    companion object {
        /** As regras embutidas no app — o recuo quando a descarga falha. */
        val OMISSAO: Regras = Regras()
    }
}
