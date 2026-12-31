# Auditoria e entrega v0.11.0 — Flame Editor redesign «CARTAZ» (aprovado)

**Data:** 2026-12-31 · **Base:** `main` @ `55956c1` (v0.10.1, versionCode 31)
· **Branch:** `feat/flame-poster-ui` · **PR #32** — **SEM MERGE** (instrução do
dono: PR aberto, CI verde, APK assinado, sem merge).

**Mandato:** redesign «cartaz» APROVADO pelo dono (prints em anexo ao pedido).
Substitui por completo o tema escuro do `DESIGN_SPEC_v1` (grafite/laranja
#FF7A00) e qualquer F3·1 anterior. A especificação canónica passou a ser
[`DESIGN_SPEC_v1.md`](DESIGN_SPEC_v1.md) **v2 «CARTAZ»**.

**Dispositivo do dono:** realme RMX3624, Android 13 (Mali-G57). Nenhum
dispositivo físico estava ligado a esta execução — tudo o que só um telemóvel
prova está marcado **NÃO TESTADO** (checklist:
[`DEVICE_TEST_CHECKLIST_v0.11.0.md`](DEVICE_TEST_CHECKLIST_v0.11.0.md)).

**Suíte JVM:** local (a mesma tarefa da CI, `testReleaseUnitTest`):
**80 classes · 685 testes · 0 falhas**. A v0.10.1 tinha 669; +16 líquidos
(ThemeSchemeTest reescrito 5→10, NOVO WcagContrastTest com 11;
ToolBarCoverageTest 4→4). Nenhum teste existente foi apagado; os dois
actualizados fixavam o design antigo — justificação em cada ficheiro e no §4.

| # | Commit | Ecrã/entrega | Estado |
|---|---|---|---|
| 1 | `0d9db1c` | Tema, tokens, tipografia offline, componentes | **FEITO (JVM provado) · NÃO TESTADO no dispositivo** |
| 2 | `2e6bbc9` | Início (marca+AJUSTES, faixa, título, recentes) | **FEITO · NÃO TESTADO no dispositivo** |
| 3 | `81484ae` | Projetos (lista numerada, barra Início\|Projetos, Presets/Perfil fora) | **FEITO · NÃO TESTADO no dispositivo** |
| 4 | `7a12c20` | Editor escuro (EXPORTAR com sombra, timeline com contorno, 6 categorias) | **FEITO · NÃO TESTADO no dispositivo** |
| 5 | `bc7c4d9` | Folhas, diálogos, definições, exportação | **FEITO · NÃO TESTADO no dispositivo** |
| 6 | `d5089f6` | DESIGN_SPEC v2 «CARTAZ» + versionCode 32 | **FEITO (docs/aapt provado)** |
| 7 | `95b1c6a` | Fixes da compilação local (RectangleShape, ícone KEYFRAMES, WCAG hairlines) | **FEITO (suíte 685/0)** |

**CI (código, run #52980330476, commit `95b1c6a`)** e **CI (head final do
PR, run #52981222782, commit `785e2d3`)** — ambas **completed/success** no
workflow «Android Release APK» (`pull_request`): `testReleaseUnitTest`
verde, `assembleRelease` assinado com as secrets do repositório,
`apksigner verify` **Verifies / v2 scheme true**. O passo «Publish to
GitHub Release» fica skipped fora da main — SEM merge, como pedido.

**APK assinado ENTREGUE** (artefacto `FlameEditor-release-apk` da run
#52981222782, commit `785e2d3`): `FlameEditor-v0.11.0-release.apk` —
sha256
`e4d40ad1364b3a57984132121cf0b6b9888a92170b790bdb66abffc4862db4df`
(o `.sha256` do artefacto bate certo). Verificado NESTA execução depois de
descarregado: `aapt` → versionCode **32**, versionName **0.11.0**, label
«Flame Editor»; `apksigner` → **Verifies, v2 true**, certificado
`CN=One Video G, OU=Mobile, O=One Video G, L=Luanda, C=AO` — a MESMA
keystore das secrets da v0.10.1 → instala por cima como actualização.
(O artefacto da run do código `95b1c6a` tem sha256
`d072c7db7c956effa872f907b839664e1a1dfb34ea6a9e5bf60050be20b98354` —
mesmo código, builds não-reprodutíveis por timestamps.)
Verificação local antes da CI: `assembleRelease` OK, APK não assinado com as
mesmas propriedades (sha256
`c97d51c4cb9a5d52ac07256eda6161fbe959ba93c17308993d4271f53cdf12e4`).

---

## §1 Âmbito provado por ficheiro (diff vs `main`)

**SÓ UI/recursos/docs/testes/version.** `git diff main --name-only` (39
ficheiros): `ui/**` (13 ficheiros Compose), `MainActivity.kt` (encaminhamento
de temas por destino), `res/font` (4 ttf), `res/values*` (strings/cores),
`assets/licenses` (3 OFL), 2 drawables REMOVIDOS (`ovg_logo.png`,
`ovg_home_banner.webp`), 3 ficheiros de teste, `docs`, `app/build.gradle.kts`
(versionCode/Name), workflow (APP_VERSION).

**Zero ficheiros de pipeline/lógica/dados tocados** — verificado por grep
sobre o diff: `EditorViewModel`, `ExportEngine`, `ExportManager`,
`MediaImporter`, `ClipGlEffects`, `TransitionShaders`, `KeyframeEvaluator`,
`AudioTimeline`, `OverlayEditing`, `TextSegmentPlanner`, `AnimatedTextOverlay`,
`PreviewResilience`, `TimelineClips`, `ProjectMath`, `data/`, `diag/`, …
todos intocados. `PreviewStage.kt` e `OverlayCanvas.kt` intocados (preview e
gizmos). `OverlayTextRender.kt` intocado — **os estilos/letras dos textos que
o utilizador põe no vídeo não mudaram**. `AndroidManifest.xml` e
`libs.versions.toml` intocados — **sem dependências novas**. `mipmap-*`
intocado — **ícone da app mantido**.

## §2 O que cada ecrã recebeu

**Tema (1):** tokens #F23A12/#111010/#FAF8F5/#4A453D/#C9C3BF; vinheta clara
radial #FFFFFF(45%)→#E9E2DE; editor escuro radial #1D1B1A→#050505 com texto
#FAF8F5/secundário #C9C3BF. Dois esquemas M3 completos (36/36 slots).
Letras OFFLINE embutidas (Inter Tight 800, Noto Serif Italic, Noto Sans Mono
400+700), licenças OFL dentro do APK (`assets/licenses/`, confirmado no
unzip). PosterButton: laranja + contorno preto 2dp + **sombra sólida 5dp sem
desfoque**, desce ao premir (100 ms, draw phase); secundário transparente
1dp; cantos rectos no sistema inteiro; toque 48dp.

**Início (2):** cabeçalho marca (bloco laranja + «FLAME EDITOR») + AJUSTES;
faixa «EDITOR DE VÍDEO / OFFLINE ✦ 2026» de borda a borda entre linhas;
«Corta. Cria. Evolui.» com «Evolui.» em Noto Serif Italic e risco laranja;
NOVA COMPOSIÇÃO; PROJETO VAZIO; RECENTES por linhas com miniatura real.
SAIU: logo «OG», banner, imagem antiga, animação do wordmark.

**Projetos (3):** lista numerada (01…), hairlines, menu renomear/apagar por
linha; barra inferior **Início | Projetos** com risco laranja no seleccionado.
**Presets e Perfil: O QUE FAZIAM** — nada; eram dois ecrãs placeholder
«Em desenvolvimento» (sem função real, prometiam algo inexistente). Pela
regra do cartaz (nenhum botão sem função) foram **removidos**. O (+) central
também saiu — criar continua em NOVA COMPOSIÇÃO (mesma guarda
anti-duplicação v0.5.2/v0.5.6). Nenhuma funcionalidade se perdeu.

**Editor (4):** fundo radial escuro; EXPORTAR com sombra sólida e texto
PRETO sobre laranja; transporte com timecode mono (dígitos tabulares),
botões 48dp; timeline com contorno 1dp e playhead laranja; cantos rectos nos
blocos; régua com ticks #C9C3BF/#6B6560; ferramentas em **6 categorias** —
Editar (Camadas, Cortar, Dividir, Velocidade, Rampa) · Media (**Importar
vídeo** pelo importLauncher partilhado + Imagem) · Áudio · Texto · Efeitos
(Efeitos, Profundidade, Estilo) · Ajustar (Formato, Cor, Curvas, Volume).
KEYFRAMES continua contextual (painel de transformação). Cada folha lista
só funções que existem — garantido pelo `ToolBarCoverageTest`.

**Folhas/definições/exportação (5):** todas as `ModalBottomSheet` com cantos
rectos explícitos; botões Material das folhas com `RectangleShape` (o default
é pill); onda de ganho de áudio na paleta (era teal); exportação com
INICIAR = PosterButton, cancelar/repetir = secundários, campo de nome recto;
Ajustes (shell claro) com painéis de contorno 1dp, chips 48dp, rádios
laranja; diagnósticos com secundários. `LegacyCompat.kt` apagado — nenhum
símbolo do tema antigo resta.

## §3 Testes

| Ficheiro | Acção | Justificação |
|---|---|---|
| `WcagContrastTest.kt` | **NOVO (11 testes)** | Regra pedida: WCAG texto ≥4.5:1 (todos os pares reais dos dois esquemas: preto/papel, secundário/papel+vinheta, branco quente/fundos do editor, #C9C3BF/fundos, preto sobre laranja, erros), componentes ≥3:1 (laranja e contornos), e a **proibição do texto laranja pequeno sobre claro documentada com a razão** (≈3.6:1 < 4.5:1). Hairlines #C9C3BF são separadores decorativos (WCAG 1.4.11 aplica-se a limites de componentes interactivos — esses usam contorno preto, 15.3:1). |
| `ThemeSchemeTest.kt` | **Actualizado (5→10)** | Fixava o tema escuro antigo (#FF7A00, #12141A, #ECEBF0). Agora fixa os DOIS esquemas cartaz (slots exactos, tokens crus, formas canto-0, tipografia por papéis). A força do lock mantém-se ou aumenta. |
| `ToolBarCoverageTest.kt` | **Actualizado (4→4)** | Fixava a barra plana de 15 botões (v0.8.1). Agora fixa o mapa de categorias: cada `Tool` em exactamente uma categoria (excepto KEYFRAMES contextual), categorias canónicas não vazias, ícones/labels, **ASPECT alcançável** (o caso realme RMX3624). A garantia «nenhuma ferramenta desaparece» mantém-se. |
| Restantes 77 classes | **Intocadas** | Suíte v0.10.1 (669) toda verde — lógica de edição/preview/export não mudou. |

## §4 Proibido/permitido — verificação

- Sem botões falsos: os dois placeholders removidos; categorias todas com
  funções reais (§2). «Ver todos» abre o separador Projetos (função real).
- Nada copiado de kizuri-studio.me: nenhum URL/recurso desse domínio no repo
  (`git grep -i kizuri` = 0). Marca própria: bloco laranja + texto.
- Ícone da app mantido (mipmap intocado); o antigo logo IN-APP saiu.
- Formato dos projectos intocado (`OvgProject.kt`/`ProjectRepository.kt`
  fora do diff; `ProjectJsonTest`/`ProjectMigrationTest` verdes).
- Retrato/paisagem/letra grande: branch compacta scrollável do editor
  mantida (v0.5.4/v0.5.5); listas scrolláveis; texto quebra; nada fixo em px.
  **NÃO TESTADO no dispositivo** — items 9-11 do checklist.

## §5 NÃO TESTADO (tudo o que exige telemóvel)

Todo o visual renderizado (contrastes percepcionais, tamanhos reais, a
animação «desce ao premir», a vinheta), os fluxos touch (importar, folhas,
timeline com o dedo), retrato/paisagem/letra grande, exportação no
dispositivo, e as regressões visuais do v0.10.1 (desfoque, miniaturas do
ruler). Ver o checklist — **o que não for testado lá é NÃO TESTADO**.
