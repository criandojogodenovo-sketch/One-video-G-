# PERF — Flame Editor v0.12.1 (RONDA 4, PONTO 8)

O que corre em CPU, GPU, descodificador e RAM; o que JÁ é medido; e o plano
de **proxies e cache** (proposta, SEM implementar — decisão do proprietário).

---

## 1. Mapa de execução por subsistema

### GPU

| O quê | Quando | Notas |
|---|---|---|
| Shader da chama (AGSL `RuntimeShader`) | Início, API 33+, animações ON | Um shader, zero alocações por frame; um `drawRect` por frame |
| Efeitos de clip GL (Media3 `GlShaderProgram`) | Preview e EXPORT | Blur, sharpen, vignette, curvas, transições — o MESMO programa GL nos dois domínios |
| Render do frame (composição Media3) | Preview (SurfaceView) e export | O pipeline do Transformer |

O fallback CPU (pré-33, animações OFF, falha de compilação) avalia o MESMO
shader da chama UMA vez (t=1.7) em bitmap — custo CPU pontual, não por frame.

### Descodificador (MediaCodec, hardware por omissão)

| O quê | Quando |
|---|---|
| Decode de vídeo do clip activo | Preview (ExoPlayer) e export (Transformer) |
| Decode de áudio | Preview (ExoPlayer AudioTrack) e export |
| Encode de vídeo+áudio | EXPORT (MediaCodec → H.264/H.265 conforme o pedido) |

O preview usa um player por clip (janela source) — nunca decodifica o
projecto inteiro; a troca de clip faz `setMediaItem` com posição inicial.
`RECREATE_PLAYER` (PreviewRebuildPolicy) só depois de 2,5 s em BUFFERING.

### CPU

| O quê | Quando | Custo |
|---|---|---|
| Miniaturas (timeline + home) | Import/split/restore (async, IO) | Uma vez por geração de clip |
| Render de texto→bitmap (OverlayBitmapRenderer) | Edição de texto/estilo, export | Por mudança de conteúdo (não por frame) |
| Fallback estático da chama | Pré-33 / animações OFF | 1× por composição |
| Serialização do projecto (JSON) | Autosave debounce 500 ms, ON_STOP, exit | Milissegundos; .bak = 1 cópia extra |
| Diagnóstico | Sempre que ENABLED | Fila RAM 256, writer dedicado, disco ≤ 2 MB |
| TransformQuickPanel/avaliação de keyframes | Preview + export | Puro, por frame — aritmética simples |

### RAM (limites actuais, todos bornados)

- Cache de miniaturas do ViewModel: LRU bornado ( ViewModel ).
- FLAME_PERF: janela de 240 frames ([FlameMetrics]).
- Diagnóstico: fila 256 eventos; disco 1 MB/ficheiro × 2 gerações ≈ 2 MB.
- Player + decoder: 1 clip activo (não o projecto todo).
- Undo/redo: stack de snapshots `OvgProject` em RAM ([UndoRedoManager]).
- Overlay bitmaps: por overlay visível no playhead.

---

## 2. O que JÁ é medido (e como ler)

| Sinal | Frequência | Onde aparece |
|---|---|---|
| `FLAME_PERF` (frames=N avgMs=X maxMs=Y) | ≤ 1/s de wall time | Relatório de diagnóstico |
| `EFFECT_ATTACH` (elapsedMs) | 1× por build de efeitos | Relatório |
| `ACTIVATION` (overlays activos no seek) | 1× por seek/troca de clip | Relatório |
| `SCRUB_START/SCRUB_END` (com coordenadas) | 1× por gesto | Relatório |
| `OVERLAY_DRAW` | change-only (gate por assinatura) | Relatório |
| `BUFFERING` → `RECREATE_PLAYER` | quando ocorre | Relatório |

v0.12.1 (RONDA 4, PONTO 7): o relatório COMPACTA corridas repetidas de
FLAME_PERF/OVERLAY_DRAW ([DiagReportBuilder.compressRepeats]) — cabeça +
marcador ×N + última linha; as linhas úteis deixaram de ser empurradas
para fora do cap de 300 pelo spam métrico.

Medições LOCAIS (sandbox, sem device — para contexto apenas): build
`assembleRelease` ≈ 3 min (JDK17, SDK34); suíte 768+ testes ≈ 1 min.
**Medições no device**: pendentes — o checklist abaixo.

---

## 3. Gargalos conhecidos (ordem de risco)

1. **Troca de clip no scrub rápido** — decoder re-prepare por clip
   (mitigado: rebuild deferido durante scrub; 1 seek no endScrub).
2. **Efeitos GL por clip** — attach-before-prepare por clip trocado
   (mitigado: assinatura sem playhead; debounce 300 ms same-clip).
3. **Miniaturas 4K** — decode full-res por miniatura no import (candidato
   a proxy/scale, ver §5).
