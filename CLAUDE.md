# Projeto: App Android "Ponto IFES"

App Android nativo em Kotlin que faz três ações no SIGRH:

- **Abrir ponto**
- **Fechar ponto**
- **Registrar PIT** (do dia ou de uma data dd/mm/aaaa; só de segunda a sexta; o texto da
  Observação vem das Configurações, padrão "Conforme PIT docente.")

E, desde a 2.1.0, abre o ponto sozinho ao conectar na Wi-Fi do campus (item 9).

O app está pronto, em uso pelo autor e distribuído a colegas por APK assinado (versão atual em
`val versao`, `app/build.gradle.kts`).

Até a 1.0.15 era um app Python (Briefcase + Toga, com Chaquopy). A 2.0.0 é a migração para
Kotlin com o mesmo comportamento, instalada por cima da 1.0.x (mesmo pacote
`io.github.fabiolimath.ponto`, mesma chave, mesmos arquivos de dados). O código Python saiu do
repositório e fica no histórico do Git (tag `v1.0.15`).

## O que o app faz

1. Tela principal com um aviso no topo (Abrir e Fechar só nas redes do campus; as três ações
   podem ser automáticas nas Configurações) e três botões, um por função, e campo de data para o PIT. Durante a execução,
   barra animada, tempo decorrido ("Executando: Abrir ponto… 0:42") e botão **Cancelar** embaixo.
   Botões disponíveis ficam verdes (#008577, o da barra do topo, texto branco) e os
   indisponíveis, cinza; os das Configurações e do Log também são verdes. Na tela principal:
   os de ação, Configurações e Log verdes fora da execução, o Cancelar verde só durante ela
   (`Cancelamento.cancelar()`, um sinal próprio e não o cancelamento da corrotina: a ação para
   antes de cada tentativa, nas esperas e logo antes do envio final, nunca depois dele; resultado
   `Cancelado`, código 130 no log, sem notificação).
2. Credenciais pedidas na 1ª execução num diálogo sobre a tela principal (`MainActivity.pedirCredenciais`,
   sem Cancelar, só fecha ao salvar os dois; também ao tocar numa ação sem elas), a única configuração
   obrigatória (usuário/senha do SIGRH; o usuário abre o teclado numérico), guardadas na área privada
   do app e editáveis em **Configurações**. Campos de data (PIT) e de
   hora (lembrete) com máscara (`nucleo/Mascara`, `MascaraDeTexto`) e teclado próprio.
3. **Notificação do sistema** com o resultado de cada execução (título com o status, texto com a
   última linha da saída), ativável nas Configurações; no Android 13+ pede a permissão ao abrir o app
   e ao salvar as Configurações. Na falha, botão **Tentar de novo** (reabre o app com os extras
   `acao` e, no PIT, `data`, com NEW_TASK|CLEAR_TASK). A notificação de falha fica na tela mesmo
   depois de um sucesso da mesma ação (idents próprios). Ao abrir o ponto com sucesso (2.6.6), botão
   **Fechar ponto**, o do lembrete; fechar o ponto apaga essa notificação. Ao fechar o ponto com sucesso (seg a sex),
   botão **Registrar PIT** do dia; o PIT apaga essa notificação.
   - **PIT automático** (2.3.0, item 11): com ele ligado, a notificação do fechamento não tem o
     botão. Os fechamentos do dia ficam em `ultimo_fechamento.txt` ("aaaa-mm-dd N").
4. **Lembrete de fechar o ponto**: ao abrir o ponto com sucesso, agenda pelo AlarmManager
   (`setAndAllowWhileIdle`, funciona com o app fechado; pode atrasar minutos no Doze) uma
   notificação para o tempo configurado depois (padrão 01:00, de 00:01 a 06:00, editável nas
   Configurações), com botão **Fechar ponto**. Mostrada pelo `LembreteReceiver`; fechar o ponto com
   sucesso cancela. Abrir de novo não adia um lembrete pendente (`lembrete.txt`). O `InicioReceiver`
   reagenda o pendente ao reiniciar o celular e ao atualizar o app (se a hora já passou, esquece).
5. **Configurações** (`configuracoes.json`), em seções (2.1.0), nesta ordem: Notificações;
   Credenciais; Abrir ponto (Wi-Fi); Fechar ponto (fechamento automático, Saída refeição, lembrete; ligar o lembrete com o fechamento automático escolhido pede confirmação); Registrar PIT (Observação, PIT
   automático e o seu horário); Atalhos e apps externos (2.5.0: **Adicionar atalho à tela inicial**, lista
   das três ações com `requestPinShortcut` em `Atalhos.kt`; texto e botão **Como configurar (site)**,
   que abre a âncora `#apps-externos` do site); Atualizações (verificar ao abrir + Verificar agora). Cada opção tem uma linha de
   explicação; os detalhes da Wi-Fi e do lembrete só aparecem com o interruptor ligado; o horário do
   PIT automático, com ele ligado; os do fechamento automático, conforme a opção escolhida.
   **Cancelar** e **Salvar** ficam fixos embaixo da tela, com o resto rolando.
   Menu de três pontos: **Sobre o Ponto IFES** (versão, autor, aviso de que não é app oficial do
   IFES, link e QR code do site, `drawable/qr_site.xml`, gerado com o `qrcode` do Python; botão para o site).
6. **Log** das execuções (`ponto.log`: saída de cada ação + data/hora + código de saída 0, 1 ou 130;
   últimas 1000 linhas), com botões **Copiar** e **Limpar**.
7. **Atalhos de launcher** (segurar o ícone → Abrir ponto, Fechar ponto, Registrar PIT), fixáveis; ícone de
   cada um com o símbolo verde (play, stop, relógio). O emblema pequeno do canto é posto pelo
   launcher (o ícone do app) e não dá para mudar.
8. Execução automática ao abrir via atalho/intent: extra `acao=abrir_ponto` (ou `fechar_ponto`,
   `registrar_pit`), ou o mesmo valor no dado (URI) do intent (`abrir_ponto` ou `ponto://abrir_ponto`);
   reabrir pela tela de recentes não repete. Usado por Rotinas da Samsung e Tasker. A entrada do
   launcher é o `activity-alias` `org.beeware.android.MainActivity` (nome da versão Python), alvo
   da `MainActivity`: ícone, atalhos fixados e automações antigas continuam valendo.
   - Tasker: ação **Executar app**, campo **Dado** = `abrir_ponto`, com **Sempre Iniciar Nova Cópia**
     marcado (sem isso, com o app aberto, ele só vem para a frente e não executa).
   - Para rodar com a tela desligada: bateria do app em **Sem restrições**.

9. **Abrir o ponto ao conectar na Wi-Fi** (2.1.0; plano em `planos/abrir-ponto-wifi.md` da pasta do
   projeto). Configurações: liga/desliga (`wifi_abrir`, padrão desligado), **Nome da rede** (`wifi_rede`,
   padrão `ws_wlan`; botão **Definir rede atual como padrão** preenche com a Wi-Fi conectada, pedindo a
   localização "o tempo todo" se falta; com o app aberto basta a precisa), espera depois de fechar (`wifi_espera`, hh:mm, padrão 01:00, de 00:01 a 06:00),
   linha de estado (nome reconhecido ou não) e `aviso_bateria`.
   - Gatilho: `ConnectivityManager.registerNetworkCallback` com PendingIntent para o `RedeReceiver`
     (guardado pelo sistema, vale com o app fechado; o sistema chama na hora se já há Wi-Fi). Feito
     ao salvar (forçado ao ligar ou trocar a rede), ao abrir o app (só se o PendingIntent sumiu, por
     exemplo com Forçar parada), ao reiniciar e ao atualizar (`InicioReceiver`).
     O pedido vale uma vez: o sistema o desfaz 5 s depois de chamar o receiver (`onSendFinished` do
     ConnectivityService; REGISTER/RELEASE no `dumpsys connectivity`). Desde a 2.6.2, o
     `VerificarWifiWorker` (WorkManager periódico, 15 min) e o `PontoApp`, a cada subida do processo,
     o refazem se sumiu, só fora da Wi-Fi (senão dispararia na hora a cada vez); ao abrir o app,
     mesmo na Wi-Fi.
   - Filtro (`nucleo/GatilhoWifi`, sem rede): seg a sex; nome legível e diferente do configurado
     ignora (sem localização "o tempo todo" o nome é ilegível e o app tenta assim mesmo); ponto já
     aberto hoje (`ultima_abertura.txt` depois do último fechamento); a espera configurada após fechar; 5 min entre
     tentativas (`abertura_automatica.txt`). Ignorados relevantes (não os de rede diferente) vão ao log como
     "abrir_ponto (automático)".
   - Execução: `AbrirAutomaticoWorker` (WorkManager, expedito, trabalho único KEEP) chama `Execucao.abrirAutomatico`:
     aparece na tela como "Abrir ponto (automático)" com Cancelar; timeout de 15 s por requisição.
   - Resultado (`nucleo/AberturaAutomatica`): entrada registrada notifica e agenda o lembrete; já
     aberto fica em silêncio e agenda o lembrete pela hora de entrada; erros de rede em silêncio;
     recusa ou envio incerto notifica só com o nome da rede confirmado, uma vez por dia.
   - Pop-ups nas Configurações: localização ao ligar (segundo aviso e a tela do "tempo
     todo"); bateria ao salvar, se não está em Sem restrições (Liberar agora, Não avisar mais).

10. **Fechar o ponto automaticamente** (2.2.0) nos horários escolhidos, se estiver aberto.
    Configurações: seletor **Fechar automaticamente** (`fechar_modo`: 0 Não, padrão; 1 Em horários
    fixos; 2 Avançado), com uma explicação por opção. Horários fixos: dois campos (`fechar_horario1`,
    `fechar_horario2`, hh:mm de 00:00 a 23:59, padrão 12:00 e 18:00; um pode ficar em branco).
    Avançado: botão **Horários de cada dia**, que abre a `HorariosActivity` (tabela de segunda a
    sexta, 1º e 2º horário, em branco = não usa; OK devolve às Configurações, que gravam no Salvar
    em `fechar_dias`, lista de 5 pares). O teste antigo da 2.2.0 gravava `fechar_automatico`
    (true vira horários fixos).
    - Alarme (`FecharAutomatico.agendar`): só o próximo horário, de seg a sex, com
      `setExactAndAllowWhileIdle` (permissões `USE_EXACT_ALARM` no Android 13+ e
      `SCHEDULE_EXACT_ALARM` no 12, dadas na instalação; sem elas, `setAndAllowWhileIdle`).
      Agendado ao salvar, ao abrir o app, ao reiniciar e ao atualizar (`InicioReceiver`); o
      `FecharAutomaticoReceiver` agenda o seguinte a cada toque. Horário perdido (celular desligado) não volta.
    - Execução: `FecharAutomaticoWorker` (WorkManager expedito, como o da Wi-Fi) chama
      `Execucao.fecharAutomatico`: "Fechar ponto (automático)" na tela e no log; mais de 30 min
      depois do horário (o sistema refez o trabalho), não fecha.
    - Insiste mais que o botão (2.6.5, `Executor.insistente`): uma tentativa por minuto por até
      10 min (`ESPERAS_INSISTENTES`, `PRAZO_INSISTENTE`), e "fora da rede do campus" antes do envio
      também é repetido (andando pelo campus na hora da saída, a rede vai e volta). Se o sistema
      parar o trabalho expedito no meio, o WorkManager o refaz e as tentativas recomeçam, até os 30 min.
    - Quem diz se está aberto é o SIGRH (`nucleo/FechamentoAutomatico.desfecho`): fechou segue como
      o botão (notificação, lembrete cancelado); sem
      entrada aberta ou cancelado, só o log; envio incerto notifica; outra falha notifica só se o app
      sabe que o ponto está aberto (`ultima_abertura.txt` de hoje depois do último fechamento).
    - O aviso de bateria ao salvar vale também para esta opção.

11. **Registrar o PIT automaticamente** (2.3.0) todo dia, de segunda a sexta, num horário, também
    nos dias sem ponto (trabalho remoto). Substituiu o PIT logo após o 1º ou 2º fechamento do dia
    (até a 2.2.x, `pit_automatico` 1 ou 2, que agora vira ligado no horário padrão).
    Configurações: interruptor (`pit_diario`, padrão desligado) e **Horário** (`pit_horario`, hh:mm,
    padrão 18:30, depois do 2º fechamento automático padrão; o SIGRH pede o ponto do dia fechado).
    Com o fechamento automático ligado, o Salvar recusa um horário do PIT que não venha depois de
    todos os horários dele (`PitAutomatico.fechamentoDepoisDoPit`; no Avançado, o maior da semana).
    - Alarme (`RegistrarPitAutomatico.agendar`, `nucleo/PitAutomatico.proximo`): como o do
      fechamento automático (exato, agendado nos mesmos momentos), com o `PitAutomaticoReceiver`.
    - Execução: `PitAutomaticoWorker` (WorkManager expedito) chama `Execucao.pitAutomatico`:
      "Registrar PIT (automático)" na tela e no log; com outra ação em andamento, `Result.retry()`.
      Notifica como o botão; o Tentar de novo da falha leva a data do dia. Se o sistema só roda o
      trabalho num dia seguinte, registra o PIT do dia previsto.
    - Insiste como o fechamento automático (2.6.7, `Executor.insistente`): uma tentativa por minuto
      por até 10 min; recusas não repetem (o "fora da rede" não se aplica ao PIT).
    - O aviso de bateria ao salvar vale também para esta opção.

## Estrutura

Projeto Gradle (Kotlin DSL, Gradle Wrapper 8.14.3, AGP 8.13.0, Kotlin 2.2.21, JVM 17; minSdk 31,
ou seja, Android 12 ou mais novo desde a 2.6.0 (até a 2.5.x, o 7); compileSdk 36, targetSdk 35, porque com 36 o Android 16 força o edge-to-edge).

- `sigrh/` — cliente do SIGRH em Kotlin puro (JVM): `Sigrh` (`abrirPonto()`, `fecharPonto()`,
  `registrarPit(dia, observacao)`, todas `suspend`, devolvem `Resultado`), `AbrirPonto`,
  `FecharPonto`, `RegistrarPit`, `Sessao` (OkHttp, cookies, ISO-8859-1, `retryOnConnectionFailure`
  desligado no envio final), `Cancelamento`, `ConfiancaComAia` (2.6.3: se o servidor não manda o
  certificado intermediário, baixa-o pelo endereço AIA do certificado, como o Chrome; tenta https
  antes do http, que o Android bloqueia). Erros de rede vão ao log com uma linha "Detalhe:".
  No abrir, login que cai no portal (é o que o SIGRH faz com entrada aberta) abre a tela do ponto
  pelo link do portal; sem ela (ou com o IP recusado), responde "o ponto já estava aberto" (2.6.3).
  Envio incerto no abrir (2.6.6) é repetido, ao contrário do fechar: o novo login vê a
  entrada aberta e o resultado vira "entrada registrada ... (confirmada numa nova tentativa)";
  o envio final do abrir espera 30 s mesmo no automático.
  No PIT (2.6.7), 00:00 horas calculadas pelo SIGRH (PIT já registrado, ou ponto do dia com 8 h ou
  mais) é sucesso sem enviar ("nada a registrar"; enviar com zero dá erro no SIGRH, diz o autor),
  e o envio incerto também é repetido: a nova tentativa vê 00:00 e o resultado vira
  "PIT registrado (confirmado numa nova tentativa ...)". Não há risco de registrar duas vezes.
  No fechar, o campo obrigatório "Saída Refeição" (`saidaAlmoco`, radio Sim/Não com Sim marcado,
  visto em 25/11 numa 1ª saída do dia) é respondido conforme as Configurações (`refeicao_modo`:
  0 Sim até um horário definido, `refeicao_horario`, padrão 14:00, e Não depois, padrão; 1 sempre Não;
  2 sempre Sim; o campo do horário só aparece na opção 0; `FecharPonto.almoco`, 2.6.4). `Resultado`: Sucesso, ForaDaRede, FalhaDeConexao,
  Recusado, EnvioIncerto, Cancelado. Tentativas com esperas de 10/20/30/60 s (no fechamento
  e no PIT automáticos, 60 s até 10 min).
  Testes (JUnit 5) contra o `SigrhFalso` (MockWebServer) em `sigrh/src/test`.
- `app/src/main/kotlin/io/github/fabiolimath/ponto/nucleo/` — regras sem Android, testadas na JVM
  (JUnit 4, `app/src/test`): `Acao`, `Executor` (roda a ação e grava o log), `Registro` (log),
  `Credenciais`, `Preferencias` (`configuracoes.json`), `Mascara`, `Fechamentos`, `Lembrete`,
  `Notificacoes` (idents: sucesso 1 a 3, lembrete 4, falha
  1000+ pelo relógio; textos e botões), `Atualizacao`, `GatilhoWifi`, `AberturaAutomatica`,
  `FechamentoAutomatico`, `PitAutomatico`.
- `app/src/main/kotlin/io/github/fabiolimath/ponto/` — Android: `MainActivity`, `LogActivity`,
  `ConfiguracoesActivity` (Views, não PreferenceFragment, porque os valores ficam no JSON),
  `Execucao` (estado da ação em andamento, notificação, lembrete, ações automáticas), `Notificador`,
  `Lembretes.kt` (`Lembretes`, `LembreteReceiver`, `InicioReceiver`), `AbrirAutomatico.kt` (`Wifi`,
  `RedeReceiver`, `AbrirAutomaticoWorker`), `FecharAutomatico.kt` (`FecharAutomatico`,
  `FecharAutomaticoReceiver`, `FecharAutomaticoWorker`), `RegistrarPitAutomatico.kt`
  (`RegistrarPitAutomatico`, `PitAutomaticoReceiver`, `PitAutomaticoWorker`), `HorariosActivity` (horários de cada
  dia do fechamento automático), `Atualizador` (GitHub, Sobre; desde a 2.6.5 lê a versão do
  redirecionamento de `releases/latest`, sem o limite de 60 consultas/hora por IP da API, que fica de reserva),
  `PermissaoDeNotificacao`, `MascaraDeTexto`, `Dados.kt` (arquivos em `filesDir/data/`) e
  `Legado` (apaga as pastas `chaquopy` da versão Python).
- `app/src/main/res/` — layouts, ícone do app (`mipmap-*`), atalhos (`xml/shortcuts.xml`, ícones
  `drawable*/atalho_*.xml`) e ícones das notificações (`drawable/ic_notificacao_*.xml`, o símbolo
  do atalho de cada ação com um emblema do IFES no canto, o logo vazado num quadrado;
  `ic_notificacao.xml`, o logo do IFES monocromático, no lembrete; o círculo em volta fica verde
  pelo `setColor` do `Notificador`, vermelho #C62828 nas falhas).
  - O launcher não resolve `@string` no `targetPackage` dos atalhos, então o pacote vai por
    extenso em duas cópias de `shortcuts.xml`: `app/src/main/res/xml` e `app/src/debug/res/xml`
    (pacote `.debug`). Mudou uma, mude a outra.
- `icons/` — ícone do app em PNG (logo do IFES no verde #008577), origem dos `mipmap-*`.
- `.github/workflows/release.yml` — build e publicação automáticos.
- `.github/workflows/pr.yml` — em cada PR: testes e APK de teste assinado no pré-release `teste`.
- `docs/` — site de instalação para usuários leigos (GitHub Pages, branch master, pasta /docs),
  com capturas de tela em `docs/img/` (o login nelas é fictício; as Configurações em uma captura por seção,
  `configuracoes-*.jpg`).
- Dados do app (`filesDir/data/`, mesmos formatos da versão Python): `credenciais.json`,
  `configuracoes.json`, `ultimo_fechamento.txt` ("aaaa-mm-dd N hh:mm:ss" desde a 2.1.0; lê os
  formatos antigos), `lembrete.txt`, `ponto.log`; desde a 2.1.0, `ultima_abertura.txt` e
  `abertura_automatica.txt`.

## Telegram (removido)

- A notificação pelo Telegram (bot @MeuPontoIFESBot) foi substituída pelas notificações do sistema
  na 1.0.10. O segredo `TELEGRAM_TOKEN` do GitHub não é mais usado e pode ser apagado.

## Release

- Automático no merge: cada push no master roda `release.yml`; se a `val versao` de
  `app/build.gradle.kts` ainda não tem tag, gera o APK assinado e cria o release `vX.Y.Z` com `ponto-ifes.apk`; se já
  tem, termina sem publicar. O botão **Run workflow** e o push de tag `vX.Y.Z` continuam valendo.
- Por isso, **todo PR que muda o app deve aumentar `val versao` em `app/build.gradle.kts`** (o
  versionCode sai dela: X.Y.Z → X·1000000 + Y·10000 + Z·100, a fórmula do Briefcase); o `pr.yml`
  falha se `app/`, `sigrh/`, `gradle/` ou os arquivos Gradle da raiz mudarem sem isso. Várias
  mudanças no mesmo PR aberto ficam na mesma versão.
- Segredos do repositório: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`.
- Chave de assinatura: `~/.config/ponto/ponto-release.jks` (alias `ponto`) no PC do autor, com
  cópia de segurança. O Gradle a lê de `PONTO_KEYSTORE` (padrão, esse caminho) com a senha em
  `PONTO_KEYSTORE_PASS`; sem a senha, o release sai sem assinatura. Nunca entra no repositório (`*.jks` no `.gitignore`); sem a mesma chave, quem
  já instalou não consegue atualizar.
- O nome fixo do arquivo mantém válido o link do site:
  `https://github.com/fabiolimath/PontoIfes/releases/latest/download/ponto-ifes.apk`.
- O SDK Android e o AGP não baixam no ambiente de nuvem do Claude (dl.google.com bloqueado); não
  tentar compilar o módulo `app` lá: os erros dele aparecem no CI.
  - Lá dá para compilar e testar o `sigrh` com um settings temporário que inclui só esse módulo,
    usando repo1.maven.org e, como reserva (o Maven Central dá 429),
    maven-central.storage-download.googleapis.com/maven2 e plugins.gradle.org/m2.
  - As classes de `nucleo/` testam do mesmo jeito, num módulo JVM temporário cujo srcDir aponta
    para `nucleo/`, `sigrh/src/main/kotlin` e `app/src/test`, com `org.json:json`.
  - Nomes de teste só em ASCII (acentos quebram o compilador lá) e `runBlocking<Unit>` (sem o
    `<Unit>`, um teste que termina em `assertIs` é ignorado pelo JUnit).

## Fluxo de trabalho

- Só o Claude edita o código, por PRs (rascunho); o autor faz o merge no site, e o release sai sozinho.
- Para testar um PR, o autor instala no celular o APK de teste (mesma chave, instala por cima):
  `https://github.com/fabiolimath/PontoIfes/releases/download/teste/ponto-ifes.apk`. O pré-release
  `teste` é sempre o do último PR que rodou e não conta como "latest".
  Esse APK leva o commit (`BuildConfig.COMMIT_TESTE`, de `PONTO_COMMIT_TESTE` no `pr.yml`; vazio no
  release) e, nele, o Verificar agora (2.6.6) também oferece o APK de teste de outro commit, se não for
  versão menor (`Atualizacao.oferta`); o Sobre mostra o commit.
- A cópia local do autor (fora da pasta do Mega) ainda serve para builds debug via adb
  (`./gradlew installDebug`, pacote `.debug` que instala ao lado do oficial), mas não é mais
  necessária para testar.

## Pendências

- Testar os gatilhos automáticos (Bluetooth, horário, Wi-Fi) num dia útil.
- Testar num dia útil: botão Registrar PIT na notificação (o lembrete, o Fechar ponto pelo lembrete e
  o PIT automático já foram testados em 07/10). Da 1.0.13: tentativas longas no gatilho do Tasker ao
  chegar no campus (notificação de falha, mensagens curtas e Cancelar já testados em 08/10).
- Testar a abertura pela Wi-Fi (2.1.0) pelo roteiro de `planos/abrir-ponto-wifi.md`.
- Testar o PIT automático no horário (2.3.0) num dia útil, com o app fechado.
- Testar o fechamento automático (2.2.0) num dia útil: nos dois horários, com o ponto aberto e
  fechado, e com o app fechado.
- O esquema antigo via Termux (wrappers do `setup.sh`, credenciais em `~/.config/ponto/credenciais.env`)
  é legado, foi substituído pelo app e saiu do repositório na 2.0.0.

## Regras

- Nunca commitar credenciais; o repositório não deve conter valores reais.
- O site (`docs/`) é para quem só instala o APK: sem uso no PC, sem build e,
  no Tasker, só a opção Executar app (não Enviar Intent).

## Sobre o usuário

- Professor; comunica-se em português (Brasil).
- Usuário Linux experiente (20+ anos), formação em computação científica; programa ocasionalmente.
- Prefere a solução mais simples e robusta, terminal ou GUI indiferente.
- Quer sugestões proativas de ferramentas/fluxos mais modernos quando estiver usando algo menos eficiente.
- Acessa o celular pelo PC via SSH (Termux, porta 8022) e SFTP (Dolphin); sincroniza arquivos pelo Mega.
