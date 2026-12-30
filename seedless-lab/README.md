# Seedless Lab A10.1 · Android ARM64

Instale sobre a A10 assinada sem desinstalar. Antes do teste exporte P1 e P2 se disponível. Na biblioteca, segure a ROM e escolha Dois jogadores. Use a mesma edição e, para testar uma troca, prefira um save diferente de outro treinador como P2. A alternância continua no botão P1 → P2 ou P2 → P1. O turbo aguarda a dupla ficar pronta (reticências), tem alvo 2×, desliga com o tráfego e só pode ser reativado manualmente após pelo menos 2,5 s sem tráfego. Minimize apenas fora de trocas e batalhas. Salve por dentro dos jogos e escolha Guardar ao sair.

Valide a Union Room, uma troca com Pokémon comuns e uma batalha no aparelho. O teste nativo roda em dois processos, sem ROM. Ele valida pacotes, bloqueio e liberação do turbo, sem simular o protocolo de cada jogo.

## Atualização da A9.3

Instale por cima da A9.3 assinada. Não desinstale se o Android recusar a atualização. Na ROM usada, abra Jogo e saves → Histórico e recuperação. A tela verifica o save interno em dois momentos e tenta copiá-lo para a pasta autorizada. Uma nova leitura confere o conteúdo. A data corresponde à criação da cópia. A indicação “só no app” significa que a cópia local não sobrevive à desinstalação. Exporte também para Downloads. Não é possível reconstruir gravações que já foram substituídas.

## Progresso

Instalação inicial independente das versões A9.2 e anteriores. Antes de remover qualquer versão, exporte seus saves P1 e P2. Adicione a pasta de jogos com permissão de escrita. Use o armazenamento padrão e SAVE dentro do jogo. Uma pasta Seedless Saves é criada dentro da pasta autorizada. Ela preserva até dez versões válidas distintas por jogo, perfil e jogador, além dos históricos temporários da dupla. Não apague essa pasta ao trocar de versão. Evite nomes de ROM idênticos. Os estados rápidos do emulador não fazem parte desse histórico.

O app mantém o save de trabalho interno. Após uma escrita estável, grava uma nova cópia e a relê antes de limpar o histórico. Arquivos vazios, incompletos ou sem verificação não são escolhidos como última versão válida. A verificação de integridade não confirma se o jogo aceitou o save. O telefone pode interromper o processo antes da cópia. Aguarde alguns segundos e verifique o histórico antes de remover o app. Em caso de alerta, exporte manualmente. O histórico não substitui uma segunda cópia fora do aparelho.

Após reinstalar, adicione a mesma pasta e use a mesma ROM e perfil. Se não houver save interno, a cópia confirmada mais recente tem prioridade sobre .sav e .dsv soltos. Pressione o jogo e escolha Jogo e saves → Histórico e recuperação para voltar a outra versão. Para usar o resultado da dupla no solo, escolha Guardar. As cópias temporárias ficam separadas e precisam de restauração manual. Todos os backups na pasta compartilhada podem ser lidos por quem tiver acesso à pasta.

## Atualizações

Pacote fixo me.magnum.seedlesslab.stable. Aumentar versionCode em cada nova distribuição. O workflow produz uma entrada intermediária para assinatura, não destinada a instalação. Assinar fora do GitHub com a mesma chave privada de lançamento. Verificar o certificado com apksigner antes de distribuir. SHA-256 esperado F92CBF6DE221DE4D82DAD11E1AFB24B6ED24C4587CA002E6FD0B38BB20CCFA63. Nunca publicar chaves ou senhas. A perda da chave exige uma instalação diferente.

Dupla com botão ▶▶ compartilhado e alvo de 2×. O tráfego detectado desliga o turbo. Reative manualmente quando a comunicação terminar. Ao voltar pelo Android, a sessão tenta recuperar o último jogador. 
O botão de turbo mostra P1 e P2 em múltiplos medidos pelos quadros emulados por segundo. A sessão oculta desenha menos durante a aceleração. A sessão visível ajusta o desenho conforme o desempenho da dupla. Teste por 30 segundos no mesmo mapa e alterne P1 e P2.
