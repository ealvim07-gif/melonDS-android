# Seedless Lab A9.3.1 · Android ARM64

## Atualização da A9.3

Instale por cima da A9.3 assinada. Não desinstale se o Android recusar a atualização. Na ROM usada, abra Jogo e saves → Histórico e recuperação. A tela verifica o save interno em dois momentos e tenta copiá-lo para a pasta autorizada. Uma nova leitura confere o conteúdo. A data corresponde à criação da cópia. A indicação “só no app” significa que a cópia local não sobrevive à desinstalação. Exporte também para Downloads. Não é possível reconstruir gravações que já foram substituídas.

## Progresso

Instalação inicial independente das versões A9.2 e anteriores. Antes de remover qualquer versão, exporte seus saves P1 e P2. Adicione a pasta de jogos com permissão de escrita. Use o armazenamento padrão e SAVE dentro do jogo. Uma pasta Seedless Saves é criada dentro da pasta autorizada. Ela preserva até dez versões válidas distintas por jogo, perfil e jogador, além dos históricos temporários da dupla. Não apague essa pasta ao trocar de versão. Evite nomes de ROM idênticos. Os estados rápidos do emulador não fazem parte desse histórico.

O app mantém o save de trabalho interno. Após uma escrita estável, grava uma nova cópia e a relê antes de limpar o histórico. Arquivos vazios, incompletos ou sem verificação não são escolhidos como última versão válida. A verificação de integridade não confirma se o jogo aceitou o save. O telefone pode interromper o processo antes da cópia. Aguarde alguns segundos e verifique o histórico antes de remover o app. Em caso de alerta, exporte manualmente. O histórico não substitui uma segunda cópia fora do aparelho.

Após reinstalar, adicione a mesma pasta e use a mesma ROM e perfil. Se não houver save interno, a cópia confirmada mais recente tem prioridade sobre .sav e .dsv soltos. Pressione o jogo e escolha Jogo e saves → Histórico e recuperação para voltar a outra versão. Para usar o resultado da dupla no solo, escolha Guardar. As cópias temporárias ficam separadas e precisam de restauração manual. Todos os backups na pasta compartilhada podem ser lidos por quem tiver acesso à pasta.

## Atualizações

Pacote fixo me.magnum.seedlesslab.stable. Aumentar versionCode em cada nova distribuição. O workflow produz uma entrada intermediária para assinatura, não destinada a instalação. Assinar fora do GitHub com a mesma chave privada de lançamento. Verificar o certificado com apksigner antes de distribuir. SHA-256 esperado F92CBF6DE221DE4D82DAD11E1AFB24B6ED24C4587CA002E6FD0B38BB20CCFA63. Nunca publicar chaves ou senhas. A perda da chave exige uma instalação diferente.

Dupla com botão ▶▶ compartilhado e alvo de 2×. O tráfego detectado desliga o turbo. Reative manualmente quando a comunicação terminar. Ao voltar pelo Android, a sessão tenta recuperar o último jogador. Mantenha a A9.1 instalada até validar o progresso no novo app.