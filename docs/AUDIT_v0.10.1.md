# Auditoria e entrega v0.10.1 — Flame Editor (a partir da rc.2, commit 2b6d735 + docs c30c242)

**Data:** 2026-12-31 · **Base:** branch `feat/flame-editor-v0.10.0` no commit
`c30c242` (v0.10.0-rc.2, versionCode 30) · **Entrega:** commits abaixo, NÃO
MERGED (instrução do dono: trabalhar na branch, sem merge).

**Dispositivo do dono:** realme RMX3624, Android 13 (Mali-G57). Nenhum
dispositivo físico estava ligado a esta execução — tudo o que não corre em
JVM/aapt/apksigner está marcado **NÃO TESTADO**.

**Suíte JVM (execução real, release variant — a mesma tarefa da CI):**
**79 classes · 669 testes · 0 falhas · 0 erros** (a suíte rc.2 tinha 641
testes; cresceu 641 → 669 com os 28 testes novos deste trabalho; nenhum
teste existente foi apagado).

| Parte | Item | Estado |
|---|---|---|
| 1 | Desfoque partido (NPE do array `u_Weights[7]`) | **CORRIGIDO (JVM provado) · NÃO TESTADO no dispositivo** |
| 2 | Preview encravado (reapply em player preso; surface timeouts) | **CORRIGIDO (política pura JVM provada; plumbing Android NÃO TESTADO no dispositivo)** |
| 3 | Fita de miniaturas vs tempo da régua | **CORRIGIDO (matemática pura JVM provada; UI NÃO TESTADO no dispositivo)** |
| 4 | Diagnóstico (stack completo, crashes, versionCode) | **CORRIGIDO (JVM/aapt provado)** |
| 5 | Letras/fundo pretos com estilos + efeitos | **NÃO REPRODUZIDO (JVM) — ver §5** |

Commits (um por parte, pela ordem pedida):

1. `398e06b` — PARTE 1: Desfoque (7 uniforms escalares)
2. `8e23022` — PARTE 2: preview encravado + suspensão por efeito
3. `9b2c468` — PARTE 3: fita de miniaturas (células de 2 s, recorte, só visíveis)
4. `859997c` — PARTE 4: diagnóstico + versionCode 31
5. `ba534fb` — PARTE 5: investigação (NÃO REPRODUZIDO)
6. `e555881` — ci: APP_VERSION 0.10.1 (nome do artefacto)

APK de teste: CI **VERDE** — workflow `Android Release APK`, run **#74**
(completed/success, commit `e555881`, branch `feat/flame-editor-v0.10.0`):
`testReleaseUnitTest` 669/0, `assembleRelease` assinado com as secrets do
repositório, `apksigner verify` **Verifies / v2 true**, artefacto
`FlameEditor-v0.10.1-release.apk` (verificado também nesta execução, depois
de descarregado: sha256
`8455f3d3adac3e93d7332a1b925e851a9aa555f3a0a497385724e5673ec810f8`, aapt:
versionCode **31**, versionName **0.10.1**, label «Flame Editor»). O passo
«Publish to GitHub Release» ficou skipped por estar fora da main — SEM
merge, como pedido. Verificação LOCAL do mesmo código antes da CI:
`app-release-unsigned.apk` com `aapt` (idêntica em código; sha256
`b3330281f3b04c385f1df0e7168350e11190c5e19883331e697821de1becb244`).

---

## §1 PARTE 1 — Desfoque partido → CORRIGIDO

**Causa raiz (confirmada nos fontes Media3 1.4.1, GlProgram.java):**
`ClipEffectMath.blurFragmentShaderCode()` declarava `uniform float
u_Weights[7]` e `BlurShaderProgram` chamava `setFloatsUniform("u_Weights",
…)`. O `GlProgram` indexa os uniforms ACTIVOS pelo nome que
`glGetActiveUniform` reporta — para um array é `u_Weights[0]` — logo
`checkNotNull(uniformByName.get("u_Weights"))` lançava NPE na thread GL →
`ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED` (op=pvw-d3c53b2f,
pvw-516f3f89). Mudar só o nome para `u_Weights[0]` não resolveria: o
`Uniform.bind` chama `glUniform1fv(location, count=1, …)` (só o elemento 0).

**Correcção (commit 398e06b):** 7 uniforms escalares `u_Weight0..u_Weight6`
(no shader) com o loop desenrolado (sem indexação dinâmica — os fragment
shaders ES2 não a garantem), ligados um a um com
`setFloatUniform("u_Weight$i", weights[i])`. O loop das 7 ligações vive no
`init` do `BlurShaderProgram` — a mesma estrutura de sempre, sem arrays.

