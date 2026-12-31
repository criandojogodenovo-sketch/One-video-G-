# AUDIT v0.11.1 — ronda de BUGS 1–8

Base: `feat/flame-poster-ui` (v0.11.0, versionCode 32). Entrega:
`bugfix/flame-ronda-1` → PR #33 (base feat/flame-poster-ui, **SEM MERGE**).
Um commit por bug. versionCode **33**, versionName **0.11.1**.

Suíte: `testReleaseUnitTest` **722 testes / 0 falhas** (685 na base + 37 novos
— nenhum teste enfraquecido ou removido). CI: workflow «Android Release APK»
(testes → APK assinado → verificação apksigner → artefacto). Sem dependências
novas (a única API nova usada — `WindowCompat` — é do `androidx.core` já
existente). Nenhuma função removida (`ScrubRuler` perdeu dois PARÂMETROS
que já não usava; todas as funções mantêm-se).

---

## Causa de cada bug (o que estava errado no código)

### BUG 1 — Contraste: exportação com texto invisível; barra de estado branca sobre branco

**Exportação**: `ExportScreen` segue o tema ESCURO (MainActivity `PosterDark`)
mas o seu `Column` raiz nunca pintava o fundo — o ecrã ficava sobre a janela
clara do tema XML (`ovg_window_background = #FAF8F5`) e TODO o texto claro
(`onSurface #FAF8F5`) era invisível (claro sobre claro). O editor escapava
porque pinta `PosterEditorVignette`; a exportação foi criada sem o fundo.
**Fix**: `.background(PosterEditorVignette)` na raiz.

**Barra de estado**: `SystemBarsColor` só definia a COR das barras, nunca a
APARIÊNCIA dos ícones. O tema `Theme.AppCompat.DayNight` não define
`windowLightStatusBar`, por isso os ícones são BRANCOS por omissão —
invisíveis sobre o papel. **Fix**: regra pura `systemBarIconsAreDark`
(luminância ≥ 0.5 → ícones escuros) aplicada às barras de estado E navegação
via `WindowCompat`, restaurada no dispose.

**Revisão dos restantes ecrãs/folhas/diálogos**: Projetos/Editor já pintavam
as vinheta; Ajustes usa `background = papel` (tinta sobre papel, correto);
folhas `ModalBottomSheet` herdam `surfaceContainerLow` escuro no editor;
diálogos usam `surface + outline` do esquema. Contraste travado por
`WcagContrastTest` (pré-existente, verde).

### BUG 2 — Botões secundários: a sombra aparece através do fundo

`PosterSecondaryButton` tem face TRANSPARENTE por desenho (cartaz: contorno
1dp, sem preenchimento) mas desenhava o MESMO rectângulo de sombra sólida
deslocado do primário — e nunca chamava `.background(container)` — a sombra
via-se INTEIRA através da face. **Fix**: a sombra é o L fora da face
(`secondaryShadowRects`, pura: tira direita + tira baixo, disjuntas), a
esvanecer com o assentar da premição; o `container` (se opaco) é pintado
depois da sombra.

### BUG 3 — Clips curtos sobrepõem rótulos e pegas; várias pistas confundem-se

(a) O bloco de um clip tinha um chão FIXO de 56dp — um clip sub-segundo
ocupa ~30dp reais → blocos vizinhos ERAM desenhados uns sobre os outros
(rótulos/pegas sobre as miniaturas do vizinho). (b) As barras de
áudio/overlay desenhavam pegas de 24dp e um rótulo completo sobre barras de
poucos dp. (c) No esquema cartaz `tertiary == primary == #F23A12` — as
barras de ÁUDIO e as de OVERLAY tinham exactamente a mesma cor.
**Fix** (`TimelineViewMath`, puro): blocos à largura VERDADEIRA (chão de
12dp); pegas que ENCOLHEM para caber; rótulo DEGRADA (completo ≥96dp /
duração ≥34dp / escondido); barras com pegas que cabem e rótulo ≥48dp;
áudio à família NEUTRA (secondary) — pistas distinguíveis: vídeo =
miniaturas, áudio = cinza + nota musical, overlays = laranja + ícone.

### BUG 4 — Arrastar na timeline deve mover tempo e preview, cursor fixo ao centro

