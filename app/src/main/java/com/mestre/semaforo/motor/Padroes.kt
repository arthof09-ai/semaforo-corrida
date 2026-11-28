package com.mestre.semaforo.motor

/**
 * Leitura dos cartões de oferta (Uber Driver e 99 Motorista).
 *
 * V2 — o que mudou e porquê (corrida real de 28/11/2026, em que a v1
 * leu R$ 93,66 / 0,5 km / 1 min numa corrida de R$ 43,20 / 19,18 km /
 * 36 min):
 *
 *  1. DETECÇÃO: um ecrã só é oferta se tiver um MARCADOR de oferta
 *     (ex.: "Aceitar"). Ecrãs pós-aceite e de navegação não geram nada.
 *  2. POSIÇÃO: os textos chegam COM os seus limites no ecrã ([NoEcra]).
 *     O valor é escolhido na região do cartão (metade inferior) e o
 *     mais próximo do conjunto km/min — os ganhos do dia, no topo,
 *     ficam de fora. Na v1 apanhava-se o primeiro R$ da árvore.
 *  3. SEGMENTOS: busca e viagem são separados. A busca é o par km/min
 *     marcado com palavras como "de distância"/"buscar" (ou o par
 *     menor, havendo dois pares); o total soma busca+viagem só com a
 *     chave "contar a busca" ligada. Se só houver o trecho da busca,
 *     a leitura é ILEGÍVEL — não se inventa uma viagem.
 *  4. TRAVÃO DE SANIDADE: R$/km ou R$/hora absurdos (ou uma "viagem"
 *     de 1–2 min) NÃO produzem veredicto: a leitura é SUSPEITA e a
 *     captura é guardada para estudo. Um verde errado é pior que o
 *     silêncio.
 *  5. FORMATOS: decimais com ponto ("19.18 km") e tempos compostos
 *     ("1 h 5 min" → 65; "36 min 28 segundos" → 36).
 *
 * As expressões e os limites vivem em [Regras] — substituíveis pelo
 * `regras.json` remoto sem APK novo. Kotlin puro, sem Android: corre
 * também nos testes JVM.
 */
object Padroes {

    // ---------------- números ----------------

    /**
     * Converte um número em texto para Double, aceitando formato pt-BR
     * ("1.234,56", "9,0") e formato com ponto decimal ("9.0", "19.18").
     * "1.200" (ponto + 3 dígitos, sem vírgula) é lido como milhar.
     */
    fun parseNumero(s: String): Double {
        val t = s.trim()
        return when {
            t.contains(",") -> t.replace(".", "").replace(",", ".").toDouble()
            t.count { it == '.' } == 1 && t.substringAfter(".").length == 3 ->
                t.replace(".", "").toDouble()
            else -> t.toDouble()
        }
    }

    private fun fmt2(v: Double): String =
        String.format(java.util.Locale.US, "%.2f", v)

    // ---------------- expressões (vêm das Regras) ----------------

    private val cacheRegex = mutableMapOf<String, Regex>()

    private fun regex(padrao: String): Regex =
        cacheRegex.getOrPut(padrao) { Regex(padrao, RegexOption.IGNORE_CASE) }

    // ---------------- tokens km/min ----------------

    private enum class TipoToken { KM, MIN }

    private data class Token(
        val tipo: TipoToken,
        val km: Double,
        val minutos: Int,
        val no: NoEcra,
        val pos: Int
    )

    private data class Segmento(
        val km: Double,
        val minutos: Int,
        val buscaMarcada: Boolean,
        val centroY: Int
    )

