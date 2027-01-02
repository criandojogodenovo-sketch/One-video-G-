# Diagnostics and Logs (v0.2.3 — temporary evidence-collection build)

This build adds a **temporary, opt-in diagnostic mode** whose only purpose is
to collect trustworthy evidence from a physical device for the three open
problems (image import/preview, export failures, timeline gestures). It is
infrastructure only — no editor behaviour was redesigned in this release.

## Where the controls are

**Settings → “Diagnostics and Logs” / “Diagnóstico e Registos”** (PT/EN):

| Control | What it does |
|---|---|
| *Enable diagnostic logging* | OFF by default; persisted. Applies to the signed release build too. |
| *Status* + *Recorded events · ~size* | Live state, event count and approximate on-device size (cap ≈ 2 MB). |
| *Copy Diagnostic Report* | Puts a sanitized text report on the clipboard. |
| *Clear Logs* | Deletes every diagnostic file after confirmation. |
| *Export Diagnostic Report* | Saves the report via the Storage Access Framework (user-chosen file). |
| Privacy notice | States logs stay on-device and are only copied/shared explicitly. |

## What is captured

- **Image import lifecycle** (one `img-*` correlation id per import): picker
  result, persisted permission, URI/authority/mime/size probe, bitmap bounds,
  decode start/end (dimensions, elapsed, thread) and every failure
  (unreadable stream, invalid bounds, thrown exception incl. `OutOfMemoryError`,
  null bitmap) plus the preview effect rebuild/attach timing — evidence for
  the “images do not appear / editor freezes” reports.
- **Export lifecycle** (one `exp-*` correlation id): request, project
  validation, source-media readability, storage preflight, composition plan,
  foreground-service lifecycle, Transformer start/progress (10 % steps)/
  completion, Transformer errors **with the full nested cause chain** and
  memory-pressure snapshot, output verification (exists, non-empty, plausible
  duration) and SAF copy result, cancellation, and the final classification.
- **Editor operations**: project open/save failures, autosave failures
  (now also crash-proofed), scrub start/end, split/trim commits and
  rejections, overlay transform commits, playback/audio-preview errors.
  Pointer-move events are never logged.
- **Uncaught exceptions**: one sanitized crash record, then the normal
  Android crash flow proceeds unchanged.
- **Interrupted exports**: a durable marker records `exp-*` + stage while an
  export runs; if the process dies, the next launch reports the export as
  **INTERRUPTED** — distinguishable from a confirmed failure.

## Reading `video=none` / `videoW=0` events correctly (v0.3.0)

`PREVIEW_RENDER` with `video=none` fires when the decoder reports no video
output geometry for the current item. Since v0.3.0 the event carries the
playback context so it can never be misread as "the video was lost":

- `playerState`: `ENDED` + `playheadInsideVideo=false` → the player is
  parked at the end of the item (normal after playback finishes, replay is
  handled). NOT a video loss.
- `ENDED/IDLE` + `playheadInsideVideo=true` → playback stopped while the
  playhead is still inside the video range: this is the actionable case
  (decoder dropped output mid-range) and needs the full report.
- `VIEWPORT_GEOMETRY` with `videoW=0 videoH=0` accompanies the same states
  (the last decoded size is cleared when the player stops/ends). Read it
  together with the matching `PREVIEW_RENDER` context, not in isolation.

## Storage, privacy and performance

- Files live in app-private storage: `files/diagnostics/diag-current.log`
  plus one previous file (`diag-prev.log`), ~1 MB each — hard total cap
  ≈ 2 MB, oldest events rotate out first.
- Writes are incremental from a single dedicated writer thread with a
  bounded 256-event queue (oldest events dropped under pressure); the
  UI/export thread never blocks on IO and a logging failure can never crash
  the editor.
- Logcat mirrors every event under the tag `OvgDiag`.
- Everything passes through a sanitizer before persisting: content/file URIs
  are replaced by `scheme://authority#fingerprint`, absolute paths by
  `<path:#fp>`, long opaque runs (tokens/base64) by `<tok>`, messages are
  length-capped. Image/video/audio bytes and rendered overlay text are never
  logged. No telemetry, no network, no automatic upload — ever.

## What the logger CANNOT capture (explicit limitations)

- **Native crashes** (SIGSEGV etc.), **OS kills** (LMK/vendor battery
  manager, cached-app freezer) and **abrupt power loss** are not captured as
  events. The interrupted-export marker is the only cross-restart trace for
  these cases.
- The in-memory operation registry (report “Recent operations”) is lost on
  process death; the persistent log files and the marker survive.
- Frames outside the app process, system-level codec internals and
  temperature/thermal events are not visible.
- If logging is OFF, nothing is recorded (including crashes) — the crash
  hook follows the user’s toggle by design.
- Instrumentation tests / connected-Android tests: the project has no
  `androidTest` infrastructure configured, so none were added; coverage is
  JVM unit tests (39 new tests in v0.2.3).

## Device procedure (for the reporter)

1. Install the v0.2.3 signed release APK (same signature as previous
   releases).
2. Settings → *Diagnostics and Logs* → enable the toggle.
3. Reproduce the image problem (import the same image). If an error snackbar
   appears, that is already the localized failure.
4. Settings → *Copy Diagnostic Report* → paste it into a message
   (`report-1`).
