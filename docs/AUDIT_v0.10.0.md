# Auditoria v0.10.0 — Flame Editor (a partir da main v0.9.4, commit 5074ee0)

**Data:** 2026-12-30 · **Base:** `main` (v0.9.4, versionCode 29, 589 testes
JVM, 0 falhas — números reais medidos nesta execução) · **Branch:**
`feat/flame-editor-v0.10.0`.

Cada correcção segue o fluxo exigido: teste escrito primeiro, corrido contra o
código v0.9.4 intacto (**RED**), correção pela causa raiz, re-corrida
(**GREEN**). Números reais abaixo. Nenhum teste existente foi apagado ou
afrouxado; a suíte cresceu 589 → **615** (0 falhas). Único teste actualizado:
`LocalizationTest` («product name») — verificava o nome antigo.

| # | Item auditado | Estado | Prova |
|---|---|---|---|
| a | Miniaturas em falta na 2.ª metade após dividir | **CONFIRMADO → CORRIGIDO** | ver §1 |
| b | Split em clipes com speedRamps usa só clip.speed | **CONFIRMADO → CORRIGIDO** | ver §2 |
| c | TimelineClips calcula a duração sem a rampa | **CONFIRMADO → CORRIGIDO** | ver §3 |
| d | commitProject em Dispatchers.IO sem protecção | **CONFIRMADO → CORRIGIDO** | ver §4 |
| e | (encontrado) Pegas de corte com rampa usam clip.speed | **CONFIRMADO → CORRIGIDO** | ver §5 |
| f | Base de tempo do export (texto/imagem no 2.º/3.º clipe, ±velocidade) | **VERIFICADO CORRECTO — sem alteração** | ver §6 |
| g | Pegas de corte (congelar preview) e sync de áudio | **VERIFICADO — arquitectura correcta** | ver §7 |
| h | Outros erros procurados (threads, rotação de overlay, trilha em clipes sem áudio) | **NÃO CONFIRMADOS (com justificação)** | ver §8 |
| B | LOOP AUDIO_SYNC durante rebuild do preview (12 re-seeks/4 s) | **CONFIRMADO → CORRIGIDO** | ver §10 |
| A2 | NPE no OPEN com efeito guardado (pvw-d3c53b2f) | **CORRIGIDO (gate) — NÃO TESTADO JVM** | ver §10 |
| C | "Detaching surface timed out" ao sair (pvw-4d8cd7f1) | **CORRIGIDO (ordem) — NÃO TESTADO JVM** | ver §10 |
| D | OpRegistry marca vid/aud como image-import | **CORRIGIDO** | ver §10 |

---

## §1 (a) Miniaturas em falta na 2.ª metade após dividir — CORRIGIDO

**Causa raiz (estática):** as miniaturas vivem em disco com chave
`${clip.id}_N.jpg`. `TimelineLogic.split` cria a 2.ª metade com um **id
NOVO** (`newId()`), portanto nenhum ficheiro pode existir para ela —
`thumbFilesForClip` devolve lista vazia e o bloco da timeline cai no fallback
de rótulo ("miniaturas em falta na segunda metade"). A 1.ª metade mantém o
id antigo e conserva os ficheiros amostrados sobre a janela PRÉ-split
(cauda obsoleta). Procura: `generateThumbnails` só era chamado em
`createClip` (import) e `relinkClip` — **nenhum caminho de split/trim
regenerava**.

**Correcção (causa raiz):**
1. `EditorViewModel.splitAtPlayhead` regenera as miniaturas de AMBAS as
   metades em `Dispatchers.IO` (o mesmo caminho do `relinkClip`), com log
   `SPLIT_THUMBS`;
2. `MediaImporter.generateThumbnails` varre primeiro os ficheiros
   obsoletos do clipe (`ThumbFiles.sweep` — novo objecto puro) — janela mais
   estreita nunca deixa cauda de frames pré-split;
3. `thumbFilesForClip` delega no MESMO `ThumbFiles` (fonte única do
   contrato de ficheiros).

**Teste (fail-before/pass-after):** `ThumbFilesSweepTest` (5 testes, verdes
— a varredura é API nova). A demonstração RED da causa raiz é estrutural:
pré-fix, nenhum código ligava split→regeneração (prova por
`git grep -n generateThumbnails app/src/main` = 2 call sites na v0.9.4) e o
id novo da 2.ª metade impossibilita ficheiros existentes. A verificação
comportamental da orquestração (ViewModel = Android) está no checklist do
telemóvel §1 — **NÃO TESTADO em JVM, assinalado para dispositivo**.

