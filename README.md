# 🚦 Semáforo de Corrida (app de TESTE)

App Android simples para motoristas de Uber e 99: quando chega uma oferta
de corrida, ele lê a tela e mostra um **pop-up grande** por cima:

- 🟢 **PEGA** — a corrida vale a pena
- 🟡 **PENSA** — assim-assim
- 🔴 **NÃO PEGA** — não vale a pena

O pop-up mostra **R$/km**, **R$/hora**, **R$/min**, o **valor**, o **lucro
estimado** (já descontado o custo do teu carro) e a **nota do passageiro**.
Se a corrida tiver paradas no caminho, aparece o aviso **“⚠ com parada(s)”**.

## O que o app NUNCA faz

**Ele só lê e mostra. Nunca toca, nunca clica, nunca aceita nem recusa
corridas.** Quem aceita ou recusa és sempre tu. Não há nenhuma automação
de toques no código — é leitura passiva, como os apps pagos fazem.

## Como ele decide a cor

- **VERMELHO** se R$/km < limite vermelho, **ou** R$/hora < limite
  vermelho, **ou** a nota do passageiro for menor que a nota mínima;
- **VERDE** se R$/km ≥ limite verde **e** R$/hora ≥ limite verde;
- **AMARELO** no resto dos casos.

Limites de fábrica (podes mudar todos no app, **separados para Uber e
para 99**): R$/km verde ≥ 2,00 · R$/km vermelho < 1,50 · R$/hora verde
≥ 60 · R$/hora vermelho < 40 · nota mínima 4,8.

Há ainda:

- **Custo por km do teu carro** (fábrica: R$ 0,90) — é o que alimenta o
  lucro estimado do pop-up: `lucro = valor − (custo/km × km total)`.
- **Chave “Contar a busca”** (ligada de fábrica): soma a ida até ao
  passageiro + a viagem. Desligada, conta só a viagem.
- **Som e vibração diferentes por cor**, cada um ligável/desligável —
  para saberes a cor sem olhar logo para o telefone.
- **Histórico de ofertas**: cada oferta lida fica guardada no app, com o
  resumo do dia (quantas verdes, amarelas e vermelhas apareceram).

## Como instalar (APK direto, sem loja)

1. Passa o ficheiro **`semaforo-corrida.apk`** para o telefone de
   trabalho (WhatsApp, cabo USB, Drive — como preferires) e toca nele.
2. O Android vai pedir para **permitir instalar apps dessa fonte** —
   aceita e instala.
3. Abre o app **Semáforo de Corrida**.
4. Toca em **“Abrir definições de acessibilidade”** e ativa o
   **Semáforo de Corrida**.
   - ⚠️ **Android 13 ou mais novo:** se o interruptor estiver cinzento,
     primeiro vai a **Definições → Apps → Semáforo de Corrida → ⋮
     (três pontinhos no canto) → “Permitir definições restritas”**.
     Depois volta e ativa a acessibilidade.
5. No app, toca em **“Permitir aparecer por cima das outras apps”** e
   ativa (é o pop-up da cor).
6. Ajusta os limites se quiseres e toca em **“Guardar definições”**.
7. Abre a Uber ou a 99 e trabalha normalmente: quando uma oferta tocar,
   o pop-up aparece sozinho durante ~12 segundos. Ele **não bloqueia o
   toque** — consegues aceitar/recusar por baixo dele sem problema.

## As leituras falhadas (prints automáticos)

Se uma oferta aparecer mas o app **não conseguir lê-la** (por exemplo,
porque a Uber/99 mudou o desenho do cartão), o app guarda sozinho:

- um **print (PNG)** daquela tela;
- um **ficheiro .txt** com todos os textos crus que ele leu.

Guarda no máximo 50 telas (apaga as mais antigas). No app, na secção
**“Leituras falhadas”**, o botão **“Partilhar a leitura falhada mais
recente”** manda os dois ficheiros para onde quiseres (WhatsApp, Drive…).
É com esse material que o leitor é estudado e corrigido na versão
seguinte.

## Arquitetura (pensada para transplante)

O coração do app vive no pacote **`motor/`**, em Kotlin puro, **sem
depender de nada do Android**:

```
app/src/main/java/com/mestre/semaforo/
├── motor/                  ← leitura + cálculo + veredicto (transplantável)
│   ├── Modelos.kt          ← Limites, Oferta, ResultadoAnalise, Veredicto
│   ├── Padroes.kt          ← as expressões que leem o cartão (valor, km, min, nota, paradas)
│   └── Motor.kt            ← R$/km, R$/hora, R$/min, lucro e a cor
├── dados/                  ← definições (limites por app) e histórico
├── SemaforoService.kt      ← serviço de acessibilidade: lê a tela, pop-up, som/vibração, prints
├── MainActivity.kt         ← ecrã de definições/histórico
└── FalhasProvider.kt       ← partilha dos ficheiros das leituras falhadas
```

Se o teste resultar, o pacote `motor/` é copiado tal e qual para o app
**Finanças na Estrada** — só muda a “pele” (o serviço e os ecrãs).

## Versões

Esquema: cada versão nova sobe o `versionCode` no manifesto, substitui
o APK em `apk/semaforo-corrida.apk` e actualiza o `versao.json` (é assim
que o app instalado descobre que há versão nova e oferece a
actualização com um toque). Correcções só às regras de leitura NÃO
precisam de versão nova: basta actualizar o `regras.json`, que o app
descarrega sozinho.

- **v1 (1.0)** — primeira versão de teste: leitura da janela da frente,
  pop-up com a cor, histórico, capturas das leituras falhadas.
- **v2 (2.0)** — leitura corrigida: o valor é o do cartão (posição no
  ecrã), busca separada da viagem, marcador de oferta obrigatório,
  travão de sanidade, captura dos textos de todas as ofertas,
  deduplicação, regras remotas (`regras.json`) e auto-actualização.
- **v3 (3.0)** — a leitura varre TODAS as janelas: agora ele vê as
  ofertas mesmo quando aparecem por cima de outro aplicativo aberto
  (WhatsApp, Waze, navegador). Antes, essas ofertas passavam invisíveis
  porque a janela da Uber/99 não era a "janela activa".
- **v4 (4.0)** — visual novo e quieto, com a regra do dono: avisos só
  aparecem quando precisa (acessibilidade desligada, sobreposição em
  falta, versão nova) — com tudo certo, a frente da tela é só
  "🟢 Vigiando · versão 4.0". A versão instalada está sempre visível
  e a actualização é confirmada ("✔ Atualizado para a versão 4.0").
  Autodiagnóstico: o app conta as telas da Uber/99 vistas no dia, as
  ofertas lidas e os problemas — e os cartões que ele não reconheceu
  (cara de cartão sem marcador conhecido) passam a ser GUARDADOS
  para estudo, em vez de descartados em silêncio.
- **v5 (5.0)** — o nome interno novo da 99: o app de motorista da 99
  passou a ser `com.app99.driver` e o Semáforo vigiava os nomes
  antigos — por isso nunca via as ofertas da 99 (diagnóstico fechado
  com a captura das 15:08 de 28/11 e a página oficial da loja). O
  marcador ganhou higiene ("Aceitar dinheiro" nas definições já não
  passa por oferta) e a leitura analisa TODAS as janelas alvo ao
  mesmo tempo, ficando com o resultado mais informativo.

## Como foi construído (nota técnica)

- Kotlin, módulo único, **minSdk 30 / targetSdk 34**, **zero bibliotecas
  externas** (nem AndroidX) — só Android puro + kotlin-stdlib.
- O build nesta máquina **não usa Gradle**: as ligações TCP de processos
  Java são intercetadas pela rede da sandbox (prefixo `muse:` parte o
  protocolo do daemon do Gradle — medido). O APK é montado com a cadeia
  manual oficial do SDK: `aapt2 → kotlinc → d8 → zipalign → apksigner`.
  Para reconstruir: `bash build.sh`. Para testar o motor: `bash testar-motor.sh`
  (10/10 testes passam, com os cartões de exemplo).
- APK de **depuração** (assinado com a chave debug) — chega para o teste
  por instalação direta; não é para a Play Store.