    /** Todos os tokens km/min de um nó, por ordem de aparecimento no texto. */
    private fun tokensDoNo(no: NoEcra, regras: Regras): List<Token> {
        val texto = no.texto
        val achados = mutableListOf<Pair<Int, Token>>()

        // tempos compostos "1 h 5 min" primeiro — e os seus intervalos
        // ficam marcados para o regex de minutos não os repetir
        val intervalosHora = mutableListOf<IntRange>()
        for (m in regex(regras.regexHoraMin).findAll(texto)) {
            val horas = m.groupValues[1].toIntOrNull() ?: continue
            val mins = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
            intervalosHora.add(m.range)
            achados.add(m.range.first to Token(TipoToken.MIN, 0.0, horas * 60 + mins, no, m.range.first))
        }
        for (m in regex(regras.regexMin).findAll(texto)) {
            if (intervalosHora.any { m.range.first in it || m.range.last in it }) continue
            val mins = m.groupValues[1].toIntOrNull() ?: continue
            achados.add(m.range.first to Token(TipoToken.MIN, 0.0, mins, no, m.range.first))
        }

        // distâncias em km…
        val intervalosKm = mutableListOf<IntRange>()
        for (m in regex(regras.regexKm).findAll(texto)) {
            intervalosKm.add(m.range)
            achados.add(m.range.first to Token(TipoToken.KM, parseNumero(m.groupValues[1]), 0, no, m.range.first))
        }
        // …e em metros (sem repetir o "m" de um "km" já apanhado)
        for (m in regex(regras.regexMetros).findAll(texto)) {
            val dentroDeKm = intervalosKm.any { m.range.first in (it.first - 1)..it.last }
            if (dentroDeKm) continue
            achados.add(m.range.first to Token(TipoToken.KM, parseNumero(m.groupValues[1]) / 1000.0, 0, no, m.range.first))
        }

        return achados.sortedBy { it.first }.map { it.second }
    }

    private fun todosTokens(nos: List<NoEcra>, regras: Regras): List<Token> =
        nos.flatMap { tokensDoNo(it, regras) }

    /**
     * Junta os tokens em segmentos (pares km+min), emparelhando o i-ésimo
     * km com o i-ésimo minuto na ordem de leitura — funciona tanto para
     * "2 min · 0,5 km" no mesmo texto como para textos separados.
     * Um segmento fica marcado como busca se o texto de origem (do km ou
     * do minuto) contiver uma palavra de busca das regras.
     */
    private fun extrairSegmentos(nos: List<NoEcra>, regras: Regras): List<Segmento> {
        val tokens = todosTokens(nos, regras)
        val kms = tokens.filter { it.tipo == TipoToken.KM }
        val mins = tokens.filter { it.tipo == TipoToken.MIN }
        val n = minOf(kms.size, mins.size)
        val segmentos = mutableListOf<Segmento>()
        for (i in 0 until n) {
            val marcada = ehBusca(kms[i].no.texto, regras) || ehBusca(mins[i].no.texto, regras)
            segmentos.add(
                Segmento(
                    km = kms[i].km,
                    minutos = mins[i].minutos,
                    buscaMarcada = marcada,
                    centroY = (kms[i].no.centroY + mins[i].no.centroY) / 2
                )
            )
        }
        return segmentos
    }

    private fun ehBusca(texto: String, regras: Regras): Boolean =
        regras.palavrasBusca.any { texto.contains(it, ignoreCase = true) }

    /** Centro vertical do conjunto km/min (para escolher o valor vizinho). */
    private fun centroCluster(nos: List<NoEcra>, regras: Regras, alturaEcra: Int): Int? {
        val tokens = todosTokens(nos, regras)
        if (tokens.isEmpty()) return null
        val naRegiao = if (alturaEcra > 0) {
            tokens.filter { it.no.centroY >= alturaEcra * regras.fracaoRegiaoCartao }
        } else {
            emptyList()
        }
        val usar = naRegiao.ifEmpty { tokens }
        return usar.map { it.no.centroY }.average().toInt()
    }

    // ---------------- valor ----------------

    private data class CandidatoValor(val valor: Double, val no: NoEcra)

    private fun candidatosValor(nos: List<NoEcra>, regras: Regras): List<CandidatoValor> {
        val resultado = mutableListOf<CandidatoValor>()
        for (no in nos) {
            for (m in regex(regras.regexValor).findAll(no.texto)) {
                resultado.add(CandidatoValor(parseNumero(m.groupValues[1]), no))
            }
        }
        return resultado
    }

    /**
     * Escolhe O valor da oferta entre todos os R$ do ecrã:
     *  - com posição (alturaEcra > 0): só entram valores na região do
     *    cartão (metade inferior); se não houver nenhum, aceitam-se os
     *    que estiverem abaixo da faixa de topo/estado (ganhos, saldo).
     *    Dentro do conjunto, ganha o mais próximo do conjunto km/min;
     *    em empate, o de texto mais alto (letra maior);
     *  - sem posição (testes/legado): o primeiro, como na v1.
     */
    private fun escolherValor(
        nos: List<NoEcra>,
        regras: Regras,
        alturaEcra: Int,
        centroClusterY: Int?
    ): Double? {
        val candidatos = candidatosValor(nos, regras)
        if (candidatos.isEmpty()) return null
        if (alturaEcra <= 0) return candidatos.first().valor

        val naRegiao = candidatos.filter { it.no.centroY >= alturaEcra * regras.fracaoRegiaoCartao }
        val pool = naRegiao.ifEmpty {
            candidatos.filter { it.no.centroY >= alturaEcra * regras.fracaoTopoExcluida }
        }
        if (pool.isEmpty()) return null
        if (centroClusterY == null) return pool.maxByOrNull { it.no.altura }?.valor
        return pool.sortedWith(
            compareBy<CandidatoValor> { kotlin.math.abs(it.no.centroY - centroClusterY) }
                .thenByDescending { it.no.altura }
        ).first().valor
    }

