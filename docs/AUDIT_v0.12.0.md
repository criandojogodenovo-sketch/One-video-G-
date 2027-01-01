# AUDIT v0.12.0 — ronda de INTERFACE

Base: `bugfix/flame-ronda-1` (v0.11.1, a branch dos 8 bugs corrigidos).
Entrega: `feat/flame-interface-v0.12.0` → PR (base `bugfix/flame-ronda-1`,
**SEM MERGE**). versionCode **34**, versionName **0.12.0**.

Suíte: `testReleaseUnitTest` **762 testes / 0 falhas** (722 na base + 40
novos — nenhum teste enfraquecido; o `ShaderUniformContractTest` existente
aprendeu a distinguir o glue Media3 do RuntimeShader AGSL — o contract da
chama tem o SEU teste, FlameShaderSourceTest). Sem dependências novas (a
API AGSL/RuntimeShader é do próprio Android 13+; MediaCodecList também).
Nenhuma função desaparece (a faixa `HomeStrip` saiu como ELEMENTO de UI,
não como função exportada; `CategoryBarRow` passou a grelha 3×2 — o mapa
`TOOLS_BY_CATEGORY` e todas as ferramentas mantêm-se intocadas).

---

## O que foi implementado (e como foi testado)

### TEMA — escuro por defeito, claro nas definições

