# melonDS Android 1.0 • registro da candidata

A branch de trabalho é `rc/1.0`. A versão de referência é o [build 39](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50052983113), SHA `59fa230dc59c4b97dbcc1847740c4343e2cbab29`, preservado em `recovery/slot2-build-39`. O núcleo permanece em `116479bf7ff230f54094e21340c84a4efb4c57c3`. Não houve promoção para develop, master ou mp/dual-session.

## O que testar no Poco X5

1. Mantenha o app anterior. O pacote de teste `me.magnum.melonds.rcpreview` tem armazenamento privado separado. Escolha uma pasta de teste com cópias das ROMs ou importe uma cópia de cada save pela engrenagem da ROM antes de abrir o jogo. Se duas instalações apontarem para a mesma pasta, elas podem acessar o mesmo .sav. Não use as duas simultaneamente. O Android não transfere automaticamente os dados privados. Não desinstale uma versão com a única cópia do progresso.
2. Inicie HeartGold no P1, salve no jogo, feche e reabra. Use um arquivo de teste conhecido. Na engrenagem do jogo em execução, escolha Central de saves e backups. Exporte P1 e, fora da comunicação, gere um ZIP dos jogadores ativos. Confirme a mensagem de verificação. Se a operação falhar, preserve os originais. Saves internos são diferentes de estados do emulador.
3. Para restaurar, selecione o ZIP na importação de P1, P2 ou GBA. Cada operação recupera apenas a entrada correspondente. Verifique ROM, idioma e versão. O manifesto verifica integridade, sem autenticar a origem do arquivo. Para migrações do Pal Park, preserve o par DS/GBA antes e depois, e restaure cópias correspondentes antes de iniciar qualquer jogo. Não carregue um estado antigo no meio de uma transferência.
4. Abra P2 com cópia de P1. Altere o progresso de teste de um jogador e confira o outro após reiniciar. Teste troca de jogador, toque conjunto, pausa, rotação, menu, rádio, conversa, uma troca sem valor e batalha. Não troque Pokémon importantes na RC. Feche P2 e confira P1. Use 2× primeiro. A proteção pode limitar temporariamente o par a 60 FPS. O avanço deve retornar após estabilização.
5. Em DS, escolha GBA ROM e insira um cartucho compatível antes de iniciar o jogo. Teste os encontros em Diamond, Pearl ou Platinum com a National Dex. Teste o Pal Park também em HeartGold ou SoulSilver com cópias compatíveis. Slot 2 pertence a P1. Black, White e sequências ficam na matriz de multiplayer local.
6. Com o mesmo jogo e cena, compare uma e duas instâncias. Registre uma medição de 30 segundos por cenário com avanço desligado e outra com avanço ligado. Para uma comparação conclusiva faça três rodadas alternadas por perfil após aquecimento. Não mude jogador, rádio, renderizador ou perfil no meio. Mantenha as mesmas condições de carga e temperatura inicial. Exporte o diagnóstico TXT, sem enviar ROMs ou saves. Para avaliar aquecimento repita após 20 minutos.

## Evidências e limites

- O usuário confirmou em versões anteriores dois jogadores, controles, conversas, trocas e batalhas. Revalidação física desta candidata pendente.
- `bash tests/run-local-mp.sh` usa ASan/UBSan. A regressão de saves inclui 20 ciclos concorrentes, falha induzida e recuperação. Reset e rewind passam a aguardar o sinal de pausa com prazo limitado. O teste Linux não executa a Activity nem valida ANRs.
- `bash tests/build-host.sh /tmp/melonds-rc` compila o núcleo com homebrew em memória. `RC_RADIO_STRESS=1 timeout 90 /tmp/melonds-rc/dual` usa dois núcleos JIT, 1.800 quadros por alvo e 359 mudanças de seleção. Verifica os relógios, depois testa envio bidirecional por Wifi e LocalMP. Não simula uma batalha comercial contínua. Use uma pasta nova ao mudar compilador ou revisão.
- Testes de cartucho incluem leitura pelo barramento de ARM9 e ARM7, gravação Flash, callback e isolamento. Os testes JVM cobrem tamanhos de save, nomes, cópias, contadores, arquivos ZIP incompletos e inconsistentes. Ainda é preciso testar os provedores SAF, a recuperação após encerramento forçado e o comportamento da interface no aparelho.
- O relatório usa tempo monotônico, quadros novos, ciclos emulados, motivo de limitação e o limite superior do p95 do trabalho em runFrame em intervalos de 1 ms. Valores acima de 100 ms são agrupados. A espera de ritmo fica fora desse p95. Tempo de GPU é intervalo de consulta GL quando disponível. Temperatura da bateria não representa a do SoC. Dados ausentes não contam como ganho.
- O perfil e o frameskip persistem. O benchmark descarta medições interrompidas ou com contadores incoerentes do ranking. A comparação agrupa ROMs e opções localmente. O app não reconhece se a cena no jogo mudou. Não compare cenas diferentes.
- A RC evita o processamento de RetroAchievements sem recursos ativos e tira a leitura periódica de memória do bloqueio de apresentação. Não alterou timeouts, precisão do JIT, eventos da GPU nem limites térmicos. Há trabalho pendente de profiling de CPU/GPU no Snapdragon antes de aceitar novas otimizações.

