# Auditoria de Contraste WCAG 2.1 — Flame Editor v0.10.0-rc.1

**Data:** 2026-12-30 · **Base auditada:** head do PR #27 (`feat/flame-editor-v0.10.0`)
@ `7e2f3e9` — o código exacto do APK **v0.10.0-rc.1** (release de teste; CI run
52680262629, verde) que produz os prints do proprietário.

**Motivação (bugs PROVADOS em dispositivo, por prints do proprietário):** título
da home escuro sobre escuro; "Seus projetos" ilegível; "Em desenvolvimento"
(Presets/Perfil) quase invisível; botões do diagnóstico quase pretos. Os quatro
casos são reproduzidos abaixo a partir do código (todos no **Grupo A**).

**Método:** análise estática dos ecrãs Compose (`app/src/main/java/.../ui`) +
cálculo dos rácios com a fórmula WCAG 2.1 (luminância relativa
L = 0.2126R + 0.7152G + 0.0722B com canais linearizados;
rácio = (L₁+0.05)/(L₂+0.05)). A aritmética foi executada por script local
(não entra no PR — este PR é docs-only); cada valor abaixo é o resultado
impresso do cálculo, com alfas compostos
(eff = α·fg + (1−α)·bg) quando aplicável.

**Limiares:** corpo ≥ **4.5:1** · texto grande (≥ 24 sp normal / ≥ 19 sp bold)
≥ **3:1** (WCAG 1.4.3) · componentes e gráficos não-texto ≥ **3:1**
(WCAG 1.4.11). Estados desactivados: o WCAG 1.4.3 **isenta** componentes
inactivos, mas o requisito do proprietário é que o estado desactivado continue
perceptível — por isso ficam listados (Grupo B).

**NÃO TESTADO:** medição em dispositivo (colorimetria do ecrã real). Os rácios
são calculados a partir das cores do código; a cadeia `Text` → `LocalContentColor`
→ `Color.Black` está provada no código-fonte do material3 1.3.0 usado pela app
(provas no §Causa raiz). Os prints do proprietário confirmam em dispositivo os
quatro casos reportados.

---

## Causa raiz (sistémica, explica quase todos os casos)

**1. `Text(...)` sem `color =` herda `LocalContentColor`, cujo default em
material3 é `Color.Black` — e a app nunca providencia contentColor fora dos
componentes M3.**

Provas (código da app + código-fonte material3 1.3.0, Compose BOM 2024.09.03):

- A app **não usa `Scaffold`** (grep = 0 em `app/src/main/java`); os ecrãs são
  `Box/Column` + `.background(...)` (ex.: `ProjectsScreen.kt:150-160`,
  `EditorScreen.kt:210-213`, `SettingsScreen.kt:55-59`).
- material3 1.3.0, `ContentColor.kt:33`:
  `val LocalContentColor = compositionLocalOf { Color.Black }`.
- material3 1.3.0, `Text.kt:112`:
  `val textColor = color.takeOrElse { style.color.takeOrElse { LocalContentColor.current } }`.
- Componentes M3 (ModalBottomSheet, AlertDialog, Button, TextButton, FilterChip,
  TopAppBar, OutlinedTextField, DropdownMenuItem) providenciam o seu próprio
  `LocalContentColor` (ex.: `ModalBottomSheet.kt:126`
  `contentColor: Color = contentColorFor(containerColor)`; `Surface.kt:97-98`) —
  os textos dentro deles resolvem a `onSurface`/`primary`/etc. e **passam**.

