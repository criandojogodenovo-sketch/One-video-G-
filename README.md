# Flame Editor

**Flame Editor** (nome visível desde a v0.10.0; antes "One Video G") é um
editor de vídeo Android mobile-first, offline-first, com exportação real de
MP4. Construído com Kotlin, Jetpack Compose e Media3 (ExoPlayer +
Transformer). Fluxos de edição inspirados nas apps populares, com identidade,
arquitectura e interface próprias.

**Flame Editor** (visible name since v0.10.0; previously "One Video G") is a
mobile-first, offline-first Android video editor with real MP4 export, built
with Kotlin, Jetpack Compose and Media3.

![icon](design/one-video-g-icon-512.png)

## Estado actual: v0.10.0 (PR #27, em revisão)

A `main` está em **v0.9.4** (versionCode 29). O **PR #27**
(`feat/flame-editor-v0.10.0`, aberto) traz:

- **Renomeação visível para "Flame Editor"** (pt/en, UI + APK; sem mudança de
  `applicationId`, assinatura ou formato de projecto), versionCode 30;
- **Correcções auditadas com testes RED→GREEN** (ver
  `docs/AUDIT_v0.10.0.md`): divisão (split) consciente de rampas de
  velocidade; durações da timeline conscientes de rampas; miniaturas
  regeneradas nas duas metades após divisão; commits de projecto com gate de
  estado (protecção contra concorrência undo/autosave); pegas de corte
  conscientes de rampas;
- Suite de testes: **589 testes JVM na main → 615 no PR #27** (0 falhas).

## Funcionalidades implementadas (v0.9.4 + PR #27)

- **Projectos**: criar, abrir, renomear, apagar; autosave JSON atómico;
  recuperação após interrupções; detecção de ficheiros em falta
  (reassociar/remover); miniaturas.
- **Importação**: vídeo, áudio e imagens via SAF (sem permissões largas de
  armazenamento); miniaturas limitadas e em cache.
- **Timeline multi-pista**: régua de scrub, pista de vídeo com miniaturas
  proporcionais, pistas de áudio independentes e lanes de sobreposição;
  corte com fine-tuning, divisão na posição de reprodução, reordenar,
  apagar, zoom, undo/redo (40 níveis), playhead único partilhado.
- **Pré-visualização = exportação** (`docs/PREVIEW_EXPORT_PARITY.md`):
  a preview usa a mesma matemática/planos/GLSL do export — efeitos, rampas de
  velocidade, transições, curvas de cor, profundidade 2.5D e câmara virtual,
  texto animado e sobreposições com fotogramas-chave.
- **Ferramentas** (16, em sheets contextuais): camadas; corte; divisão;
  volume; velocidade; **rampas de velocidade**; formato; cor; **curvas de
  cor**; **efeitos 2D** (blur/vinheta/nitidez); **transições entre clipes**;
  **profundidade 2.5D + câmara + estilos de overlay**; texto e imagem
  sobrepostos (com fotogramas-chave e animação por palavra/letra); áudio.
- **Áudio multipista**: importar, mover, cortar, volume por keyframes (gain
  automation), crossfade, noise gate, mixagem idêntica em preview e export.
- **Exportação real**: MP4 H.264/AAC via Media3 Transformer; 720p/1080p;
  qualidade (bitrate); destino SAF escolhido pelo utilizador; serviço em
  primeiro plano com progresso real e cancelamento; validação pós-export;
  a taxa de fotogramas segue a origem (selector de FPS é fase futura). **100%
  offline.**
- **Diagnósticos no dispositivo**: registo sanitizado com toggle,
  estatísticas e relatório (copiar/exportar) — `docs/DIAGNOSTICS.md`.
- **Idiomas**: Português e Inglês completos, seletor nas definições,
  predefinição do sistema, persistido (per-app locales).

## Design (alvo)

A identidade visual nova está especificada em
[`docs/DESIGN_SPEC_v1.md`](docs/DESIGN_SPEC_v1.md) (especificação canónica do
ALVO). A lacuna actual → alvo está tabelada com provas por ficheiro em
[`docs/UI_GAP_AUDIT.md`](docs/UI_GAP_AUDIT.md). Implementação faseada (F3:
tokens → hub/navegação → workspace → timeline → inspector → export → motion),
um PR de cada vez com aprovação prévia.

## Download — APK assinado

O APK release assinado é publicado automaticamente em cada push para `main`:

1. Separador **Actions** no GitHub → workflow **Android Release APK**.
2. Artifact `OneVideoG-release-apk` (requer sessão iniciada no GitHub), **ou**
3. Release "latest" →
   `https://github.com/criandojogodenovo-sketch/One-video-G-/releases/tag/latest`
   (download directo do `.apk`; a partir da v0.10.0 o ficheiro chama-se
   `FlameEditor-v0.10.0-release.apk`).

Instalação: transferir o `.apk`, tocar nele, autorizar instalação de origem
desconhecida se pedido. A assinatura é verificada pelo Android.

## Arquitectura (resumo)

```
app/src/main/java/com/onevideog/editor/
├── data/          # modelos (kotlinx.serialization), repositório de projectos, definições
├── diag/          # sistema de diagnóstico no dispositivo (registo sanitizado)
├── editor/        # lógica pura testável (timeline, ramps, curvas, transições, áudio),
│                  # ViewModel, MediaImporter, ExportManager/Engine/Service (Media3)
└── ui/            # Compose: home (hub), editor (preview+timeline+sheets), export, settings
```

- **Media3 1.4.1**: ExoPlayer (pré-visualização), Transformer (exportação),
  efeitos oficiais + shaders/planos próprios partilhados entre preview e
  export (paridade por construção).
- **FFmpeg/NDK**: não usados (ver `PRODUCT_ANALYSIS.md`).
- **Licenças**: tudo Apache 2.0 (AndroidX/Media3/kotlinx). Sem componentes
  copyleft no binário.

## Desenvolvimento

```bash
./gradlew assembleRelease        # APK release assinado (requer segredos de assinatura no ambiente)
./gradlew testReleaseUnitTest    # 589 testes na main; 615 com o PR #27
./gradlew lintDebug              # lint
```

CI: `.github/workflows/android-apk.yml` — testes → `assembleRelease` →
`apksigner verify` → artifact → release `latest` (só em `main`).

Assinatura: ver `docs/RELEASING.md` (keystore NUNCA commitado; segredos em
GitHub Secrets).

## Privacidade

Sem conta, sem rede, sem telemetria. Projectos e vídeos ficam no
dispositivo. A exportação escreve apenas no local que o utilizador escolhe.

## Roadmap

1. Design F3 (tokens + tema + hub) — ver `docs/DESIGN_SPEC_v1.md`.
2. Testes contínuos em dispositivo físico (checklists em `docs/`).
3. Fases F4/F5 conforme a spec (FPS selector, etc.) — fora de fase por agora.

Consulte `PRODUCT_ANALYSIS.md` para a análise de produto e critérios de
aceitação.
