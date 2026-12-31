# UI Gap Audit — Flame Editor (estado actual → DESIGN_SPEC_v1)

> **⚠️ OBSOLETO (2026-12-31, v0.11.0):** este audit mede o código contra o
> tema escuro da DESIGN_SPEC **v1**, substituído pelo redesign «cartaz»
> APROVADO pelo proprietário. O alvo canónico passou a ser
> [`docs/DESIGN_SPEC_v1.md`](DESIGN_SPEC_v1.md) (v2 «CARTAZ»). Mantido por
> valor histórico; NÃO usar como alvo de conformidade.

**Data:** 2026-12-30 · **Base auditada:** `main` @ `5074ee0` (v0.9.4,
versionCode 29). Onde o PR #27 (`feat/flame-editor-v0.10.0`, aberto) já muda
algo, está assinalado.

**Método:** leitura do código Compose e dos recursos. Cada estado actual tem
**PROVA por ficheiro:linha** no `main`. Provas "grep = 0" são procuras
exaustivas no código (`app/src/main/java`) sem resultados — listadas no
final.

**Fases** (ver `DESIGN_SPEC_v1.md` §0): F3 passo 1 = tokens+tema+hub+
navegação (porta "F2 APROVADO"); depois F3 workspace, F3 timeline,
F3 inspector, F3 export, F3 motion — **um PR de cada vez**. F4/F5/F7 estão
fora de fase.

## Tabela de lacunas