## §2 (b) Split com speedRamps usa só clip.speed — CORRIGIDO

**RED (real):** `SplitSpeedRampTest` — 5 testes FALHARAM contra o código
v0.9.4 (capturado na execução; ex.: split no meio do OUTPUT de um clipe
1x→2x cortava na fonte 2_500 em vez de 5_000; as metades herdavam a lista
de rampa completa e o `sanitizePoints` descartava-a silenciosamente —
comportamento rampa → velocidade constante).

**Causa raiz:** `TimelineLogic.split` mapeava a cabeça de leitura→fonte com
`localMs * clip.speed` (fórmula de velocidade constante) em vez do mapa
ramp-aware; e as metades ficavam com a lista de rampas do domínio ORIGINAL,
fora dos seus domínios mais curtos.

**Correcção:** o corte mapeia por `SpeedRampPlanner.projectToItemLocalMs`
(1 fonte de verdade); cada metade recebe os SEUS pontos, rebaseados no seu
próprio domínio de velocidade constante
(`SpeedRampPlanner.splitRampPoints`, puro). Sem rampas: comportamento
byte-idêntico ao anterior (testado).

**GREEN:** 6/6 (a tolerância do invariante «duração total reconstruída» é
±25 ms por quantização de segmentos — 2 ms medidos).

## §3 (c) TimelineClips sem a rampa de velocidade — CORRIGIDO

**RED (real):** `TimelineClipsRampTest` — 3 testes FALHARAM (ex.: clipe com
rampa 1x→3x sobre 10 s de fonte: janela desenhada = 10_000 ms em vez do
footprint real ≈ 6_930 ms; o 2.º clipe arrancava no sítio errado;
`isActiveAt` respondia verdadeiro passado o fim real).

**Causa raiz:** `TimelineClips.all` usava `Clip.effectiveDurationMs`
((trimEnd−trimStart)/speed — ignora a rampa) quando TODO o resto do app
(ProjectMath, TimelineLogic, plano de export) usa
`SpeedRampPlanner.outputDurationMs`.

**Correcção:** `all()` usa `SpeedRampPlanner.outputDurationMs` — clipes sem
rampa mantêm o valor exacto anterior (4.º teste = guarda de regressão,
verde antes e depois).

**GREEN:** 4/4.

## §4 (d) commitProject em Dispatchers.IO — CORRIGIDO

**Prova estática:** `importVideo` (linha ~244) e `relinkClip` (linha ~290)
chamam `commitProject` dentro de `viewModelScope.launch(Dispatchers.IO)`
enquanto toda a edição UI corre na Main — leitura→transformação→escrita sem
nenhuma protecção: dois commits sobrepostos intercaliam
leitura-leitura/escrita-escrita, o mais lento DESCARTAVA a edição do mais
rápido (lost update) e o histórico de undo podia divergir dos estados
publicados.

**RED (demonstração determinística):** `ProjectStateGateTest` replica
fielmente o corpo do `commitProjectOrNull` v0.9.4 (leitura→barreira
CyclicBarrier→escrita) — com interleave forçado, 2 commits publicam 1
(perda determinística, 100% reprodutível).

**Correcção (causa raiz):** todo o caminho
leitura→transformação→commit-histórico→publicação corre dentro de
`ProjectStateGate.withLock` (commit/undo/redo/resets de histórico) — as
secções críticas são puras e de microsegundos, nunca bloqueiam a Main de
forma mensurável.

**GREEN:** 3/3 (ordem garantida, 1.000 commits concorrentes todos aplicados).
**Nota honesta:** o teste RED da réplica documenta a classe de bug de forma
determinística e permanece na suíte; a verificação de campo (importar +
editar em simultâneo num telemóvel real) está no checklist §4 —
**NÃO TESTADO em dispositivo**.

## §5 (e) Pegas de corte com rampa — CORRIGIDO (encontrado na auditoria)

**RED (real):** `TrimPegRampTest` — 3 testes FALHARAM (ex.: pega do FIM num
clipe com rampa 1x→4x: 25 ms de output moviam a fonte 25 ms em vez de
100 ms — a pega afastava-se do dedo até 4x).

**Causa raiz:** o mesmo da família (b): `TrimDragSession.update` mapeava
px→fonte com `clip.speed` constante em vez do factor de rampa local.

**Correcção:** o factor avalia-se na posição ACTUAL da pega
(`SpeedRampPlanner.factorAtLocalMs` no tempo de domínio da pega); sem rampas
o factor É clip.speed — matemática byte-idêntica (`TrimHandleDragTest`
existente continua verde).