4. **ExoPlayer em BUFFERING prolongado** — recria o player com efeitos
   (PreviewRebuildPolicy, 2,5 s) — janela de UX, não de CPU.

---

## 4. Plano de PROXIES (proposta — sem implementar)

Objectivo: editar 4K/2K com a fluidez de 720p; o EXPORT usa sempre os
ORIGINAIS (a qualidade final nunca baixa).

1. **Formato**: 1280×720 (lado curto), H.264 ~8 Mbps VBR, sem áudio
   (o áudio já é leve) — `Transformer` offline, uma vez por import.
2. **Momento**: no fim do IMPORT (async, barra de progresso opcional);
   re-gerar só se o original mudar (hash+size).
3. **Localização**: `files/proxies/<clipId>.mp4` — apagáveis a qualquer
   momento (regeneráveis); cap total (ex. 2 GB, LRU por projecto antigo).
4. **Uso**: o preview/palco carrega o proxy (a janela de trim mapeia pela
   escala de tempo — MESMA duração, codecs distintos); o EXPORT e a
   miniatura de alta resolução continuam nos originais.
5. **Toggle**: Definições → «Modo leve» (default ON para ≥ 1080p sources,
   OFF se o aparelho decodifica bem — `MediaCodecList`).
6. **Riscos**: trim fino em proxy (frame menos exacto) → no commit do
   trim, re-snap ao original (o trim JÁ mapeia ao source).

## 5. Plano de CACHE (proposta — sem implementar)

1. **Cache de frames para scrub** (LRU ~24 frames, ± 2 s à volta do
   playhead): evita re-decode no vaivém do scrub.
2. **Cache de bitmap de texto** por (overlayId, estilo, escala): o
   render de texto só re-corre quando o CONTEÚDO muda (hoje: por mudança
   de conteúdo também — formalizar como cache explícita).
3. **Cache do fallback da chama** por resolução (o bitmap estático é
   gerado 1× por composição — guardar por (w,h) evita regenerar em
   rotações de ecrã).
4. **Prefetch de miniaturas** ± 2 s à volta do playhead (a janela visível
   já é composta por células; o prefetch esconde a latência do decode).

---

## 6. Checklist de medição no device (quando houver aparelho)

1. FLAME_PERF em driver real (avg/max de frame) com o herói animado 60 s.
2. Scrub 60 s de um projecto 3 clips + overlay de texto: linhas
   SCRUB_START/END, EFFECT_ATTACH count (deve ser ≈ clips visitados).
3. Import de um clip 4K: tempo de miniaturas (THUMB_* no relatório).
4. Export 1080p 30 s com 1 efeito: EFFECT_ATTACH + duratório do artefacto.
5. Memória: dumpsys meminfo antes/depois de 10 min de edição.
6. Background/foreground 20×: chama parada (zero linhas FLAME_PERF em
   background) e project.bak intacto após cada ciclo.

---

## 7. RONDA 5 (PONTO 9) — Travagens e chama: o que foi medido, como o shader corre, o que foi corrigido

> **Sem aparelho nesta sandbox** — os números de telemóvel são **NÃO TESTADO**.
> O que está PROVADO (JVM): a aritmética pura dos medidores, os contratos de
> fonte de cada gancho e **uma medição real** do fallback CPU (abaixo).

### 7.1 Como o shader da chama corre

1. `FlameEffect` decide o caminho (`FlameRunPolicy`): **API 33+ E animações
   ligadas** → chama AO VIVO; tudo o resto (pré-33, animações desligadas,
   falha de compilação) → **fallback ESTÁTICO** (o mesmo shader avaliado
   uma vez a t = 1,7 s).
2. **Chama ao vivo (AGSL)**: `RuntimeShader(FlameShader.AGSL_SOURCE)` — o
   construtor faz o parse do AGSL e a compilação para SkSL **na CPU** (é o
   `ctorMs` do evento `FLAME_SHADER`). O Skia só constrói o **programa GPU
   (SkSL → GLSL → driver)** quando o pincel é desenhado pela primeira vez —
   esse custo cai no **primeiro frame desenhado** (`firstDrawMs` do mesmo
   evento). Depois disso cada frame é: `setFloatUniform(u_time)` +
   `setFloatUniform(u_res)` + um `drawRect` com o `ShaderBrush` — zero
   alocações, uma recomposição de **desenho** apenas (o `time` só é lido na
   fase de desenho; o `remember` guarda o shader — não há recompilação por
   frame nem por recomposição).
3. **Custo por frame = pixels do cartão × trabalho por pixel**: o shader
   avalia `fbm` (5 oitavas de `noise`, cada uma 4 `hash`) **três vezes**
   (w.x, w.y, n) + 14 brasas = **60 `hash` por pixel**. Um cartão herói de
   360×520 dp a densidade 2,75 ≈ 990×1430 px = 1,4 M de pixels → **~85 M
   avaliações de `hash` por frame**. O evento `FLAME_SHADER` traz
   `cardPx` e `hashesPerFrame` do aparelho — é o número a comparar com o
   `FLAME_PERF` (avg/max do frame).