Resultado: cada `Text` sem cor explícita dentro de um contentor **próprio**
desenha a **preto** (#000000) sobre fundos `#050505`/`#12141A`/`#1A1D24`.

**2. Estados desactivados por `graphicsLayer { alpha = 0.45f }`**
(`Visuals.kt:159` GlazedOrangeButton, `Visuals.kt:190` GraphiteButton): todo o
botão — contentor + label — esbate para 45% sobre um fundo quase preto; o próprio
botão cai para 1.07–2.94:1 contra a página (limiar 3:1 de componente) —
GlazedOrangeButton 1.99–2.94 conforme o extremo do gradiente, GraphiteButton
1.07.

**3. Defaults desactivados do material3** (Button/OutlinedButton:
contentor `onSurface` @ 12% + label `onSurface` @ 38% — `Button.kt:590-601`,
tokens `DisabledContainerOpacity 0.12` / `DisabledLabelTextOpacity 0.38`):
effective ~3.1:1 sobre a sheet.

---

## Top-5 piores (todos ~1:1 — texto preto sobre fundo quase preto)

| # | Elemento | Ficheiro:linha | Rácio |
|---|---|---|---|
| 1 | "Seus projetos" | `ProjectsScreen.kt:335` | **1.03:1** |
| 2 | "Em desenvolvimento" (Presets/Perfil) | `ProjectsScreen.kt:797` | **1.03:1** |
| 3 | Título da home "Flame Editor" | `ProjectsScreen.kt:384` | **1.10:1** |
| 4 | Labels dos 3 botões do diagnóstico | `DiagnosticsSection.kt:132/137/142` | **1.14:1** |
| 5 | Nome do projeto no cartão; "Projeto vazio"; cancel/close/retry/ok do export | `ProjectsScreen.kt:675`, `:321`, `ExportScreen.kt:278–347` | **1.14:1** |

Todos abaixo de 4.5:1 **e** de 3:1 — ilegíveis em qualquer tamanho.

---

## Grupo A — texto preto herdado do `LocalContentColor` (18 elementos vivos)

Fundo da home: gradiente `BgElevated #0D0F14 → BgDeep #050505`
(`ProjectsScreen.kt:153-158`); botões/cards graphite: gradiente
`#1A1D24 → #12141A` (`Visuals.kt:186-194` GraphiteButton,
`:194` GraphiteCard/summary `ProjectsScreen.kt:477-482`); editor:
`#050505` (`EditorScreen.kt:210-213`).

| ID | Ecrã | Elemento (string) | Ficheiro:linha | FG | BG | Rácio | Limiar |
|----|------|--------------------|-----------------|----|----|-------|--------|
| A1 | Home | `home_title` "Flame Editor" (título, 21 sp Bold) | `ProjectsScreen.kt:384` | `#000000` | `#0D0F14→#050505` | **1.03–1.10** | 3.0 |
| A2 | Home | `your_projects` "Seus projetos" (16.5 sp) | `ProjectsScreen.kt:335` | `#000000` | `#050505` | **1.03** | 4.5 |
| A3 | Home | `in_development` "Em desenvolvimento" (21 sp) | `ProjectsScreen.kt:797` | `#000000` | `#050505` | **1.03** | 3.0 |
| A4 | Projetos | `tab_projects` (26 sp) | `ProjectsScreen.kt:546` | `#000000` | `#050505` | **1.03** | 3.0 |
| A5 | Projetos | `projects_empty_title` | `ProjectsScreen.kt:566` | `#000000` | `#050505` | **1.03** | 4.5 |
| A6 | Home | `project.name` no cartão | `ProjectsScreen.kt:675` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A7 | Home | `projects_card_title` "Projetos" | `ProjectsScreen.kt:502` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A8 | Home | `empty_project` "Projeto vazio" (GraphiteButton) | `ProjectsScreen.kt:321` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A9 | Diagnóstico | `diag_copy_report` (GraphiteButton) | `DiagnosticsSection.kt:132` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A10 | Diagnóstico | `diag_clear_logs` (GraphiteButton) | `DiagnosticsSection.kt:137` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A11 | Diagnóstico | `diag_export_report` (GraphiteButton) | `DiagnosticsSection.kt:142` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A12 | Export | `cancel` (em fila) | `ExportScreen.kt:278` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A13 | Export | `cancel` (a exportar) | `ExportScreen.kt:298` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A14 | Export | `close` (concluído) | `ExportScreen.kt:319` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A15 | Export | `retry` (falhado) | `ExportScreen.kt:338` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A16 | Export | `ok` (cancelado) | `ExportScreen.kt:347` | `#000000` | `#1A1D24→#12141A` | **1.14–1.25** | 4.5 |
| A17 | Editor | `export_preparing` (a carregar projecto) | `EditorScreen.kt:229` | `#000000` | `#050505` | **1.03** | 4.5 |
| A18 | Editor | `error_project_load` | `EditorScreen.kt:231` | `#000000` | `#050505` | **1.03** | 4.5 |

**Causa:** ver §Causa raiz nº1. **Correcção (no PR F3·1, não agora):**
providenciar `LocalContentColor` (contentColor = `onBackground` do tema novo) na
raiz do `OvgTheme` e/ou cor explícita nos 18 call-sites.

Notas: (a) o botão laranja "Nova composição" (`ProjectsScreen.kt:300-305`) usa
`OnOrange` explícito → PASS (D4); os botões do diagnóstico **parecem**
"desactivados/quase pretos" porque o label é preto invisível sobre graphite —
é exactamente o print do proprietário. (b) `Common.kt:135` (`EmptyState`) tem o
mesmo defeito latente mas é **código morto** (grep = 0 usos). (c)
`OverlayCanvas.kt:1027` é conteúdo do utilizador (texto do overlay com cor
escolhida pelo utilizador) — fora do âmbito da cromática da UI.

## Grupo B — estados desactivados

| ID | Elemento | Ficheiro:linha | Cores efectivas (α composto) | Rácio | Limiar |
|----|----------|-----------------|------------------------------|-------|--------|
| B1a | `export_start` desactivado — contentor laranja @45% | `ExportScreen.kt:351-363` + `Visuals.kt:159` | laranja @0.45 sobre `#050505`: topo `#765323` **2.94** / meio `#763A03` **2.31** / base `#702C05` **1.99** | **1.99–2.94** | 3.0 |
| B1b | `export_start` desactivado — label `OnOrange` @45% | `ExportScreen.kt:359-362` | label `#0E0904` sobre contentor `#763A03` | **2.24** | 4.5 |
| B2 | GraphiteButton desactivado — contentor @45% (sistémico; hoje sem uso desactivado) | `Visuals.kt:190` | `#0E1013` sobre `#050505` | **1.07** | 3.0 |
| B3 | `trim_apply` / `text_add` desactivados (M3 Button default) | `ToolSheets.kt:164` + `OverlaySheets.kt:212` | content `#717176` (onSurface@38%) sobre contentor `#26272B` (onSurface@12% sobre sheet `#0B0C10`) | **3.07** | 4.5 |
| B4 | `trans_remove` desactivado (M3 OutlinedButton default) | `ClipSheets.kt:90` | content `#606165` sobre sheet `#0B0C10` | **3.16** | 4.5 |
| B5 | IconButton keyframe desactivado (M3 default) — **PASS** | `OverlaySheets.kt:648,667` | ícone `#606165` sobre `#0B0C10` | **3.16** | 3.0 |

B3/B4/B5: WCAG isenta componentes inactivos; listados porque o requisito do
proprietário é percepção também no estado desactivado. O estado desactivado do
M3 (38%) é o comportamento standard — a correcção em F3·1 é decidir um mínimo
de alfa/par de tokens desactivado que fique ≥ 3:1 perceptível.

## Grupo C — cores explícitas abaixo do limiar

| ID | Elemento | Ficheiro:linha | FG | BG | Rácio | Limiar |
|----|----------|-----------------|----|----|-------|--------|
| C1 | Label não seleccionado da barra inferior (TextFaint, 10.5 sp) | `ProjectsScreen.kt:912` (tint) + `:925` (label) | `#7E828F` | `#1A1D24→#12141A` (pílula, `:835-840`) | **4.40** (topo) – 4.80 (base) | 4.5 |
| C2 | Ícone placeholder de vídeo nos cartões (EdgeLight) | `ProjectsScreen.kt:668` | `#3A3F4C` | `#0B0C10` (surfaceDim, `:659`) | **1.86** | 3.0 |
| C3 | Ticks menores da régua da timeline | `TimelineStrip.kt:415` | `#565964` | `#15171E` (surfaceVariant@0.4 sobre surface, `:325`) | **2.56** | 3.0 |
| C4 | Ticks de segundo (isLabel) — **PASS** | `TimelineStrip.kt:414` | `#8A8D98` | `#15171E` | **5.41** | 3.0 |
| C5 | Botão destrutivo (apagar) — label branco sobre vermelho, 14.5 sp SemiBold | `Common.kt:241-250` + `:433-450` | `#FFFFFF` | `#E2574C` (error) | **3.68** | 4.5 |

**Causas:** C1 — o token `TextFaint #7E828F` (`Theme.kt:44`) é mais escuro do
que o alvo da spec (`#A2A8AF`); marginal só no topo do gradiente da pílula.
C2 — `EdgeLight #3A3F4C` (`Theme.kt:39`) é uma cor de **borda** usada como tint
de ícone. C3 — tick `#565964` sem par com o fundo da régua. C5 — `onError =
Color.White` (`Theme.kt:88`) sobre `error #E2574C` (`Theme.kt:46`): nenhum par
do esquema actual garante ≥ 4.5:1 (nota: o alvo `#E5484D` dá 3.92 —
também falha; F3·1 precisa ou de um vermelho mais escuro para o contentor, ou
de `onErrorContainer #F6B5AE` sobre `errorContainer #3A1512`, que dá **4.51**).

## Grupo D — pares verificados que PASSAM (fecho da varredura)

| ID | Par | Ficheiro:linha | Rácio | Limiar |
|----|-----|-----------------|-------|--------|
| D1 | `onBackground/onSurface #ECEBF0` sobre `#050505` | `Theme.kt:42,71,73` | **17.19** | 4.5 |
| D2 | `onSurfaceVariant #B4B6C2` sobre `#050505` | `Theme.kt:43,75` | **10.10** | 4.5 |
| D3 | `OrangeMid #FF7A00` (links "ver todos") sobre `#050505` | `ProjectsScreen.kt:343` | **7.80** | 4.5 |
| D4 | `OnOrange #1A0E02` sobre gradiente laranja (pior extremo `#F25C05`) | `Visuals.kt:138` + `:50-54,163` | **5.70** | 4.5 |
| D5 | Textos de diálogo/sheet (`onSurface` sobre `surface #12141A` / sheet `#0B0C10`) | `Common.kt:81-92` + `ToolSheets.kt:72` | **15.52–16.48** | 4.5 |
| D6 | Chip seleccionado: `onPrimaryContainer #FFB347` sobre `primaryContainer #3A2206` | `Common.kt:389-394` + `Theme.kt:56-57` | **8.35** | 4.5 |
| D7 | Frase do banner: branco sobre scrim preto @0.94 | `ProjectsScreen.kt:443-460` | **19.17** | 3.0 |
| D8 | Labels de segundos da régua (`onSurfaceVariant` sobre `#15171E`) | `TimelineStrip.kt:429-433` | **8.87** | 4.5 |
| D9 | `onPrimary #1A0E02` sobre `primary #FF7A00` | `Theme.kt:54-55` | **7.26** | 4.5 |

## Contagem da varredura (fecho: TODOS os ecrãs)

`Text(` call-sites em `app/src/main/java/com/onevideog/editor/ui`:
**254** (145 com `color =` explícita + 109 sem cor).

- **18 sem cor, em contentores próprios** → desenham `#000000` → **Grupo A**
  (home/hub, editor, export, diagnóstico).
- **88 sem cor, dentro de componentes M3** (ModalBottomSheet ×7 ficheiros de
  sheets, AlertDialog, Button/TextButton, FilterChip, TopAppBar,
  OutlinedTextField, DropdownMenuItem) → resolvem a `onSurface`/`primary`/
  `OnOrange` → PASS (D5/D6/D9).
- **1 código morto** (`Common.kt:135` EmptyState — sem usos).
- **1 wordmark com Brush laranja** (`Visuals.kt:280-296`) → PASS.
- **1 conteúdo do utilizador** (`OverlayCanvas.kt:1027`).
- Dos 145 com cor explícita: falham **C1** (4.40 marginal), **C5** (3.68) e
  **B1b/B3/B4** (estado desactivado); o resto passa (Grupo D).
- Ícones/gráficos não-texto verificados: C2 (1.86 FAIL), C3 (2.56 FAIL),
  C4 (5.41 PASS), B5 (3.16 PASS), chevrons TextFaint sobre graphite (4.40–4.80,
  PASS 3:1), ícones `onSurfaceVariant` (10.10, PASS).

**Total: 29 casos FAIL** (18 do Grupo A + 7 do Grupo B + 4 do Grupo C;
B5 e C4 passam) — todos com ficheiro:linha, cores e rácio acima.

## Correcção — destinada ao PR F3·1 (feat/flame-design-system), NÃO a este PR

1. **Tema novo + tokens DESIGN_SPEC_v1** substituem a paleta actual
   (`#050505`-série → `#111315`-série; texto `#F4F5F6`/`#A2A8AF`).
2. **Causa nº1 mata-se na raiz:** providenciar `LocalContentColor` no
   `OvgTheme` (raiz, contentColor = token de texto sobre fundo) e/ou cor
   explícita nos 18 call-sites — resolve os 4 prints do proprietário e os
   outros 14 do Grupo A.
3. **Estado desactivado:** par de tokens dedicado (contentor e label) que
   garanta ≥ 3:1 do botão contra o fundo e legibilidade do label — substitui o
   `alpha 0.45` e cobre B1/B2; para os M3 (B3/B4) definir `ButtonDefaults`
   com cores desactivadas próprias.
4. **Grupo C:** `TextFaint`→`#A2A8AF` (C1), tint de ícone de placeholder
   ≠ `EdgeLight` (C2), tick da régua claro o suficiente (C3), par destrutivo
   ≥ 4.5:1 (C5 — ex. `errorContainer #3A1512` + `onErrorContainer #F6B5AE`).
5. **Testes JVM novos (exigidos):** `ContrastTokensTest` (JVM, sem dispositivo)
   sobre os tokens do tema novo — para cada par vivo (texto×fundo, incluindo os
   pares dos Grupos A–C acima): **corpo ≥ 4.5:1, texto grande ≥ 3:1, não-texto
   ≥ 3:1**, com a fórmula WCAG 2.1 implementada no teste (a mesma desta
   auditoria). Manter listada a correspondência slot-a-slot dos 36 slots no
   `ThemeSchemeTest` (única alteração a testes existentes permitida).