Tokens: fundo radial #1D1B1A→#0A0909, superfícies #1A1817, linhas #3A3533,
texto #FAF8F5, secundário #C9C3BF, destaque #F23A12; o papel claro
(#FAF8F5/#111010) fica EXCLUSIVO às Definições (leitura prolongada). A
janela XML seguiu o escuro (#0A0909 — era #FAF8F5). Cantos 12dp em todo o
sistema (20dp o cartão herói). Animação leve ao premir: os botões ganham
ESCALA 0.98 na draw phase (para além do assentar existente).
Testes: ThemeSchemeTest (todos os slots re-fixados aos valores novos,
mesma força), WcagContrastTest (pares novos: texto sobre #1A1817, laranja
sobre superfície, erro sobre superfície).

### CHAMA — o shader anexo, sem animação desenhada

O ficheiro «flame shader (2).txt» é a FONTE ÚNICA:
  - **AGSL (API 33+)**: porto para `RuntimeShader` — só as adaptações do
    dialecto (float2/3/4, `uniform float2 u_res`, `main(float2
    fragCoord)` devolve `float4`); a matemática e TODAS as constantes são
    o ficheiro verbatim. `FlameShaderSourceTest` prova-o duas vezes: os
    marcadores de cada constante do GLSL presentes no porto, e o MULTISET
    DE CONSTANTES numéricas IGUAL (nada acrescentado/removido — os dígitos
    do dialecto `float2/4` são excluídos por boundary).
  - **Fallback estático (pré-33 ou animações desligadas)**: o MESMO shader
    avaliado UMA vez (t=1.7, fase de pico da animação de referência) num
    bitmap pelo porto CPU linha-a-linha (hash/noise/fbm/s
    smoothstep/misturas — `FlameMathTest` fixa smoothstep nas fronteiras,
    finitude/bounds, alfa no eixo, fade superior do edge).
  - **Paragens**: ON_STOP congela o relógio; ON_START re-lê o toggle;
    «Animações» desligada (novo toggle nas Definições —
    SettingsRepository.flameAnimations, ON por defeito) → o herói mostra o
    frame estático do MESMO shader; fora do ecrã → o efeito elimina-se.
  - **Desempenho**: cada sessão emite FLAME_PERF (1/s) — `FlameMetrics`
    (puro, testado: média/máx numa janela limitada de 240 frames, total
    acumulado) — entra no mesmo pipeline de diagnóstico dos restantes
    subsistemas. A renderização é um único RuntimeShader num Canvas — zero
    alocações por frame.
NÃO TESTADO em GPU real (sem dispositivo): o comportamento do AGSL no
driver do aparelho; a compilação do shader tem fallback duplo (falha de
compilação → frame estático, nunca herói vazio).

### INÍCIO

Sem a faixa «EDITOR DE VÍDEO / OFFLINE ✦ 2026». Cartão herói (20dp,
superfície #1A1817): «Corta. Cria. Evolui.» (serifa itálica com risco
laranja) com a CHAMA à direita; NOVA COMPOSIÇÃO e PROJETO VAZIO dentro do
cartão; Recentes em CARTÕES 12dp (miniatura + nome + metadados + chevron).
Fluxos de criação/abertura intactos (guardas anti-duplicação v0.5.2
inalteradas).

### EDITOR

  - **Ferramentas em 2 filas**: grelha 3×2 (Editar|Media|Áudio /
    Texto|Efeitos|Ajustar) — botões quadrados 12dp, contorno #3A3533, ícone
    + label mono; cada um abre a MESMA folha de categoria (as funções
    reais por `TOOLS_BY_CATEGORY`, intocadas).
  - **Pistas com nome e botão de ocultar**: coluna fixa de 56dp —
    VÍDEO/TEXTO/IMAGEM/SOM (`visibleTrackNames` puro, testado) com o OLHO;
    esconder é DENSIDADE DE VISTA (o projecto, preview e export ficam
    intactos — `hiddenTracks` é estado de sessão do UiState).
  - **Gizmo visível**: a cor do gizmo de selecção passou ao destaque real
    #F23A12 (era o laranja velho #FF7A00 do tema anterior); pegas de
    rotação/apagar/escala mantêm-se (o chrome layer v0.5.0 não muda).
  - Playhead fixo ao centro (ronda anterior) mantém-se; a área do corpo
    agora desconta a coluna de cabeçalhos.

### EXPORTAR — o ecrã completo do mockup

  - RESOLUÇÃO 720p/1080p/**2K** (P1440 novo no enum; label
    `res_2k`) — o 2K só aparece quando o `MediaCodecList` do aparelho
    codifica 1440p (`deviceSupport` puro, testado);
  - FPS 24/30/60 (60 só quando suportado);
  - QUALIDADE (BITRATE) 8/12/20 Mbps;
  - MODO VBR/CBR — CBR chega ao codificador por
    `VideoEncoderSettings.setBitrateMode(2)` (a constante CBR do
    `@IntDef` do Media3 é a do framework, 2);
  - CODEC H.264/H.265 por `setVideoMimeType` (só os codificáveis; H.264
    é o fallback);
  - TAMANHO ESTIMADO ≈ (bitrate×duração×1.15, VBR −10% — puro, testado,
    formato MB/KB idêntico ao mockup);
  - FPS: `CompositionFactory` recebe o fps — os itens de IMAGEM da
    composição carregam `setFrameRate` (o único sítio onde a Media3 1.4.1
    o aceita; os itens de vídeo seguem a fonte — a 1.4.1 não tem
    `setVideoFrameRate` no TransformationRequest, verificado contra o jar).
  - **Validação do ficheiro exportado**: `verifyPlayable` estende-se —
    resolução (lado curto ±2, com rotação), FPS ±1 (59.94≈60 passa, 48 vs
    60 falha), codec (os marcadores do container: avc1/AVC/hvc1/HEVC…) e
    BITRATE REAL ±25% (o bitrate do container, ou tamanho×8/duração) —
    `ExportVideoVerification` puro, testado caso a caso.
  - O serviço/manager: `ExportManager.VideoOptions` +
    `start(project, options, uri)` (a API antiga mantém-se com defeitos da
    era v0.11); os extras via `ExportService.startIntent(options…)`.

## REGRAS cumpridas

Testes reforçados (40 novos, zero removidos/enfraquecidos); sem
dependências novas; nenhuma função desaparece; versionCode 34.

## Checklist do telemóvel

1. TEMA: fundo escuro em tudo excepto AJUSTES (claro); ícones das barras
   escuros nas definições; cantos 12dp (herói 20dp); premir botão = leve
   escala + assentar.
2. CHAMA: o herói mostra a chama ANIMADA (API 33+); nas Definições,
   «Animações» OFF → a MESMA chama estática (frame congelado); em segundo
   plano a chama PÁRA (sem consumir); o relatório de diagnóstico mostra
   linhas FLAME_PERF com médias/máximos de frame.
3. INÍCIO: sem a faixa «offline»; herói com chama à direita; Recentes em
   cartões; criar/abrir/apagar projectos como antes.
4. EDITOR: ferramentas 3×2; cada categoria abre a sua folha com as
   funções; a coluna de pistas com VÍDEO/TEXTO/IMAGEM/SOM + olho —
   ocultar/remove a pista da vista (não do projecto); o gizmo do texto
   seleccionado em #F23A12 com pegas visíveis.
5. EXPORTAR: os grupos do mockup (2K só se o aparelho suportar; H.265 só
   se codificar); tamanho estimado muda com bitrate/modo/duração; exportar
   um clip e verificar no ficheiro: resolução/FPS/codec/bitrate real (o
   detail do «verify» vai para o diagnóstico: `encoded=...`).

## NÃO TESTADO (honesto)

- **APK no dispositivo** (sem emulador/device na sandbox): o visual real
  (tema, cantos, cartões, grelha, pistas), o gesto/fluidez da chama em
  AGSL no driver real, o comportamento do MediaCodecList por aparelho, e
  uma EXPORTAÇÃO real (o pipeline Transformer não corre em JVM). Cada
  DECISÃO tem a sua parte pura testada (ver acima); o resto é o checklist.
- **A chama em AGSL** só executa em runtime API 33+ — o fallback estático
  (mesmo shader, t=1.7) é o que qualquer teste fora de um device consegue
  provar; o desenho da chama renderizado (download/flame_static_t1.7.png)
  é o output do porto CPU — a mesma matemática do ficheiro.
- **Capturas** (download/captura_*_v0.12.0.png): mockups HTML fieis dos
  ecrãs novos com a paleta exacta — as VERDADEIRAS capturas de ecrã do
  APK são o ponto 1–5 do checklist.