**GREEN:** 4/4.

## §6 (f) Base de tempo do export (Media3 1.4.1) — CORRECTO, SEM ALTERAÇÃO

Verificação contra as fontes 1.4.1 reais (jar de fontes baixado e lido nesta
execução): `ClippingMediaPeriod` rebaseia os timestamps para 0 no início da
janela; `SpeedChangeShaderProgram.getOutputTimeUs` divide os timestamps
rebaseados pelo factor — logo o TEMPO de efeito num item com velocidade é o
tempo de OUTPUT/projecto-local. `ClipEffectPlan` planeia as janelas de
overlay exactamente nessa base (`overlay.startMs − clipStartMs`), sem somar
`trimStartMs` — a classe de bug «trimStartMs somado aos microssegundos» (do
bundle v0.1.0) **não existe neste código**.

**Testes novos (pin):** `ExportOverlayTimeBaseTest` — 4/4 VERDES antes E
depois (verificação, não correcção): texto e imagem no 2.º e 3.º clipes,
com speed 2x e sem velocidade, e clipe trimado (o overlay no 2.º clipe
trimado cai em [1_000, 3_000] item-local — não deslocado pelo trimStart).
**Estado: PASS em JVM; paridade de píxeis no dispositivo = checklist §6
(NÃO TESTADO em JVM — não é observável sem render).**

## §7 (g) Pegas de corte e sincronização de áudio — VERIFICADO

- Pegas: a máquina de estados pura (`TrimDragSession` + `PlayheadGate`) e os
  contratos v0.9.4 estão intactos; os testes existentes
  (`TrimHandleDragTest` 8, `AudioPreviewSyncTest` 12, `PlayheadGateTest` 6)
  continuam verdes. O único defeito era o (e) acima — corrigido.
- Áudio: `AudioPreviewSync.decide` — janela reconstruída quando a assinatura
  muda, correção a |drift| > 150 ms, drive por commits (sync imediato);
  base de janela-local com rebase Media3 correcta. **Sem erros
  encontrados; NÃO TESTADO em dispositivo nesta ronda (checklist §7).**

## §8 (h) Outros erros procurados — NÃO CONFIRMADOS (justificação)

1. **Rotação de overlays no export:** verificada contra a paridade já
   travada por `OverlayExportParityTest` (âncoras douradas da matriz Media3
   1.4.1 + cantos ≤ 1 px) e `OverlayLayout.toExportRotation` (negacion
   documentada). Sem evidência de erro — **não mexido**.
2. **Trilha/áudio em clipes de vídeo sem pista de áudio:** o
   `VolumeAudioProcessor`/`SonicAudioProcessor` em itens sem pista de áudio
   é inócuo; o export compõe sequências de áudio independentes por clipe de
   áudio (`AudioTimeline.exportPlan`, clamp ao vídeo). Não se reproduz um
   defeito em análise estática nem em teste — **não mexido**; se houver
   relato de dispositivo, reabrir com o `AUDIO_SYNC` do diagnóstico.
3. **Preview com ClippingConfiguration (posição do player relativa ao
   trim):** o seek e o playhead passam TODOS por
   `ProjectMath.projectToItemLocalMs`/`itemLocalToProjectMs` (ramp-aware,
   base item-local 0-rebaseada) — coberto por `ProjectMathTest` (13) e
   `SpeedRampPlannerTest` (15), verdes. Sem erro confirmado — **não mexido**.

---


---

## §9 (BUG A — pós-auditoria, porta "BUG"): miniaturas não aparecem quando a geração assíncrona termina

**Relato:** após dividir um clipe as miniaturas podem não aparecer —
`TimelineStrip.kt` cachava a lista de ficheiros com
`remember(clip.id, trimEnd, trimStart)` e a geração é assíncrona, sem nada
que invalide a cache quando termina.

**Causa raiz (confirmada):** três caches sem sinal de invalidação:
1. a LISTA de ficheiros por clipe (`remember(clip.id, trimEnd, trimStart)`)
   — a 2.ª metade compõe-se ANTES de os ficheiros existirem e cacheia a
   lista vazia para sempre; a 1.ª metade cacheia a cauda obsoleta;
2. o BITMAP descodificado (`ThumbImage`: `remember(path)` +
   `LaunchedEffect(path)`) — a regeneração SOBRESCREVE os ficheiros no
   MESMO caminho, portanto nem uma eventual re-leitura da lista refrescaria
   os píxeis;