    // ---------------- marcador de oferta ----------------

    /**
     * O ecrã tem um marcador de oferta? (sem marcador = não é cartão)
     * V5: um texto com uma frase de [Regras.frasesSemOferta] (ex.:
     * "Aceitar dinheiro", nas definições) NÃO conta — a frase anula o
     * marcador nesse texto, sem afectar os outros textos do ecrã.
     */
    fun temMarcador(nos: List<NoEcra>, regras: Regras): Boolean =
        nos.any { no ->
            !regras.frasesSemOferta.any { no.texto.contains(it, ignoreCase = true) } &&
                regras.marcadoresOferta.any { no.texto.contains(it, ignoreCase = true) }
        }

    // ---------------- cartão não reconhecido (v4) ----------------

    /**
     * O ecrã tem CARA de cartão de oferta mas nenhum marcador conhecido?
     *
     * É o instrumento que fecha o ponto cego da v2/v3: se a Uber/99
     * mudar as palavras do cartão, o leitor sem marcador descartava-o
     * em silêncio — sem deixar rasto nenhum para estudo. Agora esse
     * ecrã é devolvido como [ResultadoLeitura.CartaoNaoReconhecido] e
     * o serviço guarda os textos crus dele.
     *
     * Critérios (calibrados com as capturas reais de 28/11/2026):
     *  - palavras de navegação ([Regras.palavrasNavegacao]) → NÃO é
     *    cartão: é a viagem já aceite ("Encontro com…", "Navegar",
     *    "Iniciar Comfort", "A caminho…");
     *  - o maior segmento (a "viagem") tem de ser plausível: km e
     *    minutos ambos > 0, e km ≥ 1 OU minutos ≥ 5. A navegação para
     *    a busca ("0,5 km · 1 min", "0 km · 0 min") fica de fora — e
     *    com ela o ecrã inicial com os ganhos do dia, que foi o erro
     *    da v1;
     *  - tem de haver um valor R$ plausível (0 < valor ≤ valorMax)
     *    fora da faixa de topo/estado (os ganhos e o saldo moram lá).
     *
     * Limite conhecido e aceite: uma corrida muito curta (< 1 km E
     * < 5 min) sem marcador não é assinalada. O caminho normal, com
     * marcador, continua a lê-la na mesma.
     */
    private fun pareceCartaoPorReconhecer(
        nos: List<NoEcra>,
        alturaEcra: Int,
        regras: Regras
    ): Boolean {
        val textos = nos.map { it.texto }
        if (regras.palavrasNavegacao.any { palavra ->
                textos.any { it.contains(palavra, ignoreCase = true) }
            }
        ) {
            return false
        }

        val segmentos = extrairSegmentos(nos, regras)
        if (segmentos.isEmpty()) return false
        val viagem = segmentos.maxWithOrNull(
            compareBy<Segmento>({ it.km }, { it.minutos })
        )!!
        if (viagem.km <= 0.0 || viagem.minutos <= 0) return false
        if (viagem.km < 1.0 && viagem.minutos < 5) return false

        return candidatosValor(nos, regras).any { c ->
            c.valor > 0.0 && c.valor <= regras.valorMax &&
                (alturaEcra <= 0 ||
                    c.no.centroY >= alturaEcra * regras.fracaoTopoExcluida)
        }
    }

    // ---------------- nota e paradas ----------------

    /**
     * Nota do passageiro: primeiro decimal entre 4,50 e 5,00 que NÃO seja
     * distância ("4,9 km") nem tempo, nem parte de um número maior.
     */
    fun extrairNota(textos: List<String>, regras: Regras = Regras.OMISSAO): Double? {
        for (texto in textos) {
            for (m in regex(regras.regexNota).findAll(texto)) {
                val antes = if (m.range.first > 0) texto[m.range.first - 1] else ' '
                if (antes.isDigit() || antes == '.' || antes == ',') continue
                val depois = texto.substring(m.range.last + 1).trimStart()
                if (depois.startsWith("km", true) || depois.startsWith("min", true)) continue
                val valor = parseNumero(m.value)
                if (valor in 4.50..5.00) return valor
            }
        }
        return null
    }