## Comparação Linux x86-64

O teste longo alternou a base e o experimento, descartando o primeiro ensaio de cada um. Em cinco medições por versão, medianas por jogador de 479,95 e 479,97 FPS com alvo de 480. Com alvo de 960 foram 660,68 e 613,21 FPS. Faixas de 607,87 a 672,10 e de 520,13 a 646,25 respectivamente. O ensaio curto sem limite em três rodadas deu 628,37 e 652,04 com um núcleo e 627,04 e 627,79 com dois. Esses resultados variam com a máquina.

A distribuição de tempos foi separada do estado compartilhado dos jogadores após uma primeira medição desfavorável. Como controle, a compilação do mesmo teste com os cabeçalhos de sessão do build 39 e da candidata gerou executáveis idênticos (SHA-256 453e2c1f0d49df70ef8d291a723800346ae713ddf267768f1ef3fc87ccf85363). O benchmark Linux não exercita o frontend Android. Não há base para atribuir os deltas ao APK ou prometer 16×.

## Distribuição e assinatura

O fluxo normal da RC gera um APK ARM64 de teste e arquivos de conferência. As variantes de comparação ficam em execução manual. A assinatura de debug pode variar entre runners. A identidade da Release é `me.magnum.melonds.rc`, distinta da prévia e dos experimentos antigos. Os dois canais têm contadores de versão próprios. Nenhum deles deve substituir às cegas uma instalação anterior.

Para a assinatura permanente o proprietário deve proteger o ambiente GitHub Actions `melonds-rc`, restringir a branch a rc/1.0 e revisar o código antes de habilitar o job. Guardar em local seguro uma cópia privada da chave. No ambiente, configurar os secrets RC_KEYSTORE_B64, RC_STORE_PASSWORD, RC_KEY_ALIAS e RC_KEY_PASSWORD e a variável RC_CERT_SHA256 com exatamente 64 caracteres hexadecimais sem separadores. Não enviar esses valores pelo chat. A etapa de assinatura exige execução manual com sign ativado, sem checkout de código no job que recebe as credenciais. O certificado precisa coincidir. A disponibilidade do disparo manual depende de o workflow estar acessível na branch padrão do GitHub. Não alterar a branch protegida para contornar essa restrição. Validar uma atualização real com dois APKs consecutivos antes de considerar o canal definitivo.

WFC Reborn permanece separado. O último relato do Turbo registrou ClientHello sem POST /ac. O outro projeto precisa reconhecer o pacote usado no teste. Não houve mudança em TLS, credenciais ou servidores. O login online não foi validado e não bloqueia o multiplayer local.


## Fechamento da rodada