3. o `ThumbnailCache` (LruCache por caminho) — mesmo problema.
Agravado em undo/redo: a restauração devolve um clip cujos ficheiros em
disco foram re-amostrados para a janela/fonte do OUTRO estado (1.ª metade
compartilha o id original; split/trim/relink reescrevem os ficheiros).

**Correcção (causa raiz):**
- `UiState.thumbRevision` — revisão de geração, bumped SEMPRE que uma
  geração assíncrona termina (`regenerateThumbsAsync`, o ÚNICO caminho:
  split, relink e restaurações), com `thumbnailCache.evictAll()` no mesmo
  instante;
- `ThumbFiles.rememberKey(clip, thumbRevision)` — a chave do remember passa
  a incluir a revisão (fonte única, pura);
- `ThumbInvalidation.clipsNeedingRegeneration(before, after)` — após
  undo/redo, os clips cuja (uri, trimStart, trimEnd) mudou entre estados
  são regenerados (undo de split/trim/relink); clips que só chegam ou só
  saem nunca são marcados;
- `ThumbImage` recebe a revisão nas duas chaves (estado + efeito).

**Teste (fail-before/pass-after):** `ThumbInvalidationTest` (10 testes).
RED real medido: com a semântica ACTUAL (chave sem revisão; invalidação
sempre vazia), **10 corridos, 5 FALHADOS** — ver
`docs/evidence/bug-a-red.log`. GREEN: 10/10; suite completa 625 testes,
0 falhas — ver `docs/evidence/bug-a-green.log`. Nenhum teste existente
foi alterado (a suite só cresceu 615 → 625).

**NÃO TESTADO (JVM):** a orquestração no ViewModel (bump após a geração
aterrar; agendamento pós-restauração) e a recomposição da timeline são
Android/Compose — checklists §BUG-A do
`docs/DEVICE_TEST_CHECKLIST_v0.10.0.md`.

## §10 (pós-rc.1 — sinal do proprietário) — ciclo de vida do rebuild do preview: 3 erros no dispositivo + 1 cosmético

**Sinal do proprietário registado (risco aceite):** «avançar até ao redesign
sem esperas intermédias (F1 risco aceite)» — aprovado pela Proposta 1 como
ícone; as confirmações intermédias ficam suspensas até F3. Risco registado
de boa-fé nesta secção.

**Export com rampas: PASS no dispositivo** — o log do proprietário prova
export com rampas DONE (`exp-af181dbf`), registado aqui como PASS (o split/§8
e o export-com-áudio continuam **NÃO TESTADO** em dispositivo; ver rc.2).

### (B) LOOP AUDIO_SYNC durante rebuild — CORRIGIDO (RED→GREEN)

**Reprodução do proprietário:** tocar com faixa de áudio → aplicar Desfoque
(ou editar curvas/câmara) → vídeo BUFFERING com alvo congelado → 12
re-seeks/4 s (targetMs=2403 fixo); re-seek documentado a drift=122 ms
(< 150 ms) pelo caminho do rebuild.

**Causa raiz:** `AudioPreviewSync.decide` não sabia NADA do estado do vídeo
— com o playhead congelado e o áudio a correr, o corrector perseguia o
alvo congelado em loop (e o caminho rebuild ultrapassa o limiar de 150 ms,
dai o re-seek a 122 ms documentado).

**Correcção:** gate `videoReady` em `AudioPreviewSync.decide` (puro, relógio
injectado, parâmetro por defeito `true` — os callers pré-v0.10 mantêm o
contrato): durante rebuild/vídeo não-READY o áudio **PAUSA** (sem re-seeks,
sem rebuild de janela, sem spam AUDIO_SYNC) e retoma sincronizado na
primeira decisão READY. `AudioPreviewController.sync` e o loop do
`PreviewStage` passam o estado real do player (READY; projectos sem clips =
sempre ready).

**Teste (RED→GREEN):** `AudioPreviewSyncRebuildGateTest` (7 testes).
RED real medido: **7 corridos, 5 FALHADOS** — ver
`docs/evidence/bug-b-red.log`. GREEN: 7/7 — ver
`docs/evidence/bug-b-green.log`; suíte completa **637 testes, 0 falhas**
— ver `docs/evidence/bug-b-full-suite.log`. O limiar foi verificado: o
re-seek sub-limiar (122 ms via rebuild) fica suprimido durante o hold.
Nenhum teste existente foi alterado (a suíte cresceu 625 → 637).

