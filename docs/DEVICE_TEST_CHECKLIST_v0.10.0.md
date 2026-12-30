# Device Test Checklist — v0.10.0 (Flame Editor: auditoria de rampas de velocidade, split, miniaturas e concorrência)

**Escopo:** AUDIT RELEASE v0.9.4 → v0.10.0 (versionCode 30) — sem features
novas, sem redesenho de UI. Correcções pela causa raiz de 4 bugs auditados
(+2 encontrados na mesma família) + verificação da base de tempo do export
em Media3 1.4.1. Renomeação visível: **One Video G → Flame Editor** (pt/en,
ecrãs e artefactos; applicationId/assinatura/formato inalterados).

**APK de teste:** artefacto `FlameEditor-v0.10.0-release.apk` da CI do PR
(assinado, verificado com apksigner). Instalar por cima da v0.9.4 (mesma
assinatura — actualização directa).

---

## 0. Nome e versão

- [ ] O nome visível em toda a app é **Flame Editor** (launcher, ecrã home,
      saudação do perfil, descrição em pt e en).
- [ ] `versãoName` 0.10.0 / versionCode 30 (Configurações → Acerca/diagnóstico).
- [ ] Relatório de diagnóstico copiável começa por
      `=== Flame Editor — Diagnostic Report ===`.
- [ ] Projectos antigos (formato v0.9.4) abrem sem migração forçada e sem
      perda de clipes/overlays/áudio.

## 1. Miniaturas após dividir (AUDIT a)

Projeto com 1 clipe de vídeo ≥ 10 s.

- [ ] Colocar a cabeça de leitura no MEIO do clipe → Dividir. As DUAS metades
      mostram miniaturas de vídeo (a segunda metade NÃO mostra apenas o
      rótulo "Clipe N").
- [ ] As miniaturas da 1.ª metade correspondem à PRIMEIRA metade do vídeo;
      as da 2.ª metade correspondem à SEGUNDA metade (sem frames do
      pré-divisão).
- [ ] Dividir de novo uma das metades → 4 blocos, todos com miniaturas
      correctas.
- [ ] Undo (1 passo) volta a 1 bloco com miniaturas correctas.
- [ ] Trim numa metade (pegas) → as miniaturas encolhem SEM deixar frames
      obsoletos na cauda.

## 2. Dividir clipe com rampa de velocidade (AUDIT b)

Projeto com 1 clipe com speed ramp (ex.: 1x→3x linear nas Curvas de
Velocidade).

- [ ] Mover a cabeça para o ponto visual do MEIO da barra → Dividir → o CORTE
      cai no frame de origem correspondente (a 2.ª metade começa EXACTAMENTE
      onde a 1.ª acaba, sem salto/repetição de conteúdo no preview).
- [ ] Após o split, CADA metade continua a mostrar a curva de velocidade na
      folha de Curvas (a rampa não "desaparece" para velocidade constante).
- [ ] O export com as metades rampadas tem a mesma duração total que o clipe
      original rampado (± dezenas de ms).
- [ ] Sem rampas: o split continua a cortar exactamente como na v0.9.4
      (regressão de comportamento idêntico).

## 3. Timeline com rampas (AUDIT c)

Projeto com 2 clipes: 1.º com rampa (1x→3x), 2.º normal.

- [ ] A barra do 1.º clipe (com rampa) é mais CURTA do que a sua duração de
      fonte — o fim da barra do 1.º clipe alinha com o INÍCIO do 2.º clipe.
- [ ] Overlays (texto/imagem) e barras de áudio alinham com os novos limites
      reais do clipe rampado (antes: a barra do clipe era mais longa do que
      o clipe reproduzido/exportado).
- [ ] Playhead em movimento: o realce de selecção segue o clipe certo
      (antes: resposta errada passado o fim real do clipe rampado).

## 4. Undo/Redo concorrente (AUDIT d)

- [ ] Importar um vídeo e, ENQUANTO importa (spinner), fazer split/trim/undo
      — nenhuma edição se perde; o histórico undo faz sense (cada passo é
      reversível).
- [ ] Undo/Redo repetidos rápidos (10+) — a app nunca "salta" estados nem
      faz crash.
- [ ] Verificar em Diagnóstico: sem erros novos; o histórico do
      relatório coeso.

## 5. Pegas de corte com rampa (AUDIT e — encontrado na auditoria)

- [ ] Clipe com rampa (1x→4x): arrastar a pega do FIM — a pega acompanha o
      dedo (antes: arrastava a clip.speed, até 4x fora do sítio).
- [ ] Sem rampa: o arrasto da pega é idêntico à v0.9.4.
- [ ] Preview congela durante o drag e faz UM seek no fim (contrato v0.9.4).

## 6. Base de tempo do export — texto e imagem no 2.º/3.º clipe, ±velocidade

Projecto: 3 clipes; clipe 2 com speed 2x; overlay de TEXTO a atravessar
clipe 1→2 e overlay de IMAGEM a atravessar clipe 2→3.

