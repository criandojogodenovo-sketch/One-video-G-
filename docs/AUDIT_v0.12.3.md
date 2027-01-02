# AUDIT v0.12.3 — RONDA 6 (4 pontos, causa/fix/teste por ponto, estado no telemóvel, checklist)

Base: `feat/flame-interface-v0.12.0` (PR #34, 171dbd5, versionCode 37).
Entrega: **mesma branch** (PR #34, **SEM MERGE**) — 4 commits, UM POR PONTO,
mais um commit de versão/documentação. versionCode **38**, versionName
**0.12.3** (CI: `APP_VERSION 0.12.3`).

Suíte: `testReleaseUnitTest` **1029 testes / 0 falhas** (969 na base + 60
novos; **nenhum teste existente alterado nem removido**). Sem dependências
novas (as consultas ao codificador usam utilidades do Media3 1.4.1 que já
estavam no projecto). Os 4 commits compilam cada um por si.

## ESTADO NO TELEMOVEL: os 4 pontos estão NÃO TESTADOS

Regra desta ronda: «provado em JVM» não conta como provado no telemóvel. Esta
sandbox **não tem telemóvel nem emulador** (sem `/dev/kvm`, sem imagens de
sistema). Logo, com toda a honestidade:

| # | Ponto | Telemóvel | Evidência em JVM (não substitui o telemóvel) |
|---|---|---|---|
| 1 | Exportação: lado menor em todos os aspectos; baixar com aviso; causa real | **NÃO TESTADO** | 31 testes (aritmética do frame, negociação, verificação; 12 contratos de fonte RED na árvore anterior) |
| 2 | Scroll da timeline em qualquer ponto com eixo bloqueado; linha «+ Adicionar faixa de áudio» contada | **NÃO TESTADO** | 22 testes (regra do eixo, linhas do corpo com 3 textos + 2 imagens + áudio; 6 contratos de fonte, 2 RED) |
| 3 | Botões VBR/CBR com a nota por baixo | **NÃO TESTADO** | 3 contratos de fonte (RED na árvore anterior) |
| 4 | PosterSecondaryButton legível em escuro | **NÃO TESTADO** | 4 testes (contrato de fonte RED; contraste ≥ 4,5:1 calculado) |

O que só o telemóvel pode provar: o aspecto real, o gesto real, e — no ponto
1 — o comportamento real dos codificadores e do Transformer do Media3.

---

## PONTO a PONTO

### 1. EXPORTAÇÃO — o LADO MENOR em todos os aspectos; baixar sem falhar; a causa real

**Causa (lida no código-fonte do Media3 1.4.1, não adivinhada):** com o
aspecto SOURCE a exportação usava `Presentation.createForHeight(alvo)`, que
fixa a **altura** e deriva a largura (`outputWidth = h × largura/altura`). Um
clip vertical 720×1600 saía a **486×1080** em «1080p»; a `ExportVideoVerification`
exige lado menor 1080 e rejeitava o ficheiro que a app acabara de codificar.

**Segunda causa:** o `DefaultEncoderFactory` do Media3 (com `enableFallback`,
o seu defeito) **baixa sozinho e em silêncio** o tamanho quando o codificador o
não suporta. A app verificava contra o valor PEDIDO — a exportação falhava
depois de codificar tudo.

**Terceira causa (a mensagem):** essa falha de verificação era emitida como
`COPY_ERROR` → «Não foi possível ler o ficheiro. Pode estar danificado».

**Fix:**
- `ExportFrame` (puro): o frame cujo **lado menor é o valor do preset**
  (`sizeFor`, `requestedSize`). SOURCE usa o aspeto do conteúdo do projecto
  (razão do projecto → 1.º clip → 16:9, a regra da pré-visualização); os
  aspetos fixos mantêm `ExportConfig.outputSize`.
- `CompositionFactory`: **um frame explícito para todos os aspectos**
  (`createForWidthAndHeight`, nunca mais `createForHeight`); a **base preta**
  é gerada no tamanho real da saída (antes: 720 px, ampliada); o **boxPx dos
  textos** usa o frame real para todos os clips.
- `ExportEncoderProbe` + `ExportFrame.negotiate`: **antes de construir** a
  composição, cada codificador é consultado com as próprias utilidades do
  Media3 (`EncoderSelector`, `EncoderUtil.getSupportedResolution`, gama de
  bitrate, modo VBR/CBR) e aplicada a regra de escolha do Media3 (resolução →
  bitrate → modo). O tamanho real vai para a composição, para a verificação e
  para o **aviso** («Este aparelho não consegue codificar 1080p (1080×1920).
  A exportar a 720p (720×1280)»), durante e no fim da exportação.
- `VERIFY_FAILED`: categoria própria, com a causa em português (resolução
  obtida vs pedida, codec, duração, sem faixa de vídeo). `COPY_ERROR` passa a
  dizer «Não foi possível guardar o ficheiro no local escolhido».
- Diagnóstico: `EXPORT_SIZE` (pedido, real, codificador, baixou?), e
  `EXPORT_FALLBACK` (o que o Media3 diz ter aplicado — deve coincidir).

**Testes (JVM):** `ExportFrameTest` — 720×1600, 1600×720 e 1:1 em todos os
presets (720p/1080p/2K) com o lado menor igual ao preset e dimensões pares; a
regra antiga reproduzida a 486×1080 e rejeitada pela verificação; SOURCE com
o 1.º clip e sem clips; negociação (suportado, redução, empates, bitrate,
CBR, orientação do codificador); a verificação passa no tamanho negociado e
falharia no pedido. `ExportShortSideContractTest` — 12 contratos de fonte.

**Limitações a saber:**
- Um projecto SOURCE com clips de **aspetos diferentes** passa a ter UM frame
  (o do 1.º clip); os outros clips encaixam com barras, como nos aspetos
  fixos, e os textos/imagens são posicionados em relação a esse frame.
  Antes, o Media3 1.4.1 já não conseguia tamanhos diferentes por clip (mantém
  a superfície do codificador no tamanho do 1.º frame).
- Se o aparelho não conseguir responder à consulta (exceção no blob do
  fabricante), o tamanho pedido mantém-se e o Transformer reporta a causa.

### 2. SCROLL DA TIMELINE — em qualquer ponto, com o eixo bloqueado; a linha «+ Adicionar faixa de áudio» contada

**Causas:** (1) o corpo desenha «+ Adicionar faixa de áudio» sempre que o
projecto não tem áudio, mas nem os cabeçalhos nem a altura da faixa contavam
essa linha — a faixa ficava uma linha mais baixa do que o conteúdo: TEX/IMA
uma linha acima das suas pistas e a última faixa abaixo da dobra; (2) o scroll
vertical vivia só na `Column` do conteúdo — qualquer arrasto que um filho
reivindicasse (corpo das barras, pegas, pontos de keyframe) ou que começasse
fora dela (régua, cabeçalhos, espaço vazio) nunca fazia scroll; nunca havia
escolha de eixo.

**Fix:**
- `timelineBodyRows`: as linhas que o cabeçalho E a altura consomem passam a
  ser «cabeçalhos de pista + a linha de adicionar áudio», na ordem em que o
  corpo as desenha. A linha passa a ter **altura fixa (36dp)** e uma célula
  «+» no cabeçalho que também adiciona áudio. A função `timelineTrackHeads`
  mantém-se como estava (os testes que a fixam não mudaram).
- `TimelineAxisLock` (puro): o eixo decide-se **uma vez**, ao ultrapassar o
  touch slop (componente dominante; empate → horizontal), e mantém-se até
  largar.
- A faixa (a `Row` raiz: cabeçalho + corpo) segue o ponteiro no passe
  **INITIAL** do Compose — vê cada movimento antes dos filhos. Um arrasto
  **vertical** é consumido ali (os detectores de arrasto dos filhos cancelam,
  como o Compose faz para uma mudança consumida) e faz scroll em qualquer
  ponto; um arrasto **horizontal** fica intacto (pan do tempo e gestos dos
  filhos). Arrasto rápido → fling com a velocidade mínima da plataforma.

**Testes (JVM):** `TimelineBodyRowsTest` — 3 textos + 2 imagens + áudio (linhas
na ordem do corpo; última faixa inteiramente visível no fim do scroll); sem
áudio a linha aparece entre SOM e TEX; a altura antiga era uma linha mais
baixa (a desalinhação); vídeo oculto; tudo oculto. `TimelineAxisLockTest` — 7.
`TimelineScrollContractTest` — 6 contratos de fonte.

**Limitações a saber:** um arrasto horizontal sobre a coluna dos cabeçalhos
continua sem fazer nada (como antes); um arrasto vertical sobre uma barra
faz scroll (antes a barra tratava o dy ao seu modo).

### 3. Botões VBR/CBR esmagados — a nota por baixo

**Causa:** o grupo de opções punha tudo na **mesma** `Row` — os dois botões
com `weight(1f)` e o texto da nota. O Compose mede primeiro os filhos sem
peso: a nota ocupava a largura toda em coluna alta e estreita e os botões
ficavam reduzidos ao padding.

**Fix:** o grupo ganhou um lugar próprio para a nota, **por baixo** da fila dos
botões. As notas de 2K, fps e codec tinham a mesma forma e seguem o mesmo
caminho.

**Testes (JVM):** `ExportOptionsLayoutContractTest` — 3 contratos de fonte.

### 4. PosterSecondaryButton com texto invisível em escuro

**Causa:** o botão secundário deixava a cor do conteúdo para o chamador, e
todos os chamadores escreviam `Text(stringResource(...))` sem cor — que segue
o `LocalContentColor` do Material, cujo valor por omissão é **preto** quando
não há uma `Surface` por cima. A app pinta a sua própria vinheta escura em
vez de uma `Surface`: texto preto sobre quase preto (contraste ≈ 1,1:1).

**Fix (no componente):** o botão fornece a cor do conteúdo (`onBackground` do
esquema: papel quente em escuro, tinta em claro) como `LocalContentColor` à
volta do conteúdo. Os 11 sítios onde é usado (exportação, diagnóstico,
Início) ficam legíveis sem alterações.

**Testes (JVM):** `PosterSecondaryButtonContractTest` — contrato de fonte;
contraste ≥ 4,5:1 nos fundos escuros e claros; a cor antiga dava < 1,5:1.

---

## APK

- Builds LOCAIS sem assinar: 16 259 771 B (v0.12.2) → 16 295 035 B (v0.12.3) =
  +35 264 B.
- APKs **ASSINADOS do CI** (o mesmo certificado): 16 284 947 B (v0.12.2) →
  16 303 227 B (v0.12.3) = **+18 280 B (+0,1%)**.

CI: `Android Release APK` **verde** no HEAD da branch (testes, APK assinado,
verificação da assinatura); o APK tem versionCode 38 / versionName 0.12.3
(confirmado com o `aapt`).

## Checklist do telemóvel (v0.12.3)

1. **Exportação, vertical:** um vídeo 9:20 (p.ex. 720×1600) com o aspeto
   SOURCE, a 1080p → o ficheiro tem **1080×2400** (ou 2400×1080 com rotação
   90) e **não falha**. Repetir com 1600×720 e com um projecto 1:1.
2. **Exportação, fixedos:** 9:16, 16:9, 1:1, 4:3, 3:4 → lado menor igual ao
   preset em todos; os textos ficam do tamanho e no sítio da pré-visualização.
3. **Exportação, tamanho não suportado:** pedir 2K a 60 fps num aparelho que
   não o codifique → aparece o aviso «Este aparelho não consegue codificar…
   A exportar a …», a exportação termina e o ecrã final repete o aviso.
   Em Diagnóstico: `EXPORT_SIZE` e `EXPORT_FALLBACK` com valores que coincidem.
4. **Exportação, causa real:** provocar uma falha de verificação (se
   possível) → a mensagem diz a resolução/codec obtidos, nunca «não foi
   possível ler o ficheiro». Uma falha ao guardar diz «Não foi possível
   guardar o ficheiro no local escolhido».
5. **Timeline, sem áudio:** com 3 textos e 2 imagens e sem áudio, a linha
   «+ Adicionar faixa de áudio» tem a mesma altura que a célula «+» do
   cabeçalho; TEX e IMA ficam ao lado das suas pistas; a última faixa vê-se
   sem scroll (ou com um scroll até ao fim).
6. **Timeline, scroll:** com 3 textos + 2 imagens + áudio, arrastar para
   cima/baixo sobre: espaço vazio, uma barra de áudio, uma barra de texto, a
   régua e a coluna dos cabeçalhos → **faz scroll em todos**; arrastar na
   horizontal → percorre o tempo; um arrasto que comece vertical não passa a
   percorrer o tempo a meio. Arrasto rápido → o scroll continua e pára.
7. **Exportar, VBR/CBR:** os dois botões ocupam a fila inteiros e a nota
   «VBR: ficheiro menor · CBR: taxa constante» fica por baixo; o mesmo nas
   notas de 2K, fps e codec.
8. **Botões secundários em escuro:** «Tentar novamente» na falha de
   exportação, «Cancelar», «Fechar», e os botões de Diagnóstico e do Início —
   texto claramente legível.