- **Recuperação** — [build 45](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50091602040) e [Release sem assinatura permanente](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50091601860), ambos no commit `bfcbbce9`, preservado em `recovery/rc-build-45`. A verificação anterior detectou O2 indevido na Release e uma tarefa Gradle ausente. O ajuste da seleção de flags e a execução da suíte JVM na variante disponível resolveram os dois problemas.
- **Implementado, aguardando aparelho** — [afb194dd](https://github.com/ealvim07-gif/melonDS-android/commit/afb194dd3d74a4cf5f5c4e64387d5f3562f51c52). Nos detalhes da ROM, abra o save interno do P2 com a sessão secundária encerrada. Importe um arquivo ou ZIP, exporte, restaure um backup e confira ao continuar. A pesquisa usa o conteúdo da ROM descompactada. O seletor de pasta dá acesso a um diretório. Para escolher um arquivo específico use Importar. A leitura pelo provedor ocorre fora do bloqueio da sessão.
- **Recuperação manual do P1** — as cópias privadas do P1 eram indexadas pelo endereço da ROM. Ao mover ou renomear o jogo, use Importar save → Recuperar cópia de outra pasta ou ROM renomeada. Esta busca só enxerga cópias internas desta instalação. O tamanho é um filtro, não prova a identidade do jogo. O usuário confirma e o aplicativo cria outra cópia. Caso não reconheça o arquivo, cancele. Um arquivo externo continua exigindo seleção direta.
- **Teste de equivalência parcial** — [15ffed17](https://github.com/ealvim07-gif/melonDS-android/commit/15ffed17464e662a3a4ca12d6b0f6d6d46f34029) muda apenas o teste C++ no host. Homebrew sintético soma 128 até 1 e grava 8256 na RAM em cada CPU. No Linux x86-64, o teste de igualdade estrita dos relógios falhou. Em 120 quadros, o desvio observado de SysTimestamp foi de até 18 ciclos, zero no último quadro. A regressão exige 263 linhas, resultado e registradores exatos e desvio máximo de 18 nesta carga. Não comprova equivalência geral do JIT ARM64. Nenhum ajuste de temporização foi feito para mascarar a diferença.
- **Limites da validação** — 12 repetições anteriores do teste de estresse sintético passaram. Não há cobertura instrumental de toda a interface Android, equivalência de todos os provedores SAF ou ensaio prolongado no Poco. A proteção de concorrência do processo não coordena instalações distintas. Não compartilhar pastas graváveis. O painel de progresso não atesta a última gravação em todas as telas. Não foram demonstrados benefícios de alterar afinidade, ADPF, precisão do JIT ou rasterização 3D. A comparação física entre renderizadores, custo do diagnóstico e energia ainda está aberta.

### Perfis e decisão de promoção

Equilibrado respeita a resolução configurada. Máximo pede 1× de resolução interna. Multiplayer usa 1× com política adaptativa. Economia usa 1× com apresentação alternada. O frameskip pode ser ajustado à parte. Reinicie o jogo após salvar se alterar JIT ou renderizador. Pressione e segure o avanço para definir o alvo por jogador. A proteção do rádio pode reduzir o alvo efetivo sem apagar a preferência.

Para retomar, comparar primeiro os relatórios da mesma cena com P1 sozinho e depois P1/P2 em rádio. Examinar o jogador mais lento, p95, tempo em wireless, trabalho ARM, envio gráfico e estado térmico antes de mudar o núcleo. Bloquear promoção se houver perda de progresso, travamento, falha de transferência, regressão física ou assinatura indefinida. Permanecem pendentes os testes no dispositivo e a atualização com certificado persistente.

### Resultados da rodada

[Build 46](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50152431636) e [validação de Release 4](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50152431579) aprovados em `afb194dd`. Release ARM64 sem assinatura definitiva, 10.856.333 bytes, O3 e 29 + 24 símbolos JNI conferidos. Suíte JVM executada na variante Debug disponível. Assinatura manual não executada. [Build 47](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50152910861) aprovado com o teste de equivalência parcial. Nenhuma alteração de código do aplicativo entre 46 e 48.

No host local, ASan/UBSan, teste completo e três novas repetições com RC_RADIO_STRESS=1 passaram. Medianas de 479,98 FPS (478,03–479,98) e 617,60 FPS (610,13–635,85) para os alvos de 480 e 960, com 359 alternâncias por alvo. Não misturar estes valores com os resultados de outro host nem com a velocidade física do telefone.

[Build 48](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50154021964) aprovado nos dois jobs. [ZIP de teste](https://github.com/ealvim07-gif/melonDS-android/actions/runs/50154021964/artifacts/17163375650) do commit `45740092a35e61ff9b97971500cafe78c1ae94f0`, 1.0-rc.48 GH, versionCode 100048. Apenas ARM64, O3 ThinLTO, JIT compilado, JNI 29 + 24, alinhamento de 4 bytes e assinatura de teste verificados. O certificado de debug pode mudar. Este é o SHA-256 do APK extraído, não do ZIP.

`16f5e3030640f46ca5bbec209ea29b30037320eb2bdc635642f046c590a4d389`

SHA-256 do certificado de teste

`596f18df8e2890eb6fdaeaf5d922176d14e606f8e59c6196f62dfd51a7e19ea1`
