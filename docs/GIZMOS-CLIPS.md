# GIZMOS para CLIPS de vídeo — proposta (RONDA 4, PONTO 10 — SEM implementar)

Como dar aos clips de vídeo os MESMOS gizmos de motor de jogo que as camadas
de texto/imagem têm (PONTO 9: setas de eixo vermelha/verde, arco de rotação,
4 cantos proporcionais, zonas de 48 dp, apagar separado) — no PREVIEW e com
resultado IGUAL no EXPORT.

---

## 1. O que um gizmo de clip significa

Um clip de vídeo não é uma camada sobre o frame: É o frame. Os gizmos de
clip manipulam o ENQUADRAMENTO do conteúdo do clip — pan, zoom e rotação
do vídeo dentro da moldatura do projecto — exactamente o que a CÂMARA já
faz ([CameraTransformEffect], partilhada por preview e export).

A correspondência gizmo → estado:

| Gizmo | Campo | Efeito |
|---|---|---|
| Seta X (vermelha) | câmara panX | desliza o conteúdo na horizontal |
| Seta Y (verde) | câmara panY | desliza o conteúdo na vertical |
| 4 cantos (proporcionais) | câmara zoom | zoom uniforme do conteúdo |
| Arco (rotação) | câmara rotação | roda o conteúdo |
| Apagar | clip delete | remove o clip (a mesma acção da timeline) |

**Porquê a câmara e não uma geometria nova**: a câmara JÁ corre no
pipeline de efeitos dos DOIS domínios (preview = ExoPlayer + efeitos GL;
export = Transformer + os MESMOS efeitos) — os gizmos escrevem campos cuja
matemática de aplicação já é ÚNICA e testada ([CameraMath]). O resultado
do preview é o do export POR CONSTRUÇÃO, sem nenhuma ponta nova.

## 2. Reutilização direta do PONTO 9

- **[GizmoGeometry]** serve como está: o «rect do gizmo» passa a ser a
  MOLDURA do projecto (aspect-ratio box do palco) e o alvo do toque é a
  moldura, não um overlay — as mesmas setas/cantos/arco/zonas de 48 dp,
  `zoneAt()` idêntico.
- **Desenho**: o mesmo chrome (extraído de drawSelectionChrome) desenha
  sobre o palco quando `selectedClipId != null` e não há overlay
  seleccionado (prioridade: o gizmo da camada ganha — é mais pequeno e
  está por cima).
- **Gesto**: o reconhecedor do palco ganha um ramo `CLIP_GIZMO` antes do
  tap-de-selecção: as zonas classificam-se primeiro para OVERLAY (o
  hit-test das camadas existe); sem overlay atingido e com clip
  seleccionado, classificam-se para o gizmo do clip.

## 3. Diferenças que a implementação terá de resolver (não corrigidas aqui)

1. **Enquadramento da moldura**: as setas movem o CONTEÚDO (a câmara
   faz pan inverso — a câmara move a «lente», o gizmo arrasta o
   «papel»); o sinal troca e o clamp de pan fica dentro do zoom actual
   (sem bordas pretas acidentais — regra: pan máx = (zoom−1)/2).
2. **Rotação**: a moldura roda ou o conteúdo roda? Proposta: conteúdo
   (câmara), a moldura do projecto nunca muda por um gizmo — o aspect
   do ficheiro exportado é o do projecto.
3. **Clips vizinhos/transições**: o gizmo aplica-se ao clip ACTIVO no
   playhead (o que o preview mostra); durante uma transição de 2 clips,
   o gizmo fica oculto (a transição pertence aos dois).
4. **Áudio/imagens**: SEM gizmos no palco — são timeline-only (as pistas
   de áudio não têm geometria de frame).
5. **Undo**: cada gesto = 1 passo de undo (a mesma disciplina dos
   gizmos de overlay: estado live durante o gesto, commit único no fim
   através de um único `updateCamera`/commit).
6. **Keyframes de câmara**: a câmara já tem interpolação/keyframes do
   projecto ([CameraMath] com keyframes) — o gizmo de clip escreve a
   câmara POR CLIP (campo novo a modelar: `clip.camera`? vs a câmara do
   projecto) — decisão de modelo de dados pendente; a proposta
   recomenda por-clip com merge na composição (a câmara do projecto
   continua a ser a base).

## 4. Plano de testes (quando implementar)

- GizmoGeometry já testado (o clip reutiliza sem mudanças);
- o sinal do pan (gizmo vs câmara) e o clamp sem-bordas-pretas: regra
  pura nova + teste;
- paridade preview/export: o mesmo teste round-trip de
  [CameraTransformEffect]/[CameraMath] estendido ao caminho do gesto;
- o toque: zonas de 48 dp sobre a moldura nos DOIS temas e em molduras
  1:1, 9:16 e 4K-2K.

## 5. Fora do âmbito desta proposta

- Gizmos na timeline para clips (as pegas de trim JÁ existem — v0.9.3);
- gizmos por INTERVALO (keyframes de câmara por tempo) — a folha de
  Profundidade & câmara já edita keyframes;
- o comportamento com clip sem vídeo válido (missing) — o gizmo
  desenha-se mas desactiva-se (o mesmo contrato do chrome de overlay
  travado).