4. **Fallback estático (CPU)**: `FlameFallbackRenderer` avalia o mesmo
   math em 480×960 px **na CPU** (porta 1:1 do shader, `FlameMathTest`).

### 7.2 O que foi MEDIDO aqui (JVM desta sandbox, Xeon, JIT quente)

| Medição | Antes | Depois |
|---|---|---|
| Render completo do fallback (480×960 px) | **841 ms** | **480 ms** (−43%) |
| Alocações por render | ~460 800 `FloatArray` (evaluate) + 1,8 M (mixes de cor) | **1** array de 4 floats |
| Renderizações por sessão | **1 por cada composição do fallback** (arranque + cada regresso ao Início + API 33 com animações OFF) | **1 por processo** (cache) |

Num telemóvel de gama média (ARM, ART) o custo por thread é tipicamente 2–4×
o deste Xeon: **~1–3 s de CPU** por render, durante os quais o cartão herói
mostra só o fundo quente — e, antes da cache, **a cada regresso ao Início**.
O ganho de GC (milhões de pequenas alocações fora da UI thread) também
reduz pausas de GC sentidas na UI thread.

### 7.3 Causa PROVADA e corrigida

O KDoc do `FlameFallbackRenderer` dizia «cached in-memory» e o código **não
tinha cache** (grep: nenhuma) — `render()` era chamado em cada
`LaunchedEffect(Unit)` do `FlameFallback`. **Fix**: cache do bitmap (um por
processo, `invalidateCache()` para testes), `evaluateInto` sem alocação por
pixel, gradiente de calor em escalares (mesmo math — `FlameMathTest` continua
verde e `evaluate == evaluateInto` está fixado em `PerfProbeTest`).

Nenhuma outra causa foi «corrigida» sem medição em aparelho (regra do
proprietário: **só causas provadas**).

### 7.4 Ganchos de medição (todos no relatório de diagnóstico)

| Evento | Onde | Campos |
|---|---|---|
| `STARTUP_PROJECTS` | `AppStartup` — primeira layout do Início | `sinceProcessMs`, `sinceActivityMs`, `band` (FAST < 1,5 s · ACCEPTABLE < 2,5 s · SLOW < 5 s · VERY_SLOW) |
| `FLAME_SHADER` | `FlameEffect` | `ctorMs` (AGSL→SkSL na CPU), `firstDrawMs` (composição → primeiro desenho, inclui o programa GPU), `cardPx`, `hashesPerFrame`, `api` |
| `FLAME_FALLBACK` | `FlameFallbackRenderer` | `ms` do render CPU, `px` |
| `FLAME_PERF` | `FlameEffect` (1×/s) | frames, avg, max (já existia) |
| `FRAME_SLOW` | `FramePacingMonitor` (Choreographer, janela de 3 s) | `screen` (home/editor/export/settings), `anim` (chama ON/OFF), frames, avg, **slow ≥ 20 ms**, **frozen ≥ 32 ms**, max |
| `SCRUB_PERF` | TimelineStrip (pan) | `ms`, `events`, `zoom`, `how` (end/cancel) |
| `GIZMO_PERF` | OverlayCanvas (gesto) | `mode`, `ms`, `moves` |
| `SHEET_OPEN` | ToolSheet | `tool`, `sinceRequestMs`, `sinceComposeMs` |
| `importMs` | `VIDEO_IMPORT` / `AUDIO_IMPORT` concluídos | duração do import |

### 7.5 Checklist de medição no telemóvel (NÃO TESTADO aqui)

1. Arranque a frio (processo morto) → Início: ler `STARTUP_PROJECTS`
   (`sinceProcessMs`) — alvo < 1,5 s; repetir 3× (a 1.ª inclui o fallback).
2. API 33+: `FLAME_SHADER` → `ctorMs` e `firstDrawMs`; `FLAME_PERF` durante
   10 s de chama animada; depois **Definições → Animações OFF** e repetir —
   comparar `FRAME_SLOW` com `anim=true` vs `anim=false`.
3. Pré-33 (ou animações OFF): `FLAME_FALLBACK` → `ms` do render; navegar
   Início → Definições → voltar: **não pode** haver 2.º `FLAME_FALLBACK`.
4. Editor: arrastar a timeline 3× (`SCRUB_PERF`), arrastar uma pega
   (`GIZMO_PERF`), abrir 3 folhas (`SHEET_OPEN`), importar um vídeo e um
   áudio (`importMs`); durante cada gesto ler `FRAME_SLOW` (`screen=editor`).
