# AUDIT v0.12.1 — RONDA 4 (audita, corrige e testa — 10 pontos)

Base: `feat/flame-interface-v0.12.0` (v0.12.0.1, a branch do PR #34).
Entrega: **mesma branch** (PR #34, **SEM MERGE**) — 10 commits, UM POR
PONTO. versionCode **36**, versionName **0.12.1**.

Suíte: `testReleaseUnitTest` **848 testes / 0 falhas** (768 na base + 80
líquidos novos — nenhum teste removido ou enfraquecido).

REGRAS: nenhum teste enfraquecido (novos testes em TODOS os pontos, zero
removidos); sem dependências novas; nenhuma função desaparece (o
`ProjectRepository(context)` mantém-se como construtor secundário; as
posições privadas antigas do chrome mantêm-se; `visibleTrackNames`
mantém-se como alias).

---

## PONTO a PONTO — o que estava mal, o que mudou, e PROVADO / NÃO TESTADO

### 1. Timeline: beginScrub/scrubTo/endScrub sem NENHUM chamador — PROVADO (JVM)

**Causa**: o protocolo de scrub do ViewModel (v0.2.4 — beginScrub pausa,
scrubTo escreve o playhead, endScrub faz o seek único e retoma) existia
completo — PlayheadGate, gates do PreviewStage, KDoc do TimelineStrip
(BUG 4 da v0.11.1) todos à espera — mas o Box do corpo da timeline SÓ
tinha `onGloballyPositioned`: nenhum detector. Arrastar a timeline
(régua, corpos dos clips, vazio) não mexia NADA.

**Fix**: o detector de PAN no corpo (o chamador que faltava) com a sessão
pura `ScrubDragSession`: a fita segue o dedo (drag à direita → o tempo sob
o cursor fixo ao centro RECUA), acumulação sem drift, clamp [0, duração].
beginScrub/scrubTo/endScrab LIGADOS com a evidência completa de coordenadas
que o protocolo recebia. Os filhos que consomem o gesto primeiro (pegas,
corpos das barras, dots de keyframe, taps) continuam a ganhar por
consumo de eventos (o touch-slop do pan cancela).

**Testes**: `ScrubDragSessionTest` — 9 casos (sentidos da fita, acumulação
N eventos, clamps com excesso largado, projecto vazio, gesto completo).

### 2. Pegas de corte só no clip já seleccionado — PROVADO (contract)

**Causa**: as pegas de trim das barras de **áudio/overlay** corriam o
`detectDragGestures` INCONDICIONALMENTE (só o clip de vídeo escondia as
pegas sem selecção): um arrasto que ROÇASSE a borda de uma barra não
seleccionada começava a CORTÁ-LA — encurtava sem escolher. Com o PONTO 1
ligado, essa zona caía no trim em vez do pan.

**Fix**: `if (selected)` à volta dos handles de áudio e de overlay (o
contrato do clip de vídeo, v0.9.3): primeiro toque selecciona; arrasto na
borda de uma barra NÃO seleccionada cai no PAN da timeline.

**Testes**: `TrimHandleSelectionGateTest` (contract por fonte — técnica do
repo: `ShaderUniformContractTest`): os 4 handles dentro do gate; os do
clip de vídeo idênticos (anti-regressão); tap de selecção e drag do corpo
FORA do gate (continuam a funcionar sem selecção).

### 3. Nomes VID/TEX/IMA/SOM alinhados às pistas — PROVADO (JVM)

**Causa**: o cabeçalho listava VIDEO/TEXT/IMAGEM/SOM mas o CORPO desenha
áudio ANTES das lanes de overlay — com ambos presentes, TEXTO/IMAGEM caíam
sobre as lanes de ÁUDIO e SOM sobre as de OVERLAY; TEX e IMA partilhavam as
mesmas lanes (packer sem separar); a altura VID (54dp) não batia com a
linha real do corpo.

**Fix**: nomes VID/SOM/TEX/IMA na ordem do corpo (vídeo→áudio→texto→
imagem); lanes de TEXTO e IMAGEM SEPARADAS (cada tipo empacota as suas);
alturas 1:1 por `timelineTrackHeads(project)` puro — os MESMOS packers e
o MESMO cap do corpo (`LanePacker.MAX_LANES_DRAWN` promovido a público).

**Testes**: `TimelineTrackNamesTest` reescrito — ordem do corpo, conjunto
de nomes, alturas 1:1 (2 lanes áudio + 1 texto + 2 imagem), cap por tipo
nas alturas, janela inválida sem cabeça, nulo = só VID.

### 4. Contraste: Início/Projetos com PosterPaperVignette no ESCURO — PROVADO (contract)

**Causa**: o shell do Início/Projetos hard-coded à vinheta de PAPEL CLARO
enquanto o tema activo é o ESCURO: folha quase-branca sob texto #FAF8F5
(contraste quase nulo), cartões escuros sobre papel, barras #0A0909
escuras sobre folha clara.

**Fix**: `LocalPosterVignette` (CompositionLocal) — `OvgTheme` fornece a
vinheta ESCURA quando darkTheme, a de PAPEL quando claro. TODOS os ecrãs
(Início/Projetos, Editor, Exportação) leem o fundo daí; Definições
continuam o papel (PosterLight); palco continua preto.

**Testes**: `ThemeVignetteContractTest` — provider do OvgTheme conforme o
tema; os 3 ecrãs leem o local; VARREDURA: nenhum .kt fora de ui/theme
menciona uma vinheta. Os contrastes texto↔fundo de cada tema sobre a
própria vinheta já estavam fixados no `WcagContrastTest` (os DOIS temas).

### 5. Crash «Cannot transition entry that is not in the back stack» — causa fechada; preview preto no fim — PROVADO (JVM)

**Causa do crash (análise do código; NÃO REPRODUZIDO em dispositivo — sem
emulador/device nesta sandbox)**: a saída do editor é ASSÍNCRONA
(`exitAndCleanup` grava em IO e só depois faz o pop) e durante essa
janela o BackHandler e a seta da top-bar continuam activos — um segundo
back (gesto duplo; seta+gesto; predictive back a re-despachar durante a
pop-exit transition de 180–220ms) disparava um SEGUNDO `popBackStack()`
contra a entrada que o primeiro pop já removia → a
IllegalStateException. As FOLHAS (todas ModalBottomSheet, incl.
Profundidade & câmara) nunca fazem pop — o back interno fecha a folha
(verificado; sem alterações precisas).

**Fix**: `ExitOnceGate` (puro) — `exitAndCleanup` admite EXACTAMENTE UMA
saída por sessão de edição (a segunda é ignorada e LOGADA); open()/
newProject() re-armam; E `backSafely()` no MainActivity — o pop de TODOS
os onBack embrulhado em runCatching (a belt-and-braces de qualquer
pop-rejeitado: log BACK_POP em vez de crash).

**Preview preto no fim**: o fim estacionava o playhead na posição TERMINAL
exacta — nessa posição muitos combos descodificador/surface não têm frame
decodificável e o palco (preto) fica às escuras (overlays escondidas pelo
draw-gate). `PlaybackEndPolicy` (puro): estacionar 12 ms ANTES do fim —
um frame real decodificável, sub-frame a 24/30/60fps (dentro de uma frame
mesmo a 60), dentro do limiar de 40ms do publisher; o replay-from-0 ao
premir play fica intacto (v0.3.0).

**Testes**: `ExitOnceGateTest` (gate 1×/re-arm/contratos de ligação +
backSafely em todos os onBack); `PlaybackEndPolicyTest` (epsilon
sub-frame, nunca negativo, sempre dentro, contratos de ambos os caminhos
de fim sem `seekTo(durationMs)` cru).

### 6. Nunca perder trabalho — PROVADO (JVM, ficheiros reais)

**Estado revisto**: autosave com debounce 500ms já cobria cada commit
(v0.2.3, crash-hardened) — mantido. Faltava:
- **versão anterior**: CADA save copia o ficheiro actual para
  `project.bak` antes do swap atómico — a geração anterior sobrevive
  sempre;
- **corrupção**: `project.json` corrompido fazia o projecto DESAPARECER
  silenciosamente (load→null). loadFrom cai agora para o `.bak` (a
  geração anterior é carregada; recuperação LOGADA); ambos corrompidos
  → null explícito (estado de erro visível, sem crash);
- **segundo plano**: ON_STOP do lifecycle da ACTIVITY (não da composição —
  não dispara em navegação in-app) grava JÁ via `saveNow()` — o autosave
  pendente deixa de ser perdível por morte do processo.

**Testes**: `ProjectRepositoryBackupTest` — 9 casos com ficheiros REAIS
(o repositório ganhou um construtor por directório; o de Context
mantém-se): .bak mantém a geração anterior; lag de exactamente 1
geração; corrompido→.bak; ambos corrompidos→null; o corrompido CONTINUA
na list(); delete limpa tudo; create sem .bak.

### 7. Desempenho — PROVADO (JVM; ver PERF.md)

- **Relatório**: corridas repetidas de FLAME_PERF (≤1/s enquanto a chama
  anima) e OVERLAY_DRAW (change-only) podiam ocupar TODO o tail de 300
  linhas — os eventos úteis saíam do cap. `compressRepeats` (puro): as
  corridas consecutivas do mesmo subsystem/stage[/op] colapsam para
  cabeça(2) + «×N omitted (t1→t2)» + última; o cap aplica DEPOIS — os
  úteis ficam. `DiagReportCompressTest` — 8 casos.
- **Chama**: `FlameRunPolicy` puro (JVM-testado) — Runtime só com
  suporte+animações; o relógio só com animações ON e lifecycle não-parado
  (ON_STOP congela; fora do ecrã a composição desaparece e a co-rotina
  cancela). `FlameRunPolicyTest` — 7 casos + contratos de ligação.
- **Efeitos**: «não reconstruir sem necessidade» JÁ garantido e provado
  pelos testes EXISTENTES: `ClipEffectSignatureTest` fixa que o playhead
  NÃO é input da assinatura (uma actualização de tempo nunca reconstrói a
  cadeia) e que editar overlays não a muda; o scrub adia o rebuild (gate
  isScrubbing) e o same-clip tem debounce de 300ms.

### 8. docs/PERF.md — PROVADO (documento)

CPU/GPU/descodificador/RAM por subsistema, o que JÁ é medido e como ler o
relatório (com a compactação nova), gargalos por ordem de risco, e o plano
DE PROXIES e CACHE — proposta SEM implementar (decisão do proprietário):
proxies 720p para edição com export nos originais; caches de frames de
scrub, bitmap de texto, fallback da chama, prefetch de miniaturas.

### 9. Gizmos de motor de jogo (texto e imagem) — PROVADO (JVM; visual NÃO TESTADO)

**O que estava**: knob de rotação com X desenhado, chip de apagar DENTRO do
rect, UMA pega de escala (canto inferior-direito), move por drag do corpo,
zonas 24dp.

**O que ficou**: `GizmoGeometry` puro decide tudo —
- seta horizontal VERMELHA (bloqueia o eixo X da camada) + seta vertical
  VERDE (bloqueia o Y) + drag LIVRE no corpo;
- rotação: arco/anel com SETA CURVA (nunca um X) acima da seta verde;
- 4 CANTOS proporcionais (escala uniforme, clamp partilhado 0.05–1.6);
- APAGAR: chip SEPARADO em diagonal fora do canto NE (o único X);
- zonas de toque **48dp** em TODAS as pegas, sobre hastes FORA do rect —
  uma camada MINÚSCULA continua a mostrar/atingir todas as pegas;
- hit-test e desenho usam AS MESMAS posições (o que se vê é o que se
  toca);
- SELECCIONAR não encolhe o preview: o TransformQuickPanel passou a
  SOBREPOR a borda inferior do palco;
- os gizmos aparecem ao tocar a camada no preview OU a barra na timeline
  (selecção partilhada);
- o gesto escreve o MODELO partilhado (OverlayTransform) — o mesmo que o
  preview e o export avaliam (paridade fixada em
  `OverlayExportParityTest`).

**Testes**: `GizmoGeometryTest` (16 — zonas 48dp, camada 4×4, eixos que
seguem a rotação 90°/45°, resize proporcional+clamps); 
`GizmoGestureModelTest` (6 — escreve SÓ x/SÓ y, domínio do modelo,
acumulação de rotação, contratos de ligação).

### 10. Gizmos para CLIPS — PROPOSTA (docs/GIZMOS-CLIPS.md, sem implementar)

O caminho: os gizmos escrevem os campos da CÂMARA (cuja matemática de
aplicação já é ÚNICA preview/export — paridade por construção); a
GizmoGeometry do ponto 9 serve como está; as diferenças a resolver
explicitadas (sinal do pan gizmo↔câmara, clamp sem bordas pretas,
rotação, transições de 2 clips, câmara por-clip vs projecto).

---

## NÃO TESTADO (honesto — sem dispositivo/emulador na sandbox)

- **Tudo o que é runtime-Android**: o gesto físico do PAN no dedo real
  (a matemática e a ligação são testadas; o pointerInput em dispositivo
  é o checklist), o desenho real dos gizmos (zonas/cores/arcos), o
  predictive back REAL a disparar dois pops (a causa foi fechada por
  análise + guardas provados; o crash em si NÃO REPRODUZIDO aqui), o
  fim-do-vídeo preto em aparelho real (o epsilon é defensivo + testado
  puro), a chama AGSL em driver real, o ON_STOP em background real, e o
  comportamento do MediaExtractor/MediaCodecList por aparelho.
- **Exportação Transformer real** (não corre em JVM) — as validações
  puras têm testes; o pipeline real é o checklist de telemóvel.

## Checklist do telemóvel (novo)

1. Arrastar a timeline em TODOS os sítios (régua, sobre clips, vazio) — o
   tempo anda ao contrário do dedo, o preview congela e segue com um
   seek no fim; as pegas continuam a ganhar.
2. Tocar a borda de uma barra NÃO seleccionada e arrastar — selecciona e
   move a TAPE, nunca encurta; só depois de seleccionada é que as pegas
   cortam.
3. Cabeçalhos: VID/SOM/TEX/IMA na ordem das linhas (áudio antes das
   lanes; TEX e IMA nas suas próprias linhas).
4. Início/Projetos escuros (fundo radial escuro, texto claro); Definições
   em papel; Editor/Export escuro — os dois temas sem folha clara no
   escuro.
5. Back duplo rápido no editor (gesto+seta) — sai UMA vez, sem crash;
   folhas (Profundidade & câmara): back fecha a folha. Fim do vídeo: o
   preview mostra o último frame (não fica preto); play → recomeça.
6. Editar, passar para background, matar a app, reabrir — o trabalho
   está lá; corromper o project.json à mão → o projecto AINDA abre (do
   .bak, linha PROJECT_CORRUPT_RECOVERED no diagnóstico).
7. Diagnóstico: corridas FLAME_PERF compactadas «×N omitted» em vez de
   300 linhas iguais; a chama para em background.
8. Seleccionar uma camada de texto: o palco NÃO encolhe (painel
   sobreposto à base); as pegas: seta vermelha só X, verde só Y, 4
   cantos, arco de rotação (não X), chip de apagar separado — zonas
   largas (48dp) mesmo numa camada pequena.