**Prova (RED→GREEN, JVM):** `ShaderUniformContractTest` (4 testes):
nenhum shader da app declara array de uniforms (RED no pré-fix: o blur
declarava `u_Weights[7]`); cada nome passado a `set*Uniform` existe num
shader (varredura do código, sem comentários); o kernel é 7 escalares
ligados um a um; as constantes do shader de transição estão declaradas. O
único teste antigo alterado: `BlurEffectTest` fixava o shader ERRADO
(`code.contains("u_Weights[7]")`) — instrução da PARTE 1 permitia alterar
exactamente esse; agora fixa os 7 escalares e a AUSÊNCIA de arrays.

**Caminho de exportação com Desfoque:** preview e export passam pelo MESMO
`ClipEffectsFactory.effectsForSegment` → `ClipGlEffects.effectsFor` →
`GaussianBlurEffect` → o shader corrigido (paridade por construção —
verificado por leitura de código; **NÃO TESTADO no dispositivo**).

**Projectos gravados com Desfoque:** o modelo (`ClipEffect(kind=BLUR,
intensity)`) nunca guardou internos do shader — o ficheiro de projecto não
muda; reabrir reconstrói o efeito com o shader novo (**NÃO TESTADO no
dispositivo**, item 1 do checklist).

## §2 PARTE 2 — Preview encravado → CORRIGIDO (plumbing NÃO TESTADO)

**Evidência do dono:** 10:22:00 e 10:22:33 — curvas/câmara consecutivas
deixam o player em BUFFERING; a rc.2 (`PREVIEW_REBUILD_READY_GATE`) esperava
2500 ms e reaplicava na mesma.

**Correcções (commit 8e23022):**
1. **Nunca reaplicar num player preso:** `PreviewRebuildPolicy` (puro,
   JVM-testado): BUFFERING após a espera limitada ⇒ **RECREAR o player** —
   instância nova, efeitos ANTES do prepare, no MESMO instante do vídeo
   (`recreatePlayerWithEffects`; o player passou a estado Compose). Estados
   saudáveis aplicam no player vivo. Provado em JVM
   (`PreviewRebuildPolicyTest`, 12 testes); o plumbing do ExoPlayer é
   Android — **NÃO TESTADO no dispositivo**.
2. **Esperas rc.2 sem efeito comprovado REMOVIDAS:** o SURFACE GATE (2,5 s
   na primeira ligação) e o FIRST-LOAD LATCH (5 s) desapareceram — a causa
   que visavam era o NPE da PARTE 1, agora corrigido na origem. A ordenação
   attach-antes-do-prepare fica por ordem de declaração (sem pontos de
   suspensão na primeira ligação). A espera de BUFFERING (2,5 s) mantém-se
   como **espera limitada antes do recreate**, não como wait-and-reapply.
3. **"Detaching surface timed out" (pvw-4d8cd7f1, pvw-516f3f89):** segundo
   plano E saída do ecrã — `ON_STOP` pausa e desliga a surface ANTES do
   `surfaceDestroyed` (não há nada para desanexar quando o sistema destrói a
   surface); `ON_START` religa. Saída do ecrã mantém a sequência rc.2
   (pause → unbind → clear → stop → release, guardada). Android-only —
   **NÃO TESTADO em JVM**.
4. **Se um efeito falhar:** suspensão **só do preview desse efeito** — o
   culpado é identificado pelos frames do stack (as classes dos programas
   da app: BlurShaderProgram, CurvesShaderAlgorithm etc.); desconhecido →
   ordem determinística (BLUR, CURVES, VIGNETTE, SHARPEN, TRANSITION, COLOR,
   CAMERA). O player é recriado com a lista reduzida e um banner localizado
   (pt/en) nomeia o que ficou desligado; **o projecto não é tocado** — a
   exportação mantém todos os efeitos. Recarregar pré-visualização rearma
   tudo. Provado em JVM (12 testes `PreviewRebuildPolicyTest`).
5. Suíte de efeitos: speed/Presentation (tempo + geometria) nunca são
   suspensos — a degradação total (todas as famílias) é igual à lista
   degradada rc.2.

## §3 PARTE 3 — Fita de miniaturas → CORRIGIDO (UI NÃO TESTADO)

**Problema:** LazyRow com scroll próprio (roubava o arrasto da timeline),
máx. 8 miniaturas de 52dp, amostragem na grelha SOURCE (ignorava
velocidade/rampas), e blocos em Row de fluxo — badges/padding/largura
mínima DESLOCAVAM os blocos das posições da régua.