    /** Nº de paradas intermédias indicadas no cartão (0 = nenhuma). */
    fun extrairParadas(textos: List<String>, regras: Regras = Regras.OMISSAO): Int {
        for (texto in textos) {
            val m = regex(regras.regexParadas).find(texto)
            if (m != null) return m.groupValues[1].toIntOrNull() ?: 0
        }
        val junto = textos.joinToString(" ")
        if (junto.contains("parada", ignoreCase = true)) return 1
        return 0
    }

    // ---------------- análise v2 (com posição, marcador e travão) ----------------

    /**
     * Análise completa de um ecrã. Devolve [ResultadoLeitura]:
     * SemOferta / CartaoNaoReconhecido / Lida / Suspeita / Ilegivel —
     * ver [ResultadoLeitura].
     */
    fun analisarEcra(
        nos: List<NoEcra>,
        alturaEcra: Int,
        regras: Regras,
        limites: Limites,
        contarBusca: Boolean,
        custoKm: Double
    ): ResultadoLeitura {
        if (!temMarcador(nos, regras)) {
            // V4: sem marcador, mas com cara de cartão? Então guarda-se
            // para estudo em vez de silêncio total — é o instrumento que
            // mostra as palavras reais do cartão quando elas mudam.
            return if (pareceCartaoPorReconhecer(nos, alturaEcra, regras)) {
                ResultadoLeitura.CartaoNaoReconhecido(
                    "tem valor, distância e tempo de cartão, " +
                        "mas nenhum marcador de oferta conhecido"
                )
            } else {
                ResultadoLeitura.SemOferta
            }
        }

        val segmentos = extrairSegmentos(nos, regras)
        if (segmentos.isEmpty()) {
            return ResultadoLeitura.Ilegivel("cartão sem par km/tempo legível")
        }

        // separar busca de viagem
        val idxViagem = segmentos.indices.maxWithOrNull(
            compareBy<Int>({ segmentos[it].km }, { segmentos[it].minutos })
        )!!
        val viagem = segmentos[idxViagem]
        var busca: Segmento? = null
        if (segmentos.size > 1) {
            busca = segmentos.indices
                .filter { it != idxViagem && segmentos[it].buscaMarcada }
                .map { segmentos[it] }
                .firstOrNull()
                ?: segmentos.indices
                    .filter { it != idxViagem }
                    .minWithOrNull(compareBy<Int>({ segmentos[it].km }, { segmentos[it].minutos }))
                    ?.let { segmentos[it] }
        } else if (viagem.buscaMarcada) {
            // só há UM segmento e ele é a busca: a viagem não foi lida.
            // Na v1 era aqui que nascia o "R$ 249/km". Agora: ilegível.
            return ResultadoLeitura.Ilegivel("só foi lido o trecho da busca (a viagem não entrou)")
        }

        val clusterY = centroCluster(nos, regras, alturaEcra)
        val valor = escolherValor(nos, regras, alturaEcra, clusterY)
            ?: return ResultadoLeitura.Ilegivel("nenhum valor R$ na região do cartão")

        val kmTotal = viagem.km + if (contarBusca) (busca?.km ?: 0.0) else 0.0
        val minTotal = viagem.minutos + if (contarBusca) (busca?.minutos ?: 0) else 0
        if (kmTotal <= 0.0 || minTotal <= 0) {
            return ResultadoLeitura.Ilegivel("totais vazios depois de somar os segmentos")
        }

        val textos = nos.map { it.texto }
        val oferta = Oferta(
            valor = valor,
            kmTotal = kmTotal,
            minutosTotal = minTotal,
            nota = extrairNota(textos, regras),
            paradas = extrairParadas(textos, regras)
        )

        // ---- travão de sanidade: absurdo não vira veredicto ----
        if (valor > regras.valorMax) {
            return ResultadoLeitura.Suspeita("valor implausível (R$ ${fmt2(valor)})", null)
        }
        if (viagem.minutos < regras.minMinutosViagem) {
            return ResultadoLeitura.Suspeita(
                "tempo de viagem implausível (${viagem.minutos} min — cheira a busca mal lida)", null
            )
        }
        val analise = Motor.calcular(oferta, limites, custoKm)
        if (analise.rsPorKm > regras.rsKmMax || analise.rsPorHora > regras.rsHoraMax) {
            return ResultadoLeitura.Suspeita(
                "R$/km ${fmt2(analise.rsPorKm)} e/ou R$/hora ${fmt2(analise.rsPorHora)} acima do travão",
                analise
            )
        }

        return ResultadoLeitura.Lida(
            analise = analise,
            detalhe = DetalheLeitura(
                kmBusca = busca?.km ?: 0.0,
                minBusca = busca?.minutos ?: 0,
                kmViagem = viagem.km,
                minViagem = viagem.minutos,
                assinatura = "${fmt2(valor)}|${fmt2(viagem.km)}|${viagem.minutos}"
            )
        )
    }