### (A2) NPE no OPEN com efeito guardado — CORRIGIDO, NÃO TESTADO em JVM (rc.2)

**Reprodução do proprietário:** projecto com Desfoque → sair → reabrir →
`ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED` (NPE, op=pvw-d3c53b2f).

**Correcção:** o PRIMEIRO attach da lista de efeitos guardada agora espera
pela superfície do player (gate bornado 2,5 s — evento
`PREVIEW_SURFACE_GATE`) e o primeiro prepare espera o latch do attach
aplicado (`PREVIEW_FIRST_LOAD_LATCH`, bornado 5 s) — o contrato Media3
(`setVideoEffects` antes do primeiro `prepare`) deixa de correr contra uma
pipeline sem superfície. A arquitectura signature→rebuild NÃO foi alterada
(limite do Media3, fora de fase). Android-only — **NÃO TESTADO em JVM**,
verificado no dispositivo em rc.2 (checklist §9).

### (C) TIMEOUT ao sair — teardown ordenado, NÃO TESTADO em JVM (rc.2)

**Reprodução do proprietário:** editar câmara/curvas → sair do editor →
"Detaching surface timed out" (op=pvw-4d8cd7f1).

**Correcção:** ordem do teardown no `PreviewStage.onDispose` —
parar/libertar o player (`clearVideoSurface` + `stop` + `release`) ANTES da
destruição da superfície na navegação, e o `PlayerView` desassocia-se
(`onRelease`). A pipeline de export e a matemática de paridade NÃO foram
tocadas. Android-only — **NÃO TESTADO em JVM**, verificado em rc.2 (checklist §9).

### (D) Cosmético: kind do OpRegistry — CORRIGIDO

**Relato:** o OpRegistry marcava VIDEO_IMPORT/AUDIO_IMPORT como
kind=image-import.

**Correcção:** `OpRegistry.kindFor(subsystem, opId)` — UMA definição
partilhada pelo logger vivo e pelo replay de restart (vid-/aud-/img-
discriminam pelo prefixo do op id). **Teste:** `OpRegistryKindTest`
(5 testes, GREEN directo — mapeamento novo).

## Mapa final PASS / FAIL / NÃO TESTADO

| Item | Correcção | Teste JVM | Dispositivo |
|---|---|---|---|
| (a) Miniaturas pós-split | feita | **PASS** (sweep puro; orquestração = checklist) | **NÃO TESTADO** |
| (b) Split com rampas | feita | **PASS** (RED→GREEN real) | **NÃO TESTADO** |
| (c) TimelineClips com rampa | feita | **PASS** (RED→GREEN real) | **NÃO TESTADO** |
| (d) Commits concorrentes | feita | **PASS** (RED réplica + gate) | **NÃO TESTADO** |
| (e) Pegas com rampa | feita | **PASS** (RED→GREEN real) | **NÃO TESTADO** |
| (f) Base de tempo export | não alterada (correcta) | **PASS** (pin novo) | **NÃO TESTADO** (píxeis) |
| (g) Pegas (freeze) + sync áudio | não alterada | **PASS** (suíte existente) | **NÃO TESTADO** |
| (h) Rotação / sem áudio / preview clip | não confirmadas | **PASS** (análise + suíte) | **NÃO TESTADO** |
| (BUG A) Miniaturas após geração assíncrona/undo | feita | **PASS** (RED→GREEN real, 5 falharam antes) | **NÃO TESTADO** |
| (B) Loop áudio durante rebuild (12 re-seeks/4 s) | feita | **PASS** (RED→GREEN real, 5 falharam antes) | **NÃO TESTADO** (rc.2) |
| (A2) NPE no OPEN com efeito guardado | feita | **NÃO TESTADO** (Android-only; gates bornados) | **NÃO TESTADO** (rc.2) |
| (C) "Detaching surface timed out" ao sair | feita | **NÃO TESTADO** (Android-only) | **NÃO TESTADO** (rc.2) |
| (D) kind vid/aud no OpRegistry | feita | **PASS** (5 testes novos) | n/a (diagnóstico) |
| Export com rampas (rampa DONE no log) | — | **PASS** (suíte) | **PASS** (log proprietário, exp-af181dbf) |

**Suíte:** 637 testes, 0 falhas (medido; §10 acrescentou 12: gate 7 + kind 5).
Baseline v0.9.4 na mesma máquina: 589 testes, 0 falhas; pré-BUG A nesta
branch: 615, 0 falhas; pré-§10: 625, 0 falhas.