| # | Ecrã/Componente | Estado actual (PROVA) | Alvo (spec) | Fase | Risco |
|---|---|---|---|---|---|
| 1 | Nome visível | `app_name` = "One Video G" (`res/values/strings.xml:4`, `res/values-pt/strings.xml:4`) — PR #27 já muda para "Flame Editor" (pendente) | Flame Editor (pt/en, UI+APK) | PR #27 | Baixo — `LocalizationTest` já actualizada no PR #27 |
| 2 | Paleta neutra | Fundo `#050505` (BgDeep), elevada `#0D0F14`, graphite `#12141A`/`#1A1D24`, borda `#3A3F4C` (`ui/theme/Theme.kt:27-39`) | Fundo `#111315`, superfície `#191C20`, elevada `#22262B`, bordas `#30353B` | F3 passo 1 | Médio — `ThemeSchemeTest` piná os 36 slots do esquema; paleta muda por decisão (lista completa a reportar no PR) |
| 3 | Cor de texto | `#ECEBF0` primário / `#B4B6C2` secundário / `#7E828F` faint (`Theme.kt:42-44`) | `#F4F5F6` / `#A2A8AF` | F3 passo 1 | Baixo |
| 4 | Laranja (acento) | `#FF7A00`/`#FFB347`/`#F25C05` em **gradiente laranja vidrado** aplicado a TODOS os botões primários, wordmark e cards (`Visuals.kt:50-54` `OvgOrangeBrush`, `:147-173` `GlazedOrangeButton`, `:236-296` wordmark; `ProjectsScreen.kt:296,470`) | `#FF6B35` **SÓ** activo/primário/playhead/progresso/foco; highlight `#FF8A50`; **maioria dos botões neutra** | F3 passo 1 + todos os ecrãs F3 | **Alto** — é a identidade inteira; toca cada ecrã (hub, editor, export) e o gradiente não existe no alvo |
| 5 | Semânticos de estado | Erro `#E2574C`, sucesso `#55B882` (`Theme.kt:46-47`); **sem aviso, sem info** (grep = 0) | Erro `#E5484D`, sucesso `#42C98A`, aviso `#E6B85C`, info `#6DA9FF` | F3 passo 1 | Baixo |
| 6 | Tipografia | `FontFamily.SansSerif` = Roboto do **sistema**, zero ficheiros em `res/font`, **sem tnum** (grep = 0); escala actual 10.5–34 sp (`ui/theme/Type.kt:18-103`) | Inter **embutida offline** (`res/font`, OFL incluída), 400/500/600/700, **tnum** em timecodes/valores, corpo 14 sp / secundário 12–13 / labels ≥11 / títulos 20–24 | F3 passo 1 | Médio — acréscimo de peso no APK (4 ficheiros de fonte), todos os `TextStyle`, escala encolhe (34→24 sp máx.) |
| 7 | Ícones | Material Icons **filled** em toda a UI (74 usos `Icons.Filled.*` só em `ui/`); laranja disperso em tint | Traço fino **Lucide (ISC)** convertido em vectors, activos laranja, **sem dependências novas** | F3 (com tokens) | Médio — ~74 pontos de uso, conversão vector-a-vector |
| 8 | Raios | Botões 18 dp (`Visuals.kt:150,180`), botões do hub 20 dp (`ProjectsScreen.kt:296,470`), cards 20–22 dp (`:423,470,633`), bottom bar 24 dp (`:820`), shapes base 8/12/18/24/30 (`Type.kt:106-112`), input export 14 dp (`ExportScreen.kt:238`) | Botões 8–10, inputs 8, cartões 12–14, painéis 12–16, modais 16–20 dp | F3 passo 1 | Baixo — valores default nos componentes partilhados |
| 9 | Motion | Nav 280/180/220 ms tween com easing default (`MainActivity.kt:88-98`); tabs 240/160 ms (`ProjectsScreen.kt:164-167`); press = spring (`Visuals.kt:106-123`); **sem CubicBezierEasing custom** (grep = 0); **não respeita animator duration scale 0** (grep = 0) | press 80–120, foco 100–150, painel 180–240/150–200, sheet 220–280, tabs 160–220, modal 180–240, páginas 250–350 ms; easings (0.2,0,0,1)/(0,0,0,1)/(0.4,0,1,1); **scale 0 → sem animações**; nunca no caminho decode/preview/export | F3 motion | Médio — cada transição da app; garantir que nenhuma animação entra na pipeline de render |
| 10 | Glass | **Nenhum** glass: gradientes + hairlines "no RenderEffects, no blurs" (`Visuals.kt:42-47`) — bom para GPUs fracas | Pseudo-glass **subtil** (scrim translúcido + borda) por defeito; blur real só API 31+ atrás de flag medida no dispositivo; **nunca** sobre timeline/preview/inspector | F3 | Baixo-médio — o "sem blur" actual já cumpre a regra de perf; falta o padrão pseudo-glass |
| 11 | Layout do editor | Compacto via `BoxWithConstraints` `maxHeight < 660.dp` → scroll (`EditorScreen.kt:202-203,291-306`) — **sem WindowSizeClass** (grep = 0); preview com `weight(1f)` e piso 140 dp ✓ (`:308-316`); timeline inferior ✓ (`:275`); inspector em `ModalBottomSheet` ✓ (`ToolSheets.kt:72`); **barra de ferramentas plana** horizontal scrollável com 16 ícones (`EditorScreen.kt:531-549,558-565`) | Preview prioritário ✓, timeline inferior ✓, inspector bottom sheet ✓; ferramentas **por categorias** (Media/Áudio/Texto/Efeitos/Editar/Ajustar); **WindowSizeClass**; landscape optimizado + portrait 100%; sem orientation lock ✓ | F3 workspace (+ timeline/inspector) | **Médio-alto** — reestruturação do chrome do editor; histórico de colapso do palco (v0.5.4/v0.5.5) exige testes de layout |
| 12 | Hub | 5 tabs; **Presets e Perfil são placeholders "In development" sem função** (`ProjectsScreen.kt:197-198,759-797`; `strings.xml:38-39`) → viola "nenhum botão sem função real"; **sem pesquisa** (grep = 0); cartão com clipes+duração+data, **sem resolução** (`ProjectsScreen.kt:617,682-684`) | Manter criar/renomear/apagar/recuperar ✓; acrescentar **pesquisa**; metadados (duração/resolução) no cartão quando existirem no formato; **sem contas** (tab Perfil placeholder contradiz) | F3 (hub no passo 1) | Baixo-médio — remover tabs vazios muda a navegação e strings |
| 13 | Export | 720p/1080p ✓ (`ExportScreen.kt:190-196`; `SettingsRepository.kt:82-85`); qualidade LOW/MED/HIGH = bitrate real ✓ (`ExportConfig.kt:39-40`); destino SAF ✓ `CreateDocument` (`ExportScreen.kt:113`); progresso+cancelamento ✓ (`:274-299`); **FPS: nota "segue o vídeo original", sem selector** ✓ (`strings.xml:222`) — conforme (FPS é F4); pós-export: Done só "Fechar" (`:308-321`) — **sem abrir/partilhar/reproduzir**; sem estimativa de tamanho | Opções apenas reais ✓; pós-export **abrir/partilhar/reproduzir**; estimativa de tamanho **só se calculável** | F3 export | Baixo |
| 14 | Navegação | `NavHost` 4 destinos: home → editor/{projectId} → export/{projectId}, + settings (`MainActivity.kt:88-139`) | Mesma estrutura; motion/dimensões da spec | F3 passo 1 | Baixo |
| 15 | Definições + Diagnósticos | Idioma system/pt/en + resolução default (`SettingsScreen.kt:76-113`); diagnóstico com toggle/estatísticas/copiar+exportar relatório (`DiagnosticsSection.kt:53+`) — tudo com função real | Manter função; só aplicar tokens/estilo | F3 passo 1 | Baixo |
| 16 | Wordmark/hero do hub | Wordmark "O"/"G" animado 64 sp + banner hero (`ProjectsScreen.kt:422-462,282-289`; `Visuals.kt:236-296`) | Identidade Flame Editor; logo proposto no PR `feat/flame-icon` (porta F1) — fora do âmbito dos docs | F1/F2 (gates) | Baixo — decisão de aprovação, não gap de UI |