    // ---------------- API da v1 (textos simples, sem posição) ----------------
    // Mantida para os testes antigos e para leituras sem posição.
    // Não exige marcador nem aplica o travão: é o analisador "cru".

    /** A tela parece uma oferta? (tem dinheiro e distância ou tempo) */
    fun pareceOferta(textos: List<String>): Boolean {
        val junto = textos.joinToString(" ")
        if (!junto.contains("R$")) return false
        val regras = Regras.OMISSAO
        return regex(regras.regexKm).containsMatchIn(junto) ||
            regex(regras.regexMin).containsMatchIn(junto) ||
            regex(regras.regexHoraMin).containsMatchIn(junto)
    }

    /** Primeiro valor em R$ encontrado nos textos, ou null. */
    fun extrairValor(textos: List<String>): Double? {
        val nos = textos.map { NoEcra(it) }
        return candidatosValor(nos, Regras.OMISSAO).firstOrNull()?.valor
    }

    /** Todas as distâncias (km) encontradas, na ordem em que aparecem. */
    fun extrairDistanciasKm(textos: List<String>): List<Double> {
        val nos = textos.map { NoEcra(it) }
        return todosTokens(nos, Regras.OMISSAO)
            .filter { it.tipo == TipoToken.KM }
            .map { it.km }
    }

    /** Todos os tempos (minutos) encontrados, na ordem em que aparecem. */
    fun extrairTemposMin(textos: List<String>): List<Int> {
        val nos = textos.map { NoEcra(it) }
        return todosTokens(nos, Regras.OMISSAO)
            .filter { it.tipo == TipoToken.MIN }
            .map { it.minutos }
    }

    /**
     * Análise "crua" da v1: devolve o resultado com veredicto, ou null
     * quando falta valor, distância ou tempo. A app usa [analisarEcra];
     * esta fica para os testes e para o transplante do motor.
     */
    fun analisar(
        textos: List<String>,
        limites: Limites,
        contarBusca: Boolean,
        custoKm: Double
    ): ResultadoAnalise? {
        val nos = textos.map { NoEcra(it) }
        val segmentos = extrairSegmentos(nos, Regras.OMISSAO)
        if (segmentos.isEmpty()) return null

        val idxViagem = segmentos.indices.maxWithOrNull(
            compareBy<Int>({ segmentos[it].km }, { segmentos[it].minutos })
        )!!
        val viagem = segmentos[idxViagem]
        var busca: Segmento? = null
        if (segmentos.size > 1) {
            busca = segmentos.indices
                .filter { it != idxViagem && segmentos[it].buscaMarcada }
                .map { segmentos[it] }
                .firstOrNull()
                ?: segmentos.indices
                    .filter { it != idxViagem }
                    .minWithOrNull(compareBy<Int>({ segmentos[it].km }, { segmentos[it].minutos }))
                    ?.let { segmentos[it] }
        } else if (viagem.buscaMarcada) {
            return null
        }

        val valor = extrairValor(textos) ?: return null
        val kmTotal = viagem.km + if (contarBusca) (busca?.km ?: 0.0) else 0.0
        val minTotal = viagem.minutos + if (contarBusca) (busca?.minutos ?: 0) else 0
        if (kmTotal <= 0.0 || minTotal <= 0) return null

        val oferta = Oferta(
            valor = valor,
            kmTotal = kmTotal,
            minutosTotal = minTotal,
            nota = extrairNota(textos),
            paradas = extrairParadas(textos)
        )
        return Motor.calcular(oferta, limites, custoKm)
    }
}
