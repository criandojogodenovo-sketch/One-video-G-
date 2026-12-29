# Flame Editor — Design Spec v1 (ESPECIFICAÇÃO CANÓNICA)

**Estatuto:** documento VINCULATIVO. Define o **ALVO** de design (o estado final
pretendido), **não** o estado actual do código — o estado actual e a lacuna
entre os dois estão em [`docs/UI_GAP_AUDIT.md`](UI_GAP_AUDIT.md).

**Base de aplicação:** ecrãs Compose de Flame Editor (anteriormente "One Video
G", repositório `One-video-G-`). Qualquer conflito entre este documento e
outro documento ou comentário de código resolve-se **a favor deste
documento**.

**Governança de fases** (uma PR de cada vez, sempre com aprovação explícita do
proprietário antes da seguinte):

- **F3** — sistema de design: tokens + tema → hub + navegação (passo 1) →
  workspace → timeline → inspector → export → motion.
- **F4/F5** — funcionalidades futuras (ex.: selector de FPS, vídeo sobre
  vídeo, Bézier/hold, máscaras, chroma, HDR, proxies). **Proibido antes da
  fase.**
- **F7** — desktop. **Proibido fora de fase.**

---

## 1. Identidade

Nome visível: **Flame Editor** (pt/en, UI + APK). Identidade visual:
grafite escuro + laranja de chama, sóbria e neutra — a cor é acento, não
decoração.

## 2. Cores (tokens canónicos)

### 2.1 Neutros (base de tudo)

| Token | Valor | Uso |
|---|---|---|
| `background` | `#111315` | fundo dos ecrãs |
| `surface` | `#191C20` | superfícies (barras, cartões de 1.º nível) |
| `surfaceElevated` | `#22262B` | superfícies elevadas (sheets, painéis, menus) |
| `border` | `#30353B` | bordas/hairlines |

### 2.2 Texto

| Token | Valor | Uso |
|---|---|---|
| `textPrimary` | `#F4F5F6` | texto principal |
| `textSecondary` | `#A2A8AF` | texto secundário/captions |

### 2.3 Acento (uso RESTRITO)

| Token | Valor | Uso |
|---|---|---|
| `accent` (laranja) | `#FF6B35` | **SÓ** em: estado activo, acção primária, playhead, progresso, foco |
| `accentHighlight` | `#FF8A50` | highlight do acento (hover/seleção suave) |

**Regra vinculativa:** a **maioria dos botões é neutra** (surface +
border). O laranja NÃO se espalha por decoração, gradientes de fundo, cartões
ou texto comum. Se um elemento está laranja e não é activo/primário/playhead/
progresso/foco, está errado.

### 2.4 Semânticos

| Token | Valor |
|---|---|
| `error` | `#E5484D` |
| `success` | `#42C98A` |
| `warning` | `#E6B85C` |
| `info` | `#6DA9FF` |

Estes quatro existem sempre que houver estado de erro/sucesso/aviso/info
(hoje falta aviso e info — ver gap audit). Erro/sucesso/aviso/info não são
substitutos do laranja nem vice-versa.

## 3. Tipografia

- **Inter embutida OFFLINE** em `res/font`, com **licença OFL incluída** no
  APK/repositório. Sem Google Fonts, sem download, sem dependência de rede.
- Pesos: **400 / 500 / 600 / 700**.
- **`tnum` (tabular figures) obrigatório em timecodes e valores numéricos**
  que mudam em tempo real (playhead, durações, bitrates, progresso) — os
  dígitos não podem "saltar" horizontalmente.

Escala (sp):

| Papel | Tamanho |
|---|---|
| corpo | 14 |
| secundário | 12–13 |
| labels | ≥ 11 |
| títulos | 20–24 |

Sem tamanhos abaixo de 11 sp. Sem display gigante (34 sp+ não faz parte da
escala).

## 4. Ícones

- Traço fino estilo **Lucide** (licença ISC), **convertidos em vector
  drawables** dentro do projecto.
- **Activos em laranja** (`#FF6B35`); inactivos em `textSecondary`/`border`.
- **Sem dependências novas** (não se adiciona a lib `lucide` nem
  material-icons-extended): apenas os vectors convertidos.

## 5. Raios (cantos)

| Elemento | Raio |
|---|---|
| botões | 8–10 dp |
| inputs | 8 dp |
| cartões | 12–14 dp |
| painéis | 12–16 dp |
| modais | 16–20 dp |

Sem "super-círculos" nem botões pílula de 18–24 dp (estado actual — ver gap
audit).

## 6. Motion

Durações:

| Interação | Duração |
|---|---|
| press | 80–120 ms |
| foco | 100–150 ms |
| abrir painel | 180–240 ms |
| fechar painel | 150–200 ms |
| sheet | 220–280 ms |
| tabs | 160–220 ms |
| modal | 180–240 ms |
| páginas | 250–350 ms |

Curvas (CubicBezierEasing):

- standard: `(0.2, 0, 0, 1)`
- enter: `(0, 0, 0, 1)`
- exit: `(0.4, 0, 1, 1)`

Regras vinculativas:

- **Animator duration scale = 0 → SEM animações** (respeitar a opção de
  sistema "remover animações").
- **Nunca animar no caminho do decode/preview/export** — nenhuma animação
  na pipeline de renderização de vídeo/áudio, só na UI de shell.

## 7. Glass (profundidade)

- **SUBTIL por defeito: pseudo-glass** = scrim translúcido + borda. **SEM
  blur em tempo real** na renderização por omissão.
- **Blur real só em API 31+** e **atrás de uma flag de desempenho medida no
  dispositivo** (medida antes de activar, opt-in, reversível).
- **Nunca sobre a timeline, o preview ou o inspector.**

## 8. Layout Android

- **Preview prioritário** — o palco de pré-visualização manda no espaço.
- **Timeline inferior.**
- **Inspector em bottom sheet.**
- Ferramentas **contextuais por categorias**: Media / Áudio / Texto /
  Efeitos / Editar / Ajustar (não uma barra plana infinita).
- **Landscape optimizado e portrait 100% funcional** via
  **WindowSizeClass** — **sem orientation lock**.

## 9. Hub (ecrã inicial de projectos)

- **Manter:** criar / renomear / apagar / recuperar (e a detecção de
  ficheiros em falta).
- **Acrescentar:** pesquisa; metadados no cartão de projecto (duração /
  resolução) **quando existirem no formato** do projecto.
- **SEM contas** — a app é offline. Sem separador "perfil" que prometa algo
  que não existe.

## 10. Export

Opções **APENAS reais** (as que existem de facto no pipeline):

- resolução 720p/1080p;
- bitrate (qualidade);
- formato;
- destino via **SAF**;
- progresso (com cancelamento);
- pós-export: **abrir / partilhar / reproduzir**.

Regras:

- **Selector de FPS é F4 — NÃO inventar** antes da fase (a taxa segue a
  origem e a UI diz isso).
- **Estimativa de tamanho só se calculável** — nunca um número inventado.

## 11. Proibido fora de fase

Vídeo sobre vídeo, curvas Bézier/hold em ramps, máscaras, chroma, HDR,
proxies — **F4/F5**. Desktop — **F7**. E regra geral permanente: **nenhum
botão sem função real** (nada de tabs/separadores placeholder "em
desenvolvimento").

---

## 12. Conformidade

- A conformidade mede-se contra este ficheiro por ecrã/componente, com
  prova por ficheiro — o estado actual está tabelado em
  [`docs/UI_GAP_AUDIT.md`](UI_GAP_AUDIT.md) com a fase (F3/F4/F5/F7) e o
  risco de cada lacuna.
- Alterações a este documento requerem PR próprio de documentação e aprovação
  explícita; versões são datadas e numeradas (v1).
