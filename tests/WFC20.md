# melonDS WFC 2.0 • ARM64 experimental
Base rc/1.0 após build 48. Sem mudanças no núcleo, multiplayer ou JIT. Pacote de teste me.magnum.melonds.wfc20, independente de rcpreview e Turbo.

Mantenha sua instalação e faça backup. Configure o jogo .nds em pasta de teste. Caso seu progresso esteja no espaço privado da outra instalação, exporte o save interno e importe uma vez em Player 1. Depois de salvar no jogo, saia da partida. Na engrenagem da ROM abra Dream World · WFC Reborn. Selecione o companheiro. O app envia apenas o texto do companheiro e o identificador temporário à instalação lab.reborn.v20. Faça um desejo, confirme a entrega e aguarde a mensagem do melonDS.

Abra o jogo pelo início, Continue, C-Gear → Wireless → Entralink → Entrée Forest. Não use save state. Para voltar, abra Player 1 e selecione a cópia anterior ou a pasta padrão. Não abra o mesmo jogo durante a visita e nem use um segundo emulador na mesma pasta. O retorno cria uma nova cópia privada ativa. Nenhum servidor externo ou Game Sync nativo é usado neste fluxo. Validação física pendente.

## 2.1 • Atalho local
Pacotes separados wfc21 e v21. Salve e encerre a conexão no jogo. Pela engrenagem do emulador, escolha Dream World · visita local com apenas P1. A opção encerra a partida após confirmação. O perfil de rede é específico de cada instalação. Mantenha a instalação que já funciona para rede e não apague a identidade WFC. O firmware interno passa a gravar wfcsettings.bin por arquivo temporário, sincronização e substituição atômica. Uma reinstalação não herda credenciais. O modo local não exige autenticação de rede.

## 2.2 • C-Gear experimental
O DNS manual 10.64.0.1 no perfil melonAP utiliza o gateway virtual do DS. A versão compilada com MELONDS_CGEAR_LOCAL traduz UDP 53 e TCP 80/443 desse endereço para 15353, 18080 e 18443 no loopback. GameSpy 29900 mantém a porta. Não há tradução para IP público nem mudança no multiplayer local. Restaure DNS automático para outros serviços. A nova opção da engrenagem explica a configuração. A visita local continua separada do caminho nativo. Verificação no White 2 físico pendente.