## Já conforme (sem acção)

- **Preview prioritário** com piso de 140 dp e chrome limitado (`EditorScreen.kt:308-316,331-338`).
- **Timeline inferior** (`EditorScreen.kt:275` — `TimelineStrip` por baixo do palco).
- **Inspector em bottom sheet** (`ToolSheets.kt:72`, `ClipSheets.kt:67`).
- **Sem orientation lock** (`AndroidManifest.xml:35` — sem `screenOrientation`; `configChanges` tratados).
- **FPS sem selector** + nota honesta (`strings.xml:222`) — selector é F4, não existe (correcto).
- **Sem blur em tempo real** em toda a UI (`Visuals.kt:42-47`).
- **Export por SAF** com progresso/cancelamento reais (`ExportScreen.kt:113,274-299`).
- **App offline, sem contas/rede/telemetria** (sem qualquer dependência de rede no manifesto de permissões).

## Provas "grep = 0" (procuras exaustivas em `app/src/main/java`)

- `tnum` / `tabular` (figuras tabulares): 0 resultados.
- `WindowSizeClass` / `calculateWindowSizeClass`: 0 resultados.
- `CubicBezierEasing` / `Easing(` custom: 0 resultados.
- Pesquisa no hub (`TextField`/`search` em `ProjectsScreen.kt`): 0 resultados.
- Cores de aviso (`#E6B85C`-like) / info (`#6DA9FF`-like) em `ui/theme/`: não existem — só erro/sucesso (`Theme.kt:46-47`).
- `animator duration scale` / `Settings.Global.ANIMATOR_DURATION_SCALE`: 0 resultados.

## Riscos agregados

1. **Risco global mais alto = linha 4 (laranja/gradiente)**: a identidade actual
   é "laranja vidrado em gradiente em quase tudo"; o alvo é neutro com acento
   restrito — a migração é intencionalmente uma mudança de identidade, faseada
   por ecrã, e cada PR de F3 vem com prints antes/depois.
2. **ThemeSchemeTest** piná os 36 slots — a paleta muda por decisão; o PR de
   F3 passo 1 lista a correspondência completa slot-a-slot no relatório.
3. **Layout do editor (linha 11)** é o único risco estrutural (histórico de
   colapso do palco); exige manter os pisos e testes de layout existentes.