- [ ] Preview: os overlays aparecem nos 3 clipes nas janelas esperadas.
- [ ] Export 1080p: o texto e a imagem aparecem no MESMO sítio/tempo nos
      clipes 2 e 3 do ficheiro exportado (sem desvio de trimStart, sem
      duplicação nas fronteiras).
- [ ] Repetir com clipe 2 SEM velocidade — paridade idêntica.
- [ ] Clipe trimado no meio (ex.: trim 2–7 s): overlay no 2.º clipe aparece
      no tempo certo do export (não deslocado pelo trimStart).

## 7. Não-regressões rápidas

- [ ] Sync de áudio imediato após seek/trim (contrato v0.9.4 BUG 2).
- [ ] Pegas de corte continuam a CONGELAR o preview durante o drag
      (contrato v0.9.4 BUG 1).
- [ ] Export assinado OK; nome do ficheiro
      `FlameEditor-v0.10.0-release.apk`.
- [ ] Diagnóstico: relatório copiável menciona "Flame Editor".


## 8. BUG A — miniaturas aparecem quando ficam prontas (e após undo/redo)

Projecto: 1 clipe longo (ex.: 30 s), dividir no meio; aguardar 1–2 s sem
tocar em nada.

- [ ] **Split:** AMBAS as metades mostram miniaturas sem qualquer
      interacção extra (aparecem sozinhas quando a geração termina).
- [ ] A 1.ª metade mostra APENAS frames da sua janela (sem cauda do
      clip original — contrato do sweep).
- [ ] **Undo:** o clip restaurado volta a mostrar miniaturas da janela
      COMPLETA (frames do clip original, não da 1.ª metade).
- [ ] **Redo:** as duas metades voltam com miniaturas correctas.
- [ ] **Trim + undo:** após aparar e desfazer, as miniaturas voltam à
      janela original (regeneradas, não deformadas).
- [ ] **Relink** (clip em falta → re-associar): a timeline refresca com os
      frames da NOVA fonte sem recarregar o ecrã.
- [ ] Split durante reprodução: as miniaturas aparecem igualmente
      (a revisão de geração não congela o playhead).

---

## 9. rc.2 — ciclo de vida do rebuild do preview (AUDIT §10: BUG A2/B/C do relato do proprietário)

Projecto base: 1 clipe + 1 faixa de áudio + Desfoque aplicado (reprodução
exacta do proprietário). Instalar o APK rc.2.

### 9a. BUG A2 — NPE no OPEN com efeito guardado (op=pvw-d3c53b2f)

- [ ] Projecto com Desfoque → SAIR do editor → REABRIR: o vídeo abre SEM
      diálogo de erro (antes: ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED).
- [ ] Diagnóstico: `PREVIEW_SURFACE_GATE` + `PREVIEW_FIRST_LOAD_LATCH`
      aparecem no log (o attach esperou pela superfície).
- [ ] Sem áudio/faixa: abrir projecto só com vídeo + efeito também abre
      limpo.

### 9b. BUG B — LOOP AUDIO_SYNC durante rebuild (12 re-seeks/4 s)

- [ ] Tocar com faixa de áudio → aplicar Desfoque (ou editar curvas/câmara):
      o áudio PAUSA durante o rebuild (vídeo BUFFERING) e RETOMA
      sincronizado quando o vídeo fica READY.
- [ ] Diagnóstico: durante o rebuild NÃO há rajada de AUDIO_SYNC
      (antes: 12 re-seeks/4 s, targetMs=2403 fixo; re-seek a 122 ms
      documentado).
- [ ] Repetir com edição de curvas/câmara (cada uma sozinha) — mesmo
      comportamento.
- [ ] Sem vídeo (projecto só de áudio/overlays): o áudio toca sem pausas
      espúrias (gate sempre ready).

### 9c. BUG C — "Detaching surface timed out" ao sair (op=pvw-4d8cd7f1)

- [ ] Editar câmara/curvas → SAIR do editor: a saída é limpa (sem
      bloqueio de ~10 s nem "Detaching surface timed out" no log).
- [ ] Diagnóstico: nenhum PLAYER_RELEASE com timeout na sessão.

### 9d. BUG D — kind vid/aud no OpRegistry (cosmético)

- [ ] Diagnóstico: importar vídeo/áudio → o relatório mostra
      `kind=video-import` / `kind=audio-import` (antes image-import).

### 9e. Não-regressões do rebuild

- [ ] Editar Desfoque/curvas/câmara em PLAY: o preview rebuilda como
      antes (um commit, um rebuild) e a reprodução retoma correcta.
- [ ] Export com rampas após estas edições: DONE (paridade intacta).
- [ ] Split/§8 e export-com-áudio continuam **NÃO TESTADO** — cobrir no
      rc.2 se possível (checklists §1–§8).

---

**Suíte JVM:** 637 testes, 0 falhas (589 base + 48 novos: audit v0.10.0 36 +
BUG A 10 + §10 12: gate 7 + kind 5). Ver `docs/AUDIT_v0.10.0.md` §10 para
o mapa completo PASS / FAIL / NÃO TESTADO.
