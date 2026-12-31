# Flame Editor — Design Spec v2 «CARTAZ» (ESPECIFICAÇÃO CANÓNICA)

**Estatuto:** documento VINCULATIVO. Redesign «cartaz» **APROVADO pelo
proprietário** (prints em anexo ao pedido, 2026-12). **Substitui por
completo o tema escuro da v1** (grafite/laranja-glazed #FF7A00) e qualquer
trabalho F3·1 anterior. O estado do código segue este ficheiro; conflitos
resolvem-se **a favor deste documento**.

**Base de aplicação:** ecrãs Compose do Flame Editor (repositório
`One-video-G-`). Implementado na branch `feat/flame-poster-ui` (v0.11.0),
um commit por ecrã: tema → Início → Projetos → Editor → folhas/diálogos/
definições/exportação.

---

## 1. Identidade

Nome visível: **Flame Editor** (pt/en, UI + APK). Identidade: **cartaz**
(poster) — papel claro com tinta preta e UM acento laranja avermelhado,
sombra sólida sem desfoque, tipografia offline forte. Duas atmosferas:

- **Shell claro** (Início, Projetos, Ajustes): papel branco quente.
- **Editor escuro** (editor, exportação): radial escuro com texto claro.

A cor é acento e acção — nunca decoração.

## 2. Cores (tokens canónicos)

| Token | Valor | Uso |
|---|---|---|
| `PosterOrange` | `#F23A12` | laranja avermelhado — acção primária, playhead, estado activo |
| `PosterInk` | `#111010` | preto — texto sobre claro, contornos, sombra sólida |
| `PosterPaper` | `#FAF8F5` | branco quente — fundo claro e texto sobre escuro |
| `PosterTextSecondary` | `#4A453D` | texto secundário sobre claro |
| `PosterLine` | `#C9C3BF` | linhas/hairlines (separadores, contornos suaves) |
| `PosterPaperEdge` | `#E9E2DE` | borda da vinheta clara |
| `PosterEditorTop` | `#1D1B1A` | topo do gradiente radial do editor |
| `PosterEditorDeep` | `#050505` | fundo profundo do editor |

### 2.1 Fundos (UMA vinheta suave, nunca gradientes empilhados)

- Shell claro: radial `#FFFFFF` (centro, até 45%) → `#E9E2DE`.
- Editor escuro: radial `#1D1B1A` → `#050505`; texto `#FAF8F5`; secundário
  `#C9C3BF`.

### 2.2 Regras vinculativas do acento

- **Sobre laranja o texto é SEMPRE preto** (`#111010`) — `onPrimary`.
- **Texto laranja pequeno em fundo claro é PROIBIDO** (#F23A12 sobre papel
  ≈ 3.6:1 < 4.5:1 — ver `WcagContrastTest`, que também documenta a razão).
- Laranja permitido em: acção primária (com texto preto), playhead,
  indicador seleccionado, slider/rádio/switch activos, ícones de estado.
- Erro claro `#BA1A1A` (texto branco); erro escuro `#FFB4AB` (texto
  `#410002`). Semânticos ≠ laranja.

## 3. Tipografia (offline, licença OFL incluída na app)

Três famílias embutidas em `res/font` (sem rede, sem Google Fonts, sem
dependências novas); licenças OFL empacotadas em `assets/licenses/`:

| Letra | Ficheiro | Papel |
|---|---|---|
| **Inter Tight 800** | `inter_tight_800.ttf` | títulos (display/headline/title) |
| **Noto Serif Italic** | `noto_serif_italic.ttf` | destaque (ex.: «Evolui.») |
| **Noto Sans Mono** 400+700 | `noto_sans_mono_regular.ttf`, `noto_sans_mono_bold.ttf` | botões, labels e metadados (timecodes — dígitos tabulares) |

Corpo de texto (`bodyLarge/bodyMedium`): fonte do sistema (leve, nativa por
locale). Nada abaixo de 11 sp. Timecodes e valores que mudam em tempo real
usam SEMPRE mono.

## 4. Componentes

- **Cantos RECTOS em todo o lado** (`OvgShapes` = RectangleShape; os
  componentes M3 recebem shape explícito quando o default é hardcoded).
- **Botão principal** (`PosterButton`): laranja `#F23A12`, contorno preto
  2dp, **sombra sólida deslocada 5dp SEM desfoque**; ao premir, o botão
  «desce» para a sombra (100 ms, draw phase). Desactivado: alpha 0.4 e
  clicks absorvidos.
- **Botão secundário** (`PosterSecondaryButton`): transparente, contorno
  1dp (preto no claro / branco quente no escuro); premir = «assentar» 2dp.
- **Listas separadas por linhas** (`#C9C3BF`), sem cartões arredondados.
- **Toque mínimo 48dp** (botões, ícones accionáveis, chips, linhas de
  lista ≥ 52dp).
- Diálogos: superfície com contorno 2dp + sombra sólida 6dp, entrada
  escala+fade 220 ms.

## 5. Ícones

Vectors Material incluídos no projecto (sem dependências novas). Activos:
laranja ou tinta conforme o fundo; inactivos: secundário.

## 6. Motion

Press 80–120 ms (o «descer» do PosterButton é 100 ms, draw phase apenas);
diálogos 160–220 ms; transições de navegação 180–280 ms. Tudo barato:
`drawBehind` + `graphicsLayer`; sem blur, sem shaders. Nunca animar no
caminho do decode/preview/export.

## 7. Layout Android

- Preview prioritário; timeline inferior com **contorno 1dp** e playhead
  laranja; inspector em bottom sheet.
- Ferramentas por **categorias** (barra): Editar / Media / Áudio / Texto /
  Efeitos / Ajustar — cada folha lista **só funções que existem**
  (`TOOLS_BY_CATEGORY`, garantido pelo `ToolBarCoverageTest`).
- Retrato e paisagem 100% funcionais (branch compacta scrollável já
  existente); **sem orientation lock**; letra do sistema grande: listas
  scrolláveis, texto quebra, nada fixo em px.

## 8. Ecrãs canónicos

**Início:** cabeçalho marca (bloco laranja + «FLAME EDITOR» Inter Tight
800) + AJUSTES; faixa de borda a borda «EDITOR DE VÍDEO / OFFLINE ✦ 2026»
entre duas linhas; título «Corta. Cria. Evolui.» («Evolui.» em Noto Serif
Italic com risco laranja); NOVA COMPOSIÇÃO (primário); PROJETO VAZIO
(secundário); RECENTES + VER TODOS; recentes por linhas. SEM «OG», sem
banner, sem imagem antiga.

**Projetos:** lista numerada (01, 02 … em mono), separada por linhas;
renomear/apagar no menu da linha; barra inferior **Início | Projetos**.
Presets e Perfil foram removidos (eram placeholders sem função — regra:
nenhum botão sem função real).

**Editor:** atmosfera escura; EXPORTAR com sombra sólida; transporte com
timecode mono; timeline com contorno e playhead laranja; ferramentas em 6
categorias (§7); KEYFRAMES continua contextual.

**Ajustes/Exportação/Folhas/Diálogos:** o mesmo tema — Ajustes segue o
shell claro; exportação e folhas seguem o escuro do editor.

## 9. Proibido

- Botões/tabs sem função real (placeholders «em desenvolvimento»).
- Texto laranja pequeno sobre claro; texto ilegível (<4.5:1).
- Cantos arredondados; sombras com desfoque; gradientes decorativos.
- Copiar logótipo, frases, imagens ou código de kizuri-studio.me.
- Vídeo sobre vídeo, Bézier/hold, máscaras, chroma, HDR, proxies (F4/F5),
  desktop (F7) — **fora de fase**.

## 10. Conformidade e testes

- `ThemeSchemeTest` fixa os DOIS esquemas (todos os slots) e os tokens.
- `WcagContrastTest` (NOVO): WCAG 2.1 — texto ≥ 4.5:1, componentes ≥ 3:1,
  razão da proibição do laranja sobre claro documentada.
- `ToolBarCoverageTest`: nenhuma ferramenta desaparece (categorias).
- `LocalizationTest`: pt/en com conjuntos de chaves iguais.
- Alterações a este documento: PR próprio de documentação; versões datadas
  e numeradas (v2 substitui v1 em 2026-12-31).