**Correcções (commit 9b2c468):** a fita são **células de largura fixa, uma
por 2 s de timeline OUTPUT** (a régua), trespassantes desde a esquerda do
bloco; a célula i mostra o frame do instante que a régua marca na sua
esquerda — trim + velocidade + rampas (`ThumbStripMath.cellSourceMs`,
mapeamento do `SpeedRampPlanner`); a ÚLTIMA célula é **recortada** pela
borda do bloco (nunca esticada); **sem scroll próprio** (sem LazyRow — o
arrasto no corpo do clip faz scroll da timeline); só as células que
intersectam o viewport são compostas (`visibleCellRange` via
derivedStateOf — recomposição por célula que entra/sai, não por pixel de
scroll; 10 min a zoom 6x fica dentro do LRU de 6 MB); os **blocos ficam em
posição ABSOLUTA** no x da régua (clipStartMs), badges centrados na costura,
padding zero na fita — nada desloca o tempo; durante o arrasto das pegas a
fita segue o corte (recálculo da janela viva) e **regenera após o commit**
(`trimClip` → `TRIM_THUMBS`); ~1 miniatura/2 s com limite razoável
(**300** = 10 min), geração **em segundo plano** (import escreve só o poster
— `IMPORT_THUMBS` faz a fita completa), frames com `OPTION_CLOSEST` (não só
keyframes de sync).

**Prova (JVM):** `ThumbStripMathTest` (10 testes: clip de 3 s, 3:36,
cortado, com rampa, 3 clips seguidos, janela visível, cap). `ThumbFilesSweepTest`
actualizado para o contrato novo (contagem por janela OUTPUT a 1/2 s, cap
300, velocidade conta) — a PARTE 3 redefine o contrato que o teste fixava;
o teste continua igualmente estrito (agrupa mais casos: 20 s → 10 células,
speed 2x → 5, cap 300). Verificação de playhead/áudio/overlays: nada na
base de tempo deles mudou (a mesma `TimelineScale` e o mesmo
`TimelineLogic.clipStartMs` — código por leitura + 669 testes verdes).

## §4 PARTE 4 — Diagnóstico → CORRIGIDO (provado)

1. **Stack completo de todas as causas nos erros do player:**
   `PLAYER_ERROR` regista com `fullStack=true` — TODAS as causas, cada uma
   com o stack completo sanitizado (`EventFormatter.formatThrowableFull`,
   limite 200 frames/causa e 24 k caracteres por linha, dentro do tecto de
   rotação de 1 MB).
2. **Crashes da app (uncaught exceptions):** o handler existe desde v0.2.3
   (`DiagnosticsInstaller.install` em `OvgApp.onCreate` →
   `writeCrashNow`); agora o registo de crash também é `fullStack`. Sem
   alterações de comportamento do Android (o handler anterior é preservado).
3. **versionCode novo:** 30 → **31**, versionName **0.10.1** (commit
   `859997c`). APK desta entrega: commit `e555881` (run CI #74).
4. **Commit no relatório:** tabela acima + este parágrafo.

## §5 PARTE 5 — Letras e fundo pretos → NÃO REPRODUZIDO

**Investigação (commit ba534fb, JVM):** `OverlayStyleEffectCombinationTest`
(7 testes) testa o texto com sombra/brilho, sozinho e com cada efeito:
- o bake do estilo preserva os píxeis do conteúdo byte-a-byte (sombra
  sozinha, brilho sozinho, ambos, com pílula de fundo);
- ordem de render modelada ponta a ponta: o efeito aplica-se à camada de
  VÍDEO, o overlay cozido compõe-se POR CIMA (a cadeia GL termina no
  OverlayEffect) — para blur/vignette/sharpen/curves (incl. Desfoque+curvas,
  a combinação reportada) os píxeis das letras sobrevivem intactos e a
  camada de vídeo nunca fica preta sólida.

**Veredicto: NÃO REPRODUZIDO** nos pipelines puros (o código que o
dispositivo corre para esta matemática). Se o sintoma aparecer no telemóvel,
o novo diagnóstico da PARTE 4 (stack completo no PLAYER_ERROR + crash
records) é a evidência desenhada para o localizar — nenhum fixo foi
inventado, como pedido.

---

## REGRAS — cumprimento

- **Não alterar/desactivar/afrouxar testes:** 2 excepções documentadas, ambas
  pedidas pelo dono: (1) PARTE 1 — o teste que fixava o shader errado; (2)
  PARTE 3 — o contrato das miniaturas que a PARTE 3 redefine (teste mantido
  estrito, com mais casos). Suíte: 641 → 669 testes, 0 falhas.
- **Sem refactors fora do âmbito:** nenhum ficheiro além dos listados por
  parte; `degradedPreviewEffects` mantido (a degradação total iguala-o por
  construção).
- **CI verde:** run CI **#74** completed/success no branch (todas as etapas
  verdes; teste de unidade release 669/0 na própria CI) + verificação local
  idêntica (testReleaseUnitTest 669/0, assembleRelease, aapt, apksigner no
  artefacto descarregado).
- **APK:** assinado na CI (artefacto FlameEditor-v0.10.1-release.apk);
  local não-assinada verificada (sha256 acima).
- **NÃO TESTADO no dispositivo:** TUDO o que é Android (GL, surface,
  Compose UI) — checklist abaixo para o telemóvel. As garantias JVM são as
  provadas nesta execução.
