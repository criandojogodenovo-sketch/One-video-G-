# Device Test Checklist — v0.11.0 «CARTAZ» (Flame Editor: redesign aprovado)

**Escopo:** redesign cartaz completo (PR #32, branch `feat/flame-poster-ui`,
commits `0d9db1c` → docs finais) sobre a v0.10.1 (`55956c1`). Só visual e
organização — a lógica de edição/preview/export é a mesma da v0.10.1.
versionCode **32** / versionName **0.11.0**.

**APK de teste:** `FlameEditor-v0.11.0-release.apk` (artefacto da CI do PR,
assinado — apksigner v2 true, sha256
`d072c7db7c956effa872f907b839664e1a1dfb34ea6a9e5bf60050be20b98354`).
Instalar por cima da v0.10.1 (mesma assinatura — actualização directa).

**Como reportar:** se algo falhar, ligar o registo de diagnóstico
(AJUSTES → «Ativar registo de diagnóstico»), reproduzir, copiar o relatório.

**Ler primeiro:** tudo nesta lista é **NÃO TESTADO** até ser marcado — esta
execução não teve telemóvel ligado. O que não passar fica NÃO TESTADO.

---

## 1. Início (shell claro)

- [ ] Fundo: papel claro com UMA vinheta suave (mais claro ao centro) — sem
      gradientes escuros, sem restos do tema antigo.
- [ ] Cabeçalho: bloco laranja + «FLAME EDITOR» à esquerda; botão
      **AJUSTES** à direita com contorno fino (sem avatar, sem «OG»).
- [ ] Faixa «EDITOR DE VÍDEO / OFFLINE ✦ 2026» entre duas linhas, de borda
      a borda, letra mono.
- [ ] Título grande: «Corta. Cria.» e «Evolui.» em itálico com o risco
      laranja por baixo — letras pretas fortes (Inter Tight), nada ilegível.
- [ ] **NOVA COMPOSIÇÃO**: botão laranja com contorno preto e sombra sólida;
      ao premir, o botão «desce» para a sombra. Abre o diálogo de nome.
- [ ] Criar por **NOVA COMPOSIÇÃO** entra no editor sem duplicar projectos
      (tocar rápido duas vezes cria UM).
- [ ] **PROJETO VAZIO**: botão transparente com contorno 1dp; cria e abre
      projecto sem vídeo.
- [ ] **RECENTES**: projectos recentes por linhas separadas (sem cartões),
      miniatura real com contorno recto; tocar abre o projecto.
- [ ] **VER TODOS** abre o separador Projetos.

## 2. Projetos

- [ ] Lista numerada: 01, 02… em mono à esquerda de cada linha; linhas
      separadas por hairlines; sem cartões arredondados.
- [ ] Menu da linha (⋮): **Renomear** e **Apagar** funcionam (diálogos
      rectos, apagar com botão vermelho).
- [ ] Barra inferior: só **Início | Projetos** — Presets e Perfil
      DESAPARECERAM (eram placeholders «Em desenvolvimento»; nada se perdeu).
- [ ] Item seleccionado: ícone laranja + texto preto + risco laranja.

## 3. Editor (modo escuro)

- [ ] Fundo escuro com vinheta radial (topo ligeiramente mais claro que o
      fundo); barras de sistema escuras; texto claro legível em todo o lado.
- [ ] **EXPORTAR** (topo): laranja com contorno e sombra sólida, texto
      PRETO; premir = desce; abre o ecrã de exportação.
- [ ] Transporte: play laranja; timecode «0:00 / 0:00» em mono — os dígitos
      não «saltam» durante a reprodução.
- [ ] Timeline: **contorno** à volta do bloco; playhead laranja; bloco de
      vídeo com miniaturas e cantos RECTOS; régua arrasta o playhead com o
      dedo (tap + arrasto).
- [ ] Zoom +/− da timeline; barra de áudio com contorno; tocar em clipe
      selecciona; handles de trim funcionam.

## 4. Ferramentas — 6 categorias

- [ ] Barra: **EDITAR · MEDIA · ÁUDIO · TEXTO · EFEITOS · AJUSTAR**
      (rola para o lado em ecrãs estreitos).
- [ ] EDITAR → Camadas, Cortar, Dividir, Velocidade, Rampa (todas abrem).
- [ ] MEDIA → **Importar vídeo** abre o selector e importa; Imagem abre a
      folha de imagem.
- [ ] ÁUDIO → folha de áudio; adicionar música funciona (v0.10.1 = igual).
- [ ] TEXTO → folha de texto; criar/editar texto no vídeo funciona.
- [ ] EFEITOS → Efeitos, Profundidade, Estilo.
- [ ] AJUSTAR → Formato (SOURCE/16:9/9:16/1:1/4:3/3:4), Cor, Curvas, Volume — e o caso realme:
      **Formato (SOURCE/16:9/…) alcançável**.
- [ ] Nenhuma categoria mostra botão sem função; KEYFRAMES continua no
      painel de transformação da camada seleccionada.

## 5. Folhas, diálogos, definições, exportação

- [ ] Todas as folhas (bottom sheets) com cantos RECTOS e fundo escuro;
      listas por linhas; botões rectos (primário laranja com texto preto).
- [ ] Onda de ganho de áudio agora LARANJA (antes verde-azulado).
- [ ] AJUSTES: ecrã CLARO (vem do Início); idioma pt/en/sistema aplica na
      hora; resolução por omissão grava; chips altos ≥48dp.
- [ ] Exportação: ecrã ESCURO; INICIAR EXPORTAÇÃO laranja com sombra;
      exportação REAL até ao fim (mp4 jogável) — paridade com a v0.10.1.
- [ ] Diagnóstico: botões transparentes com contorno; copiar/limpar ok.

## 6. Regressões da v0.10.1 (quick smoke — a lógica não mudou)

- [ ] **Desfoque** aplica sem crash; projecto com desfoque fecha e reabre.
- [ ] Miniaturas da timeline batem com o tempo da régua.
- [ ] Preview não encrava após 4-6 edições rápidas de curvas.
- [ ] Projectos antigos (v0.10.1 e anteriores) ABREM sem erro.

## 7. Retrato e paisagem

- [ ] Paisagem (girar no editor): o ecrã fica utilizável — preview 200dp,
      resto em scroll; nada cortado; barras escuras certas.
- [ ] Retrato pequeno (≤360dp): as 6 categorias rolam; barra inferior ok.

## 8. Letra do sistema grande (Configurações → Fontes → máximo)

- [ ] Início: título quebra correctamente; nada cortado; botões crescem.
- [ ] Editor: transporte e categorias utilizáveis; timeline ok.
- [ ] Definições e exportação: tudo legível, scrolls funcionam.

## 9. Contraste (olho + luminância)

- [ ] Em CLARO: nenhum texto laranja pequeno; secundário cinzento-quente
      legível; nenhum texto claro sobre claro.
- [ ] Em ESCURO: nenhum texto escuro sobre escuro; secundário #C9C3BF
      legível em todas as folhas.
- [ ] Sobre laranja o texto é SEMPRE preto (botões, chips seleccionados).

## 10. Ícone e identidade

- [ ] Ícone do launcher MUDOU? Não deve — mantém o da v0.10.1.
- [ ] Nenhuma referência a «OG», banner antigo ou kizuri-studio.me em
      nenhum ecrã.