O scrub só funcionava na RÉGUA (26dp de altura — ~12% da área) com mapeamento
ABSOLUTO da posição do dedo; arrastar sobre os clips não movia o tempo (o
gesto virava o scroll horizontal da `horizontalScroll`). **Fix**: modelo de
cursor fixo — o scroll horizontal desaparece; o conteúdo está SEMPRE
posicionado com o playhead ao CENTRO da viewport (`contentPanPx`, puro) e a
linha do playhead desenha-se UMA vez ao centro. Um detector de arrasto no
contentor apanha QUALQUER gesto que os filhos não consumam (régua, corpo dos
clips, espaço vazio) e faz scrub por DELTA (a fita segue o dedo, o tempo sob
o cursor fixo anda ao contrário) pelo protocolo do ViewModel
(beginScrub/scrubTo/endScrub → um seek no fim). Zoom, pegas, handles,
selecção e scroll vertical das pistas ficam intactos (os filhos consomem os
gestos primeiro). A régua perde o detector de arrasto absoluto (lutaria com
o pan do conteúdo); o toque absoluto mantém-se. O auto-follow do playhead
desaparece — está sempre ao centro.

### BUG 5 — Travagens: reconstruir player/efeitos no scrub e troca de clip; OVERLAY_DRAW por fotograma

**Rebuilds no scrub**: durante o arrasto o playhead cruza clips livremente e
CADA mudança de `currentClip` relançava DOIS efeitos — o de efeitos
(`setVideoEffects` + re-prepare) e o de media-load (`setMediaItem` +
`prepare`): N prepares por gesto, o decoder afogava-se. **Fix**: ambos
devolvem cedo enquanto `state.isScrubbing` (e a chave inclui o flag para o
relançamento único no `endScrub`) — o scrub NÃO toca no player; o
`endScrub()` carrega UMA vez o clip final.

**OVERLAY_DRAW por fotograma**: a assinatura de gatilho v0.9.4 incluía os
valores AVALIADOS pelo playhead (x, y, escala, rotação, opacidade, box) —
um overlay ANIMADO re-avalia-os a cada fotograma, logo cada fotograma tinha
um NOVO sig e gravava um registo. **Fix**: a assinatura passa a ser o estado
ESTÁTICO (id + kind + conteúdo — o conteúdo mantém a evidência de decodes
assíncronos e edições de texto/estilo): zero re-gatilhos por fotograma; o
payload registado mantém os valores avaliados capturados no momento do log.

### BUG 6 — Crash crash-03591337: investigar; relatório com o último crash no topo

**Investigação**: o id é um op id do registo de crash
(`OpRegistry.newOpId("crash", uptimeMillis())` — `writeCrashNow`). O registo
PERSISTE (evento `ERROR | crash | UNCAUGHT` com TODAS as causas + stack
completo, v0.10.1 PARTE 4), mas o relatório só o mostrava (a) enterrado no
tail cronológico de 300 linhas — ou CORTADO FORA se ~300 eventos se
seguissem — e (b) ausente de «Recent operations» até ao restart-replay,
porque `writeCrashNow` escrevia no store SEM registar a operação no
registry. O STACK do crash-03591337 não existe no repositório (é um registo
do aparelho) → a causa exacta do crash é **NÃO REPRODUZÍVEL** aqui; o que é
corrigido é a VISIBILIDADE: qualquer crash futuro sai completo e no topo.
**Fix**: `DiagLogStore.lastCrashLine()` (scan limitado do mesmo tail);
secção «--- Last crash (most recent crash record) ---» no TOPO do relatório
(antes do estado de exportação e do tail); `writeCrashNow` também regista a
op no registry (RAM, sem IO extra no processo a morrer).

### BUG 7 — Texto redimensionado junta-se numa linha

A largura de EMBRULHO do bloco de texto era FIXA (1728×0.98 = 1693.44px
canónicos) qualquer que fosse a fonte. Ao redimensionar (slider de tamanho)
o MESMO texto re-embrulhava no MESMO orçamento de píxeis com a fonte nova:
ao ENCOLHER as linhas juntavam-se numa só (o aspecto do bloco saltava e o
slider sobre-encolhia o texto — ~r² em vez de r). **Fix**: a base de wrap
passa PROPORCIONAL À FONTE (`wrapBasisPx` — no tamanho por omissão 0.07 é
EXACTAMENTE o valor legado; zero mudança para projectos nesse tamanho): o
embrulho greedy é invariante sob redimensionamento, o aspecto fica constante
e o redimensionar escala o bloco uniformemente (como o punho do canto).
Preview e export partilham por construção (ambos passam por
`textMetrics`/`renderTextBlock`).