5. Reproduce the ~60 s export failure; when it fails, copy the report again
   (`report-2`).
6. Send both reports. Each contains `op=…` ids the developer can trace
   end-to-end.

## Report consistency across restarts (v0.2.5)

Log FILES persist across process restarts (rotation caps ≈ 2 MB), while the
event counter and the op registry are in-memory. v0.2.5 removes the resulting
inconsistency — a report copied after a restart used to show real events in
its tail but `events_recorded=0` and "Recent operations: none recorded":

- At init the store **recounts its persisted lines** (`recountFromDisk`) so
  the header always matches the embedded log tail, and
- the **persisted tail is replayed into the op registry**
  (`DiagRegistryReplay`), so correlation-id summaries survive a restart
  (last 2000 lines; malformed lines are skipped).

Privacy, opt-in default (OFF), sanitization and rotation caps are unchanged.

---

## v0.12.2 (RONDA 5, PONTO 10) — O último export falhado guardado FORA da rotação

**O caso**: `exp-69ada46c` falhou em `FINALIZE`. O relatório de diagnóstico só
mostrava `state=FAILED stage=FINALIZE` — as linhas do próprio export já tinham
sido rodadas para fora do armazenamento (ficheiros de 1 MB, alguns blocos
anteriores; uma sessão de exportação escreve milhares de linhas) e o ecrã de
exportação mostrava apenas a categoria genérica.

### O que mudou

- **`LastExportFailure`** (`diag/LastExportFailure.kt`) — um ficheiro à parte,
  `filesDir/diagnostics/last-export-failure.txt`, que a rotação NÃO toca:
  linha de estado (op, stage, categoria, detalhe — saneado: sem URIs/caminhos)
  + as linhas do próprio export capturadas NO MOMENTO da falha (ainda as mais
  recentes no armazenamento), até 200 linhas. Escrita atómica (tmp + rename),
  nunca lança exceção. Cada falha nova substitui a anterior (guarda a ÚLTIMA).
- **Ligação**: `DiagnosticsLogger.noteExportState` — TODA a linha
  `state=FAILED …` de um export grava o registo de imediato (cobre os 5
  caminhos de falha do `ExportManager`: pré-voo, transformer, output vazio,
  verify/copy, excepção inesperada).
- **Relatório**: secção própria «Last export failure (kept outside the log
  rotation)» — a linha de estado + as linhas do export (ou a nota de que o
  diagnóstico estava desligado).
- **Mostrar o erro**: o ecrã de Exportação mostra o **detalhe** (verify/copy/
  transformer) e o **id do registo**; Definições → Diagnóstico mostra «Último
  export falhado: op · stage · categoria · detalhe» com **Copiar**.
- **Limpar registos** (acção explícita do utilizador) apaga também o registo.

### Investigação do FINALIZE — o que a falha pode ser (e como o registo diz qual)

O `FINALIZE` só corre DEPOIS de o Transformer ter terminado com sucesso: o
ficheiro temporário existe e não está vazio. Falha ali é uma destas quatro
coisas, e o `detail=` do registo identifica qual:

| `detail=` no registo | Causa | O que confirmar no telemóvel |
|---|---|---|
| `verify: hasVideo=… duration=… planned=…` | A verificação rejeitou o ficheiro: duração fora de [60 %, 200 % + 2 s] do planeado, ou sem pista de vídeo, ou factos codificados fora do pedido (codec/fps/resolução) | `planned` vs `duration` — clips com rampas de velocidade ou transições podem encurtar/alongar; ver `ExportVideoVerification` |
| `verify exception: …` | O `MediaMetadataRetriever`/`MediaExtractor` não abriu o ficheiro (muxer deixou um container inválido em alguns codecs/aparelhos) | Repetir com outra resolução/codec; ler as linhas do export no registo |
| `copy exception: …` | O fornecedor de documentos recusou a escrita (`openOutputStream(uri, "wt")`): Google Drive, SD card, armazenamento cheio, permissão revogada | Escolher uma pasta local («Downloads» do armazenamento interno); ver `freeMb` em `diagnostics.log` |
| `copy: source=X dest=Y` | A cópia terminou com tamanho diferente (X ≠ Y) — escrita parcial | O mesmo: destino diferente; `freeMb` |

Sem o aparelho não é possível dizer qual das quatro foi a `exp-69ada46c` —
**NÃO TESTADO** aqui. Com esta versão, a próxima falha deixa o `detail=` e as
linhas do export no registo persistido (e no topo do relatório), o que fecha a
investigação.

### Checklist (telemóvel)

1. Definições → Diagnóstico: ligar; Exportar um projecto para uma pasta do
   Google Drive sem ligação (ou armazenamento cheio) → falha em FINALIZE.
2. No ecrã de exportação: o **detalhe** («Detalhe: copy exception: …») e o
   **id** (`exp-…`) visíveis; Definições → Diagnóstico: «Último export
   falhado: …» → **Copiar** cola o registo completo com as linhas do export.
3. Gerar tráfego de log (abrir/fechar o editor, fazer scrub 2–3 min) até o
   relatório dizer «log rotated» → o relatório AINDA mostra a secção «Last
   export failure» completa.
4. Exportar com sucesso a seguir → o registo da falha anterior mantém-se
   (é «a última falha»); «Limpar registos» apaga-o.
