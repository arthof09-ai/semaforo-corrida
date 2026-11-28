package com.mestre.semaforo.motor

import java.util.Locale
import kotlin.system.exitProcess

/**
 * Testes do motor (Padroes + Motor) com textos sintéticos de cartões.
 * Corre na JVM, sem Android:
 *   bash testar-motor.sh
 */
private var falhas = 0
private var total = 0

private fun fmt(v: Double): String = String.format(Locale("pt", "BR"), "%.2f", v)

private fun verificar(nome: String, condicao: Boolean, detalhe: String) {
    total++
    if (condicao) {
        println("PASSOU  $nome — $detalhe")
    } else {
        falhas++
        println("FALHOU  $nome — $detalhe")
    }
}

fun main() {
    val limites = Limites() // omissão: km 2,00/1,50 · hora 60/40 · nota 4,8

    // ---- Caso 1: VERDE (o exemplo da missão) ----
    val c1 = Padroes.analisar(
        listOf("R$ 24,00", "22 min", "9,0 km", "4,95"),
        limites, contarBusca = true, custoKm = 0.90
    )!!
    verificar(
        "caso 1 VERDE",
        c1.veredicto == Veredicto.VERDE && fmt(c1.rsPorKm) == "2,67" && fmt(c1.rsPorHora) == "65,45",
        "R$/km=${fmt(c1.rsPorKm)} R$/hora=${fmt(c1.rsPorHora)} veredicto=${c1.veredicto}"
    )

    // ---- Caso 5 (lucro) usa o mesmo cartão do caso 1 ----
    verificar(
        "caso 5 lucro",
        fmt(c1.lucro) == "15,90",
        "valor 24,00 − 0,90×9,0 km = lucro ${fmt(c1.lucro)} (esperado 15,90)"
    )

    // ---- Caso 2: VERMELHO ----
    val c2 = Padroes.analisar(
        listOf("R$ 12,00", "25 min", "11,0 km", "4,90"),
        limites, contarBusca = true, custoKm = 0.90
    )!!
    verificar(
        "caso 2 VERMELHO",
        c2.veredicto == Veredicto.VERMELHO,
        "R$/km=${fmt(c2.rsPorKm)} R$/hora=${fmt(c2.rsPorHora)} veredicto=${c2.veredicto}"
    )

    // ---- Caso 3: AMARELO ----
    val c3 = Padroes.analisar(
        listOf("R$ 18,00", "20 min", "9,5 km", "4,90"),
        limites, contarBusca = true, custoKm = 0.90
    )!!
    verificar(
        "caso 3 AMARELO",
        c3.veredicto == Veredicto.AMARELO,
        "R$/km=${fmt(c3.rsPorKm)} R$/hora=${fmt(c3.rsPorHora)} veredicto=${c3.veredicto}"
    )

    // ---- Caso 4: com busca, chave LIGADA (soma busca + viagem) ----
    val textosBusca = listOf("R$ 30,00", "3 min · 1,2 km", "18 min · 7,5 km", "4,90")
    val c4a = Padroes.analisar(textosBusca, limites, contarBusca = true, custoKm = 0.90)!!
    verificar(
        "caso 4 busca LIGADA",
        fmt(c4a.oferta.kmTotal) == "8,70" && c4a.oferta.minutosTotal == 21,
        "km=${fmt(c4a.oferta.kmTotal)} min=${c4a.oferta.minutosTotal} " +
            "R$/km=${fmt(c4a.rsPorKm)} R$/hora=${fmt(c4a.rsPorHora)} veredicto=${c4a.veredicto}"
    )

    // ---- Caso 4: com busca, chave DESLIGADA (só a viagem) ----
    val c4b = Padroes.analisar(textosBusca, limites, contarBusca = false, custoKm = 0.90)!!
    verificar(
        "caso 4 busca DESLIGADA",
        fmt(c4b.oferta.kmTotal) == "7,50" && c4b.oferta.minutosTotal == 18,
        "km=${fmt(c4b.oferta.kmTotal)} min=${c4b.oferta.minutosTotal} " +
            "R$/km=${fmt(c4b.rsPorKm)} R$/hora=${fmt(c4b.rsPorHora)} veredicto=${c4b.veredicto}"
    )

    // ---- Extra A: nota baixa impede o verde (e dá vermelho, pela regra) ----
    val cA = Padroes.analisar(
        listOf("R$ 30,00", "20 min", "10,0 km", "4,60"),
        limites, contarBusca = true, custoKm = 0.90
    )!!
    verificar(
        "extra A nota 4,60",
        cA.veredicto == Veredicto.VERMELHO && cA.oferta.nota == 4.60,
        "R$/km=${fmt(cA.rsPorKm)} nota=${cA.oferta.nota} veredicto=${cA.veredicto}"
    )

    // ---- Extra B: paradas detetadas ----
    val cB = Padroes.analisar(
        listOf("R$ 24,00", "22 min", "9,0 km", "4,95", "1 parada"),
        limites, contarBusca = true, custoKm = 0.90
    )!!
    verificar(
        "extra B paradas",
        cB.oferta.paradas == 1,
        "paradas=${cB.oferta.paradas} (esperado 1)"
    )

    // ---- Extra C: a nota não se confunde com distância ("4,9 km") ----
    val notaC = Padroes.extrairNota(listOf("4,9 km", "22 min"))
    verificar(
        "extra C nota≠km",
        notaC == null,
        "extrairNota([4,9 km]) = $notaC (esperado null)"
    )

    // ---- Extra D: tela que parece oferta mas não se lê → null (vai para falha) ----
    val cD = Padroes.analisar(
        listOf("R$ 24,00", "perto de ti"),
        limites, contarBusca = true, custoKm = 0.90
    )
    verificar(
        "extra D leitura impossível",
        cD == null && Padroes.pareceOferta(listOf("R$ 24,00", "5 min")),
        "analisar sem km/min = $cD (esperado null)"
    )

    // =================================================================
    // V2 — leitura com posição, marcador, segmentos, travão e dedupe
    // (o caso real de 28/11: leu R$ 93,66 / 0,5 km / 1 min numa corrida
    //  de R$ 43,20 / 19,18 km / 36 min)
    // =================================================================
    val regras = Regras.OMISSAO
    val alturaEcra = 2400

    fun no(texto: String, topo: Int, fundo: Int) = NoEcra(texto, 0, topo, 1080, fundo)

    // ---- Caso A: ganhos do dia no topo NÃO são o valor da oferta ----
    val nosA = listOf(
        no("R$ 93,66", 90, 150),                       // ganhos do dia (topo)
        no("R$ 43,20", 1750, 1850),                    // valor do cartão
        no("2 min · 0,5 km de distância", 1900, 1960), // busca
        no("36 min · 19,2 km", 2000, 2060),            // viagem
        no("Aceitar", 2150, 2250)                      // marcador de oferta
    )
    val aLig = Padroes.analisarEcra(nosA, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 A cartão real, busca LIGADA",
        aLig is ResultadoLeitura.Lida &&
            fmt(aLig.analise.oferta.valor) == "43,20" &&
            fmt(aLig.analise.oferta.kmTotal) == "19,70" &&
            aLig.analise.oferta.minutosTotal == 38 &&
            fmt(aLig.analise.rsPorKm) == "2,19",
        "resultado=$aLig"
    )
    val aDesl = Padroes.analisarEcra(nosA, alturaEcra, regras, limites, false, 0.90)
    verificar(
        "v2 A cartão real, busca DESLIGADA",
        aDesl is ResultadoLeitura.Lida &&
            fmt(aDesl.analise.oferta.kmTotal) == "19,20" &&
            aDesl.analise.oferta.minutosTotal == 36,
        "resultado=$aDesl"
    )

    // ---- Caso B: decimal com ponto ("19.18 km") ----
    val nosB = listOf(
        no("R$ 43,20", 1750, 1850),
        no("36 min", 1900, 1960),
        no("19.18 km", 2000, 2060),
        no("Aceitar", 2150, 2250)
    )
    val b = Padroes.analisarEcra(nosB, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 B km com ponto",
        b is ResultadoLeitura.Lida && fmt(b.analise.oferta.kmTotal) == "19,18",
        "resultado=$b"
    )

    // ---- Caso C: tempo composto ("1 h 5 min" → 65) ----
    val nosC = listOf(
        no("R$ 80,00", 1750, 1850),
        no("1 h 5 min", 1900, 1960),
        no("30,0 km", 2000, 2060),
        no("Aceitar", 2150, 2250)
    )
    val c = Padroes.analisarEcra(nosC, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 C tempo 1 h 5 min",
        c is ResultadoLeitura.Lida && c.analise.oferta.minutosTotal == 65,
        "resultado=$c"
    )

    // ---- Caso C2: "36 min 28 segundos" → 36 ----
    val nosC2 = listOf(
        no("R$ 50,00", 1750, 1850),
        no("36 min 28 segundos", 1900, 1960),
        no("15,0 km", 2000, 2060),
        no("Aceitar", 2150, 2250)
    )
    val c2v2 = Padroes.analisarEcra(nosC2, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 C2 tempo com segundos",
        c2v2 is ResultadoLeitura.Lida && c2v2.analise.oferta.minutosTotal == 36,
        "resultado=$c2v2"
    )

    // ---- Caso D: ecrã pós-aceite sem marcador → nenhuma leitura ----
    val nosD = listOf(
        no("R$ 43,20", 1750, 1850),
        no("36 min · 19,2 km", 1900, 1960),
        no("A caminho do passageiro", 2000, 2060),
        no("Navegar", 2150, 2250)
    )
    val d = Padroes.analisarEcra(nosD, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 D pós-aceite sem marcador",
        d is ResultadoLeitura.SemOferta,
        "resultado=$d"
    )

    // ---- Caso E: a mesma oferta relida 5× (busca a variar) = 1 entrada ----
    val dedupe = DedupeOfertas(120)
    val assinatura = "Uber|43.20|19.20|36" // valor + viagem; a busca fica de fora
    val e1 = dedupe.registar(assinatura, 0L)
    val e2 = dedupe.registar(assinatura, 5_000L)
    val e3 = dedupe.registar(assinatura, 10_000L)
    val e4 = dedupe.registar(assinatura, 15_000L)
    val e5 = dedupe.registar(assinatura, 20_000L)
    val e6 = dedupe.registar(assinatura, 20_000L + 121_000L) // janela passou
    verificar(
        "v2 E dedupe 5× = 1",
        e1 && !e2 && !e3 && !e4 && !e5 && e6,
        "registos: $e1,$e2,$e3,$e4,$e5 e depois da janela: $e6"
    )

    // ---- Caso F: números absurdos → suspeita, sem veredicto ----
    val nosF = listOf(
        no("R$ 93,66", 1750, 1850),
        no("0,5 km", 1900, 1960),
        no("1 min", 2000, 2060),
        no("Aceitar", 2150, 2250)
    )
    val f = Padroes.analisarEcra(nosF, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 F absurdo = suspeita",
        f is ResultadoLeitura.Suspeita,
        "resultado=$f"
    )

    // ---- Extra G: só o trecho da busca no cartão → ilegível ----
    val nosG = listOf(
        no("R$ 43,20", 1750, 1850),
        no("2 min · 0,5 km de distância", 1900, 1960),
        no("Aceitar", 2150, 2250)
    )
    val g = Padroes.analisarEcra(nosG, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v2 G só busca = ilegível",
        g is ResultadoLeitura.Ilegivel,
        "resultado=$g"
    )

    // =================================================================
    // V3 — escolha da janela: a oferta pode viver numa janela da
    // Uber/99 que NÃO é a da frente (aparece por cima de outro app).
    // A selecção é do motor puro (EscolhaJanela) — testável aqui.
    // =================================================================
    val pacotesAlvo = setOf("com.ubercab.driver", "com.taxis99.driver", "com.taxis99")

    fun janela(pacote: String, nosJ: List<NoEcra>) =
        EscolhaJanela.Janela(pacote, nosJ, alturaEcra)

    // ---- Caso W1: WhatsApp à frente, oferta da Uber por cima → manda a da Uber ----
    val w1 = EscolhaJanela.escolher(
        listOf(
            janela(
                "com.whatsapp",
                listOf(no("Conversa", 100, 200), no("R$ 50,00", 300, 360))
            ),
            janela("com.ubercab.driver", nosA)
        ),
        pacotesAlvo, regras
    )
    val w1res = w1?.let {
        Padroes.analisarEcra(it.nos, it.alturaEcra, regras, limites, true, 0.90)
    }
    verificar(
        "v3 W1 oferta por cima de outro app",
        w1 != null && w1.pacote == "com.ubercab.driver" && w1res is ResultadoLeitura.Lida,
        "escolhida=${w1?.pacote} análise=$w1res"
    )

    // ---- Caso W2: só navegação da Uber (sem marcador) → SemOferta ----
    val w2 = EscolhaJanela.escolher(
        listOf(janela("com.ubercab.driver", nosD)),
        pacotesAlvo, regras
    )
    val w2res = w2?.let {
        Padroes.analisarEcra(it.nos, it.alturaEcra, regras, limites, true, 0.90)
    }
    verificar(
        "v3 W2 só navegação = SemOferta",
        w2 != null && w2res is ResultadoLeitura.SemOferta,
        "escolhida=${w2?.pacote} análise=$w2res"
    )

    // ---- Caso W3: oferta Uber + oferta 99 → escolhe uma com marcador (a última) ----
    val nos99 = listOf(
        no("R$ 25,00", 1750, 1850),
        no("20 min · 10,0 km", 1950, 2010),
        no("Aceitar", 2150, 2250)
    )
    val w3 = EscolhaJanela.escolher(
        listOf(
            janela("com.ubercab.driver", nosA),
            janela("com.taxis99", nos99)
        ),
        pacotesAlvo, regras
    )
    verificar(
        "v3 W3 duas ofertas (Uber+99)",
        w3 != null && w3.pacote == "com.taxis99" && Padroes.temMarcador(w3.nos, regras),
        "escolhida=${w3?.pacote}"
    )

    // ---- Caso W4: nenhuma janela dos pacotes alvo → null ----
    val w4 = EscolhaJanela.escolher(
        listOf(janela("com.whatsapp", listOf(no("Olá", 100, 200)))),
        pacotesAlvo, regras
    )
    verificar(
        "v3 W4 sem janela alvo = null",
        w4 == null && EscolhaJanela.escolher(emptyList(), pacotesAlvo, regras) == null,
        "escolhida=$w4"
    )

    // =================================================================
    // V4 — cartão não reconhecido: ecrã com cara de cartão (valor +
    // km + minutos plausíveis) mas SEM marcador conhecido. Na v2/v3
    // era descartado em silêncio; agora é devolvido como
    // CartaoNaoReconhecido para o serviço o guardar para estudo.
    // =================================================================

    // ---- Caso N1: cartão plausível SEM marcador → CartaoNaoReconhecido ----
    val nosN1 = listOf(
        no("R$ 27,50", 1750, 1850),
        no("24 min · 11,5 km", 1950, 2010),
        no("4,92", 2050, 2110),
        no("Detalhes", 2150, 2250)
    )
    val n1 = Padroes.analisarEcra(nosN1, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v4 N1 cartão sem marcador = não reconhecido",
        n1 is ResultadoLeitura.CartaoNaoReconhecido,
        "resultado=$n1"
    )

    // ---- Caso N2: o mesmo cartão COM marcador → caminho normal (Lida) ----
    val nosN2 = nosN1 + no("Aceitar", 2260, 2360)
    val n2 = Padroes.analisarEcra(nosN2, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v4 N2 cartão com marcador = Lida",
        n2 is ResultadoLeitura.Lida &&
            fmt(n2.analise.oferta.valor) == "27,50" &&
            fmt(n2.analise.oferta.kmTotal) == "11,50" &&
            n2.analise.oferta.minutosTotal == 24,
        "resultado=$n2"
    )

    // ---- Caso N3: navegação pós-aceite (0 km / 0 min) → SemOferta ----
    // (calibrado com a captura real de 28/11: ganhos no topo, "40 m",
    //  "0 min · 0 km", "Encontro com…", "Navegar", "Iniciar Comfort")
    val nosN3 = listOf(
        no("R$ 93,66", 90, 150),
        no("40 m", 300, 360),
        no("0 min", 1900, 1960),
        no("0 km", 2000, 2060),
        no("Encontro com Marcus", 2100, 2160),
        no("Navegar", 2200, 2280),
        no("Iniciar Comfort", 2300, 2380)
    )
    val n3 = Padroes.analisarEcra(nosN3, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v4 N3 navegação 0/0 = SemOferta",
        n3 is ResultadoLeitura.SemOferta,
        "resultado=$n3"
    )

    // ---- Caso N4: ecrã de ganhos/menus sem km/min → SemOferta ----
    // (o valor está baixo de propósito: o que decide é faltar km/min)
    val nosN4 = listOf(
        no("R$ 93,66", 1750, 1850),
        no("Ganhos de hoje", 1900, 1960),
        no("Ver extrato", 2000, 2060),
        no("Preferências", 2150, 2250)
    )
    val n4 = Padroes.analisarEcra(nosN4, alturaEcra, regras, limites, true, 0.90)
    verificar(
        "v4 N4 ganhos sem km/min = SemOferta",
        n4 is ResultadoLeitura.SemOferta,
        "resultado=$n4"
    )

    println()
    println("Resultado: ${total - falhas}/$total testes passaram.")
    if (falhas > 0) exitProcess(1)
}