### BUG 8 — Vídeo parece encurtado ao editar (timeline/preview/export)

O preview prepara cada clip como `MediaItem` CLIPPED e aplica a velocidade
como PARÂMETRO de playback — as posições do player andam o domínio SOURCE
da janela. Mas o threshold de fim de clip do publisher e os clamps dos seeks
usavam a duração OUTPUT (`effectiveDurationMs`): a 2× o threshold disparava
a METADE da janela (o clip saltava cedo — «encurtado»); a 0.5× o threshold
ficava ALÉM do item, o `STATE_ENDED` ganhava e a reprodução PARAVA a meio
do projecto; um seek para a 2ª metade de um clip acelerado ficava preso no
meio. **Fix**: `PlaybackDomains` (puro) — a janela SOURCE é o domínio do
player em qualquer velocidade (ramps incluídos). Durações concordam:
timeline == export somam as pegadas OUTPUT (`outputDurationMs`, travado por
`CompositionFactoryTest`); o preview percorre a janela SOURCE inteira de
cada clip.

---

## Checklist do telemóvel (a verificar no dispositivo)

1. **BUG 1**: Exportação com fundo escuro legível (todo o texto); ícones da
   barra de estado ESCUROS nos ecrãs claros e CLAROS no editor/exportação.
2. **BUG 2**: Botões secundários sem rectângulo de sombra através da face
   (Ajustes/Diagnóstico/Exportação); premir continua a «assentar».
3. **BUG 3**: projecto com clips <1s: blocos vizinhos SEM sobreposição;
   rótulos legíveis ou ausentes (nunca cortados a meio); pegas do clip
   seleccionado não se sobrepõem; barras de áudio cinza vs overlays laranja.
4. **BUG 4**: arrastar SOBRE um clip/régua/espaço vazio move o tempo e o
   preview, com a linha do playhead FIXA ao centro; zoom, pegas, handles,
   selecção e scroll vertical das pistas intactos.
5. **BUG 5**: scrub longo sobre vários clips sem travagens (sem
   re-prepares por fronteira — ver SCRUB_START/SCRUB_END no relatório);
   log sem enchente de OVERLAY_DRAW durante a reprodução de texto animado.
6. **BUG 6**: reproduzir um crash (qualquer excepção) com diagnósticos
   ligado → «Copiar relatório» → secção «Last crash» NO TOPO com o stack
   completo e o id crash-…; «Recent operations» lista o crash.
7. **BUG 7**: texto multi-linha → slider de tamanho para baixo/cima: as
   linhas MANTÊM-SE (não se juntam); o bloco escala uniformemente.
8. **BUG 8**: clip a 2× → reproduz até ao fim (sem salto antecipado para o
   clip seguinte); clip a 0.5× → a reprodução CONTINUA para os clips
   seguintes (não pára); a duração «Total» da timeline = duração exportada.

## NÃO REPRODUZIDO / NÃO TESTADO (honestidade da ronda)

- **NÃO REPRODUZIDO**: o stack do crash-03591337 (registo que só existe no
  aparelho do proprietário; não está no repositório). O id confirma-se como
  op id do caminho de crash; a correção é a visibilidade do último crash no
  topo do relatório + registo no registry.
- **NÃO TESTADO em dispositivo (sandbox sem emulador/device)**: todo o
  visual/táctil — fundo da exportação, ícones das barras, sombra do
  secundário, geometria dos blocos, cor das pistas, o gesto de arrasto com
  cursor ao centro e o comportamento real do player no scrub. Cada correção
  tem a sua parte pura JVM-testada (regras de cor, rectângulos da sombra,
  geometria de pegas/rótulos/pan, porta OVERLAY_DRAW, relatório, wrap,
  domínios do player); a interação táctil/GL fica para o checklist acima.
- **NÃO TESTADO em JVM**: as portas `isScrubbing` dos dois efeitos do
  PreviewStage são cablagem de efeitos Compose (a parte pura testada é a
  porta OVERLAY_DRAW e o protocolo scrub pré-existente). Ecrãs de
  exportação/signing assinado verificado apenas no CI (localmente o APK é
  não assinado — a keystore só existe nos segredos do CI).
