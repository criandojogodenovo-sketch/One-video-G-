# AUDIT v0.12.2 — RONDA 5 (10 pontos, causa/fix/teste por ponto, PROVADO vs NÃO TESTADO, checklist de telemóvel)

Base: `feat/flame-interface-v0.12.0` (PR #34, 12b1bb8, versionCode 36).
Entrega: **mesma branch** (PR #34, **SEM MERGE**) — 10 commits, UM POR PONTO,
mais os commits de versão/documentação. versionCode **37**, versionName
**0.12.2** (CI: `APP_VERSION 0.12.2`). CI **verde** no HEAD da branch
(`Android Release APK`: testes, APK assinado, verificação da assinatura);
os 10 commits dos pontos compilam cada um por si (verificados um a um).

Suíte: `testReleaseUnitTest` **969 testes / 0 falhas** (848 na base + 121
novos; **nenhum teste removido**; 1 ficheiro de teste existente alterado —
`GizmoGeometryTest`, ver PONTO 2).

REGRAS cumpridas: sem dependências novas (só os artifacts que já estavam no
`libs.versions.toml`; as ferramentas Python em `tools/` são scripts de
geração, não dependências da app); nenhuma função removida (o esquema claro e
o wrapper `PosterLight` mantêm-se; `typefaceFor`, `fromId`, os helpers antigos
dos gizmos, o `renderUncached` do fallback — tudo existe); sem testes
enfraquecidos.

Ambiente: a sandbox **não tem telemóvel nem emulador** — tudo o que é
runtime-Android está marcado **NÃO TESTADO**; o que é aritmética pura, ficheiros
reais e contratos de fonte está **PROVADO (JVM)**. O Maven Central responde 429
a partir desta sandbox — a compilação local usou um espelho (só local; o
projecto não mudou).

---

## PONTO a PONTO

### 1. VÍDEO ENCURTADO — PROVADO (JVM + contrato de fonte)

**Causa**: a `Column` de conteúdo da `TimelineStrip` era medida com a largura
MÁXIMA do viewport e `Modifier.width(w)` honra os limites recebidos — régua,
pista de vídeo e faixas eram cortadas à largura do telemóvel. Um projecto de
5 min (ou qualquer zoom alto) ficava com um stub do tamanho do ecrã: o vídeo
parecia ENCURTADO e nada deslizava sob o playhead.

**Fix**: `wrapContentWidth(unbounded = true)` no conteúdo (mede sem largura
máxima); o viewport recorta (`clipToBounds`); régua, pista de vídeo e TODAS as
faixas medem a mesma largura real — `TimelineViewMath.contentWidthPx` (pura);
as faixas deixam de ser `fillMaxWidth()`.

**Testes**: `TimelineContentWidthTest` (8) — 30 s e 5 min em TODOS os zooms (a
escada dos botões ×1,4 e uma varredura de 0,5 a 6,0 de 0,1 em 0,1) a 3
densidades; a largura real é a da definição da escala; o clamp antigo cortava;
o conteúdo desliza sob o cursor fixo até aos dois extremos.
`TimelineRealWidthContractTest` (5) — contrato de fonte.

### 2. GIZMOS — PROVADO (JVM + contrato de fonte); visual NÃO TESTADO

**Causas (provadas no código)**: (1) `zoneAt` testava as PEGAS primeiro — num
texto pequeno (37×60 px, 65×27 px) as zonas de 48dp cobriam a caixa inteira e
um arrasto simples rodava/apagava/REDIMENSIONAVA; (2) o redimensionar aplicava
a razão ao valor CORRENTE a cada evento — compunha (Π(distᵢ/início) em vez de
distₙ/início): qualquer arrasto para fora saltava para a escala máxima em
poucos frames; a rotação corria n× mais depressa que o dedo; (3) o chrome era
um Canvas sem recorte sobre a barra superior e, fora da caixa de conteúdo, as
pegas não respondiam ao toque (desenho ≠ toque).

**Fix**: toque DENTRO do conteúdo → move SEMPRE (antes de qualquer pega);
MOLDURA mínima de 96dp (`frameHalfExtents`) com as pegas fora do conteúdo — os 4
cantos a 96dp (zonas de 48dp sem se sobreporem); desenho e toque usam a MESMA
moldura; SELECÇÃO mínima de 48dp; `resizeTransform`/`rotateTransform` — forma
fechada a partir do INÍCIO do gesto (sem saltos); o `OverlayLayer` passa a ser
o PALCO (gesto + chrome, recortado ao palco — nada sobre a barra superior), o
conteúdo mantém a sua caixa no `contentOrigin`.

**Testes**: `GizmoFrameTest` (11 — caixas 37×60 e 65×27 px a 3 densidades: o
interior move sempre; a regra ANTIGA classificava o centro como resize;
moldura 96dp; todas as pegas fora do conteúdo e atingidas onde são desenhadas;
selecção 48dp; contrato desenho = toque) e `GizmoGestureMathTest` (11 — N
eventos = forma fechada; dedo a voltar restaura; a regra antiga compounha —
oráculo RED; contratos do gesto/palco). **`GizmoGeometryTest` existente**: 5
asserções cujas COORDENADAS de toque seguiram a moldura de 96dp (a cabeça da
seta vertical, o botão de rodar e, na camada de 4×4 px, a seta X, a seta Y e o
botão de rodar) — a EXPECTATIVA de cada uma mantém-se (a mesma pega), nenhuma
removida nem enfraquecida; justificado no próprio teste.

### 3. Preview grande — PROVADO (JVM + contrato de fonte); visual NÃO TESTADO

**Causa**: o chrome fixo por baixo do palco (≈ 420–474 dp recolhido, com a
timeline FIXA de 220 dp e a grelha de ferramentas 3×2) mais o limite antigo
(`janela − 212 dp`) deixavam o preview com ~26–34% da janela num telefone de
640–720 dp (160 dp = 25% no limite, a 640 dp) e o painel da camada ainda
cobria o próprio preview.

**Fix** (`EditorLayout`, puro): o chrome fica limitado a 60% da janela menos a
barra superior — o palco recebe ≥ 40% por construção; ferramentas NUMA fila
com scroll (era grelha 3×2); timeline compacta (a altura das linhas que o
projecto tem, teto de 170dp — só vídeo: 90dp, eram 220dp); painel da camada
FORA do preview, no chrome entre o palco e o transporte.

**Testes**: `EditorLayoutTest` (10 — ≥ 40% em janelas de 640 a 960dp com qualquer
chrome; o limite antigo dava 160dp a 640dp — agora 256dp; timeline 90/158/170;
chrome compacto cabe no limite a partir de 780dp; a 720dp desliza pouco e o
palco mantém 40%; painel da camada fora do preview; ferramentas numa linha)
+ contrato de fonte.

### 4. Rótulo TEX/IMA — PROVADO (JVM + contrato de fonte)

**Causas**: (1) o corpo recolhe as linhas de VÍDEO e ÁUDIO quando a pista é
ocultada, mas o cabeçalho mantinha VID/SOM — ao ocultar qualquer delas, os
rótulos abaixo deslizavam para as linhas ERRADAS; (2) com o corpo mais alto do
que a faixa, as pistas deslizavam sob um cabeçalho FIXO.

**Fix**: `timelineTrackHeads(project, hiddenTracks)` segue as MESMAS regras do
corpo; cada rótulo é UMA célula sobre todas as faixas do seu tipo; o cabeçalho
desliza COM o corpo e é recortado.

**Testes**: `TimelineTrackHeadsVisibilityTest` — 8 casos.

### 5. Definições em escuro — PROVADO (contrato de fonte)

**Fix**: a rota «settings» usa `PosterDark` (a mesma vinheta do Início); o ecrã
pinta o fundo a partir de `LocalPosterVignette`. O esquema claro e o wrapper
`PosterLight` mantêm-se (nenhuma função desaparece). `SettingsDarkContractTest`
— 4.

### 6. Glass — PROVADO (aritmética + contrato de fonte); visual NÃO TESTADO

**Fix** (`FlameGlass` + `Modifier.flameGlass`, só por desenho — sem `Modifier.blur`
nem RenderEffect): gradiente vertical translúcido (#1D1B1A a 88% → #0A0909 a
80%), borda clara fina 1dp, linha laranja 2dp no topo, cantos 12dp; aplicado às
folhas do editor (`FlameSheet`), cartões de secção, timeline, painel da camada e
botões de ferramenta. **Legibilidade provada**: o texto do tema (#FAF8F5 e
#C9C3BF) composto sobre o vidro, sobre BRANCO puro, PRETO puro e as duas cores
da vinheta, nas duas paragens do gradiente — ≥ 4,5:1 (WCAG AA). A linha
laranja mantém ≥ 3:1 sobre os fundos da app e ≥ 2,5:1 mesmo sobre um frame
branco puro por baixo (o laranja da marca não dá mais sobre branco — é a cor
de identidade, não transporta texto).

**Testes**: `FlameGlassTest` — 8 casos (tokens, legibilidade, sem desfoque sob
`ui/`, contratos).

### 7. Ícone oficial — PROVADO (ficheiros reais, JVM); no launcher NÃO TESTADO

A imagem anexada (raposa, fundo preto) é usada TAL COMO ESTÁ — só escala
(LANCZOS) e máscara de círculo; nada redesenhado (`tools/make_launcher_icon.py`):
`ic_launcher` (48dp, a raposa recortada à sua caixa), `ic_launcher_round`
(círculo), adaptive com fundo preto e a imagem inteira escalada para a raposa
ocupar EXACTAMENTE a zona segura (66dp de 108dp), e monochrome (máscara alfa)
— em mdpi…xxxhdpi; cor de fundo `#000000`.

**Testes**: `LauncherIconContractTest` — 6 casos (descodifica os PNG na JVM com
`TinyPng`, sem `java.awt`): px exactos por densidade, quadrado opaco, round é
círculo, fundo preto, **todos os píxeis da raposa dentro da zona segura**,
monochrome = máscara branca com o olho, XML liga as 3 camadas.

### 8. LETRAS — PROVADO (JVM + ficheiros reais); UI e importação NÃO TESTADAS

**Fontes**: 22 famílias, 38 ficheiros TTF oficiais do Google Fonts (instâncias
estáticas do CSS API + licença de cada família do repositório google/fonts;
`tools/fetch_fonts.py`): Regular e Bold onde existem; Montserrat e Poppins
também Light e Black; as 10 famílias de peso único só Regular (Anton, Bebas
Neue, Archivo Black, Staatliches, Righteous, Bangers, Permanent Marker, Rock
Salt, Special Elite, Press Start 2P). Subconjunto latino com TODOS os acentos
portugueses (verificado por `cmap` nos 38 ficheiros). **As 4 actuais
(sans/serif/monospace/condensada) mantêm-se.** Nenhuma falhou o download.

**Licenças no APK** (`assets/licenses`): +22 ficheiros — **19 SIL OFL 1.1** e
**3 Apache-2.0** (Permanent Marker, Rock Salt, Special Elite — é assim que o
Google Fonts as publica; não são OFL) — o texto integral de cada família nova.
As 4 letras já existentes (Inter Tight, Noto Sans Mono, Noto Serif) já traziam
as suas 3 licenças OFL na base — ficam: 25 ficheiros no total.

**Aumento do APK** — duas medições, a mesma conclusão: (a) builds LOCAIS
sem assinar: 15 055 070 B → 16 259 771 B = +1 204 701 B (+8,0%); (b) os APKs
**ASSINADOS do CI** (v0.12.1 vs v0.12.2, o mesmo certificado):
15 063 262 B → 16 284 947 B = **+1 221 685 B (+1,17 MiB, +8,1%)**. Do
aumento, ~1,10 MB são os 38 TTF dentro do APK (2,11 MB em disco) e ~49 KB as
22 licenças; o resto é o ícone novo e o código.

**Selector** (folha glass, visual Flame): pesquisa sem acentos, categorias
(Sistema/Sans/Serif/Destaque/Manuscritas/Outras), Favoritos, Recentes (6),
grelha com pré-visualização em cada letra; a folha de texto mostra a letra
actual na própria letra. **Importar** `.ttf/.otf/.zip` copiado para
`filesDir/fonts`: só extrai fontes, limites (4 MB/fonte, 20 MB e 50 entradas
por zip), caminhos validados (zip-slip impossível — nome sanitizado), magic
bytes + leitura pela plataforma — inválido dá mensagem, sem crash.
**Carregamento só quando preciso**: nada é lido no arranque; a primeira
utilização lê o ficheiro e guarda num LRU. **Fonte em falta**: usa a
predefinida, grava `FONT_MISSING` e a folha avisa. **Projectos antigos
abrem**: o id continua a ser uma String; JSON sem alterações; preview e export
usam o MESMO resolver (paridade por construção).

**Testes**: `FontCatalogTest` (12), `FontImportRulesTest` (7), `TypefaceLruCacheTest`
(3), `FontPickerContractTest` (6).

### 9. Travagens e chama — PROVADO (JVM: medição real + medidores); telemóvel NÃO TESTADO

**Como o shader corre** (PERF.md §7.1): AGSL → `RuntimeShader` (parse/compilação
SkSL na CPU no construtor) → o Skia constrói o programa GPU no primeiro desenho
→ por frame só uniforms + um `drawRect`; custo por frame = pixels do cartão ×
60 `hash` (3 fbm × 5 oitavas × 4 hash); pré-33 / animações OFF → fallback
estático avaliado na CPU.

**Medido aqui (JVM, Xeon)**: o render completo do fallback (480×960 px) custava
**841 ms** e ~2,3 M de alocações; **480 ms** e 1 alocação depois da correcção.

**Causa PROVADA e corrigida**: o KDoc do `FlameFallbackRenderer` dizia «cached»
e o código não tinha cache — o render corria em CADA composição do fallback
(arranque, cada regresso ao Início, API 33 com animações desligadas). Agora é
1× por processo. **Nenhuma outra causa foi tocada sem medição em aparelho.**

**Ganchos** (relatório de diagnóstico): `STARTUP_PROJECTS`, `FLAME_SHADER`
(ctorMs, firstDrawMs, cardPx, hashesPerFrame), `FLAME_FALLBACK`, `FRAME_SLOW`
(Choreographer, por ecrã, anim ON/OFF: slow ≥ 20 ms, frozen ≥ 32 ms),
`SCRUB_PERF`, `GIZMO_PERF`, `SHEET_OPEN`, `importMs`. `PerfProbeTest` — 11.

### 10. Exportação — PROVADO (JVM, ficheiros reais); a falha exp-69ada46c NÃO REPRODUZIDA

**Causa da perda**: o armazenamento roda e as linhas do export saíram antes de
o relatório ser copiado; o ecrã mostrava só a categoria. **Fix**:
`LastExportFailure` — um ficheiro FORA da rotação (`last-export-failure.txt`)
com a linha de estado (op, stage, categoria, detalhe saneado) + as linhas do
export capturadas no momento da falha (até 200); toda a `state=FAILED` passa
por ali; secção própria no relatório; o ecrã de exportação mostra o **detalhe**
e o **id**; Diagnóstico mostra «Último export falhado» com **Copiar**.

**Investigação** (DIAGNOSTICS.md): FINALIZE só corre depois do Transformer
terminar com sucesso — a falha é uma de quatro (verificação rejeitou a duração
ou os factos codificados; o retriever/extractor não abriu o ficheiro; o
fornecedor recusou a escrita; cópia parcial) e o `detail=` do registo diz qual.
Sem aparelho não é possível dizer qual foi a exp-69ada46c — **NÃO TESTADO**; a
próxima falha deixa a resposta guardada. `LastExportFailureTest` — 11.

---

## NÃO TESTADO (honesto — sem dispositivo/emulador na sandbox)

- **Tudo o que é runtime-Android**: o desenho real da timeline alargada (a
  aritmética e o contrato estão provados), o gesto real das pegas, o layout do
  editor (40%), o glass, o ícone no launcher, o selector de letras, a
  importação real de fontes (o leitor da plataforma), o shader AGSL em driver
  real, os medidores no telemóvel, a exportação Transformer real e a falha
  `exp-69ada46c`.
- **Itálico nas letras novas**: os ficheiros oficiais só têm Regular/Bold (+
  Light/Black); o itálico é pedido ao sistema (`Typeface.create(base, ITALIC)`)
  — em algumas versões/aparelhos pode não ser sintetizado. NÃO TESTADO.

## Checklist do telemóvel (v0.12.2)

1. **Vídeo longo**: importar um vídeo de 5 min; a régua e as pistas vão MUITO
   além do ecrã e deslizam sob o playhead em todos os zooms (0,5× a 6×);
   barras de áudio/texto longe do início continuam tocáveis onde a régua marca.
2. **Gizmos**: texto pequeno (uma letra) — tocar dentro move SEMPRE; a moldura
   laranja tem ~96dp e as pegas ficam fora do texto; arrastar um canto cresce
   SEM saltos (voltar o dedo ao início devolve o tamanho original); rodar
   acompanha o dedo; com o texto no topo do vídeo, nada é desenhado sobre a
   barra superior.
3. **Preview**: em retrato o preview ocupa pelo menos 40% da altura; as
   ferramentas numa fila com scroll; a timeline só tão alta como as pistas
   (só vídeo ≈ 90dp); seleccionar uma camada abre o painel FORA do preview.
4. **Rótulos**: TEX ao lado de TODAS as faixas de texto, IMA só nas de imagem;
   ocultar SOM/VID com o olho mantém os rótulos ao lado das linhas certas;
   rolar a timeline verticalmente arrasta o cabeçalho.
5. **Definições em escuro**, como o Início (mesma vinheta).
6. **Glass**: folhas, cartões, timeline e painel translúcidos com borda clara
   fina e linha laranja — texto legível mesmo sobre um vídeo claro.
7. **Ícone**: launcher, round, adaptive (raposa dentro do círculo seguro) e
   monochrome (ícones temáticos) — em vários launchers.
8. **Letras**: escolher 3–4 letras de categorias diferentes (o preview é igual
   ao exportado); pesquisar «cinzel»/«dancing»; favoritos e recentes; importar
   um `.ttf` e um `.zip` com fontes (ficam disponíveis) e um ficheiro inválido
   (erro sem crash); apagar uma letra importada em uso → o texto usa a
   predefinida e a folha avisa; acentos portugueses (ã, õ, ç, é, ô) em todas.
9. **Desempenho**: ver PERF.md §7.5 (arranque, chama com/sem animação,
   regresso ao Início sem 2.º render do fallback, scrub, pegas, folhas, import).
10. **Exportação**: ver DIAGNOSTICS.md (falha de FINALIZE → detalhe e id no
    ecrã; registo guardado após rotação do log; Copiar no Diagnóstico).
