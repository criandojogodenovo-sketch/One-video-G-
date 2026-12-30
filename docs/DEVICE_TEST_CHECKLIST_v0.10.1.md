# Device Test Checklist — v0.10.1 (Flame Editor: desfoque, preview encravado, miniaturas, diagnóstico)

**Escopo:** entrega v0.10.1 (commits `398e06b` → `e555881`, um por PARTE) sobre
a rc.2 (`2b6d735`). Sem features novas fora das correcções pedidas.
versionCode **31** / versionName **0.10.1**.

**APK de teste:** artefacto `FlameEditor-v0.10.1-release.apk` da CI do branch
(assinado, apksigner verificado — run #74, commit `e555881`). Instalar por
cima da rc.2 (mesma assinatura — actualização directa).

**Importante antes de começar:** ligar o registo de diagnóstico
(Configurações → «Ativar registo de diagnóstico») — é ele que agora traz o
stack COMPLETO de qualquer erro do player e os crashes da app. Se algo
falhar, copiar o relatório e enviar.

---

## 1. Desfoque (PARTE 1 — a correcção mais importante)

Projeto com 1 clipe ≥ 10 s.

- [ ] Aplicar **Desfoque** (intensidade média): o preview mostra o vídeo
      DESFOCADO, sem crash e sem ecrã preto (antes: crash
      ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED ~imediato).
- [ ] Desfoque + Vinheta + Nitidez juntos (máx. 3 efeitos): preview correcto.
- [ ] **Exportação com Desfoque**: exporta e o vídeo final sai desfeito
      (paridade: o mesmo shader do preview).
- [ ] **Projecto gravado com Desfoque fecha e REABRE**: abre sem erro, o
      efeito continua aplicado e o preview volta a funcionar (o ficheiro de
      projecto não mudou — caso de teste das rc.2: op=pvw-d3c53b2f).
- [ ] Sair do editor com Desfoque aplicado e voltar a entrar: sem
      «Detaching surface timed out».

## 2. Preview encravado (PARTE 2)

Clipe com curvas/câmara editáveis (≥ 20 s).

- [ ] Editar **curvas** várias vezes seguidas (4–6 edições rápidas): o
      preview recupera sozinho; nunca fica «a carregar» para sempre
      (BUFFERING eterno — antes 10:22:00 / 10:22:33).
- [ ] Editar **câmara** (pan/zoom) várias vezes seguidas: idem.
- [ ] Se o preview não recuperar num caso extremo: deve haver um
      PREVIEW_PLAYER_RECREATED no diagnóstico (player recriado com os
      efeitos antes do prepare, no mesmo instante) e o vídeo retoma no
      MESMO ponto — sem rebobinar para o início.
- [ ] Com o vídeo a tocar: **passar a app para segundo plano** e voltar
      (ecrã ligado/desligado): sem crash, sem «Detaching surface timed out»
      no diagnóstico, o vídeo retoma onde estava (pausado).
- [ ] Sair do ecrã do editor com a pré-visualização activa (navegação para
      trás): sem bloqueio nem timeout.
- [ ] **Efeito individual falha:** se algum efeito do preview falhar
      repetidamente, o banner diz ex. «Pré-visualização sem: Desfoque. A
      exportação continua a aplicar todos os efeitos.» — SÓ esse efeito sai
      do preview; o projecto continua com ele; «Recarregar
      pré-visualização» devolve tudo.
- [ ] Áudio e overlays continuam a funcionar durante estas operações
      (nada deve desalinhar).

## 3. Miniaturas (PARTE 3)

Importar 1 clipe longo (ex. 3:36) + 2 clipes curtos.

- [ ] A importação é **rápida** (o clipe aparece de imediato com 1 frame);
      a fita completa preenche em segundo plano (células vão aparecendo).
- [ ] Cada quadrado mostra o frame do **instante que a régua marca** na
      sua borda esquerda (com trim/velocidade: o quadrado «2 s» da régua
      mostra o frame correcto desse ponto da timeline).
- [ ] A fita **preenche exactamente a largura do bloco**; o último
      quadrado é RECORTADO (não esticado).
- [ ] Arrastar com o dedo NO CORPO do clip: faz scroll da TIMELINE (a fita
      não tem scroll próprio).
- [ ] Com vários clipes: os blocos alinham com a régua em QUALQUER zoom
      (0,5x → 6x); badges de transição/padding não deslocam nenhum clip.
- [ ] Zoom 6x num clipe de 10 min: a timeline continua fluida e a app não
      morre por memória (só se compõe o visível).
- [ ] Cortar com as pegas: a fita ACOMPANHA o arrasto ao vivo e depois do
      largar regenera (frames da janela nova, cauda velha fora).
- [ ] Playhead/áudio/overlays continuam correctos em qualquer zoom.

## 4. Diagnóstico (PARTE 4)

- [ ] Configurações → diagnóstico: versão «0.10.1 (31)».
- [ ] Se algum erro do player acontecer, o relatório do diagnóstico mostra
      o stack COMPLETO de todas as causas (não só a primeira linha).
- [ ] (Só se acontecer) crash da app: o registo UNCAUGHT aparece no
      diagnóstico com o stack completo.

## 5. PARTE 5 — letras/fundo pretos (NÃO REPRODUZIDO em JVM)

- [ ] Texto com SOMBRA sozinho, BRILHO sozinho, ambos, com e sem pílula de
      fundo — no preview E no export.
- [ ] Cada combinação de estilo de texto × efeito do clip (Desfoque,
      Vinheta, Nitidez, Curvas, Cor): letras legíveis, fundo normal, sem
      preto total, sem «quebra» da app.
- [ ] Se REPRODUZIR: copiar o diagnóstico (o stack completo da PARTE 4 é a
      evidência que falta) — não corrigir às cegas.

---

## Resultado esperado por parte (resumo do relatório docs/AUDIT_v0.10.1.md)

| Parte | JVM (provado) | Dispositivo |
|---|---|---|
| 1 Desfoque | fix + 4 testes | **NÃO TESTADO** → itens 1 |
| 2 Preview | política pura + 12 testes | **NÃO TESTADO** → itens 2 |
| 3 Miniaturas | matemática pura + 10 testes | **NÃO TESTADO** → itens 3 |
| 4 Diagnóstico | formatter/logger provados | **NÃO TESTADO** → itens 4 |
| 5 Pretos | 7 testes — não reproduzível | **NÃO REPRODUZIDO (JVM)** → itens 5 |
