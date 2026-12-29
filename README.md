# Seedless Lab A9.2

Dupla com botão ▶▶ compartilhado e alvo de 2×. O tráfego detectado desliga o turbo. Reative manualmente quando a comunicação terminar. Ao voltar pelo Android, a sessão tenta recuperar o último jogador. Mantenha a A9.1 instalada até validar o progresso no novo app.

Teste ARM64 independente. Exporte o progresso da A8.1 antes de jogar. Na biblioteca, pressione a ROM e escolha Dois jogadores. Use a mesma ROM para as duas sessões DS. O P1 compartilha o save solo interno. O P2 usa um save próprio por perfil e nome de jogo. Na primeira abertura, coloque NomeDoJogo.p2.sav ou NomeDoJogo.p2.dsv na pasta da ROM ou importe por Jogo e saves. Sem arquivo próprio, o P2 começa com uma cópia do P1. Evite nomes iguais para jogos diferentes. Salve dentro de cada jogo, saia pelo menu e escolha Guardar. Se a sessão for interrompida, reabra Dois jogadores para resolver a sessão pendente antes de importar qualquer arquivo. A dupla usa resolução nativa, sem turbo e sem WFC. Trocas e batalhas precisam de validação em aparelho.

## Solo
Teste separado da versão A1 e do melonDS, com armazenamento privado por padrão. Adicione uma pasta de jogos. Toque na ROM para procurar um .sav ou .dsv de mesmo nome na pasta autorizada, em saves, save, backup ou battery. O progresso interno tem prioridade. Para importar manualmente ou exportar, abra os detalhes e escolha Jogo e saves. No menu do jogo use Continue. Depois use Jogar. Ao substituir um save interno é preservada uma cópia .bak. Guarde os originais fora do app.
Em jogo solo toque em Acelerar para ligar ou desligar. Segure para escolher o limite. Máx. indica ilimitado, não a velocidade atingida. Toque em Medir 30 s, jogue e toque no resultado para compartilhar. Segure o resultado para limpar.
Base SapphireRhodonite/SeedlessDS 437c7f8b028893535907c45610e06cc54128f2c4 e submódulos fixados nessa revisão. SeedlessCoreDS é uma reconstrução do DraStic, com créditos a Exophase e aos autores originais. Teste não oficial. Alterações GPL-3.0-or-later. Consulte LICENSE e LICENSING.md nos projetos e licenças de terceiros. Compilação em .github/workflows/seedless-lab.yml.

Em jogo solo, a barra superior contém menu circular, aceleração, ajustes e teste de 30 s. Segure a aceleração para escolher o limite. Salvar e Carregar abrem a seleção de estados do Seedless. Sopro simula o microfone por 1,2 s. A troca de telas não troca o jogador. Esta versão não inclui a sessão dupla do melonDS.

A8.1 tem armazenamento próprio. O padrão gráfico e o turbo seguem a A2. Controles da A4 em retrato, no estilo e posições padrão.
Para comparar, use uma cena estável sem tocar no jogo, turbo Máx. e controles visíveis. Segure 30 s para iniciar quatro blocos de 15 segundos (visíveis, ocultos, ocultos, visíveis), com um intervalo descartado no início de cada bloco. Toque em V/O para compartilhar. Para cancelar, toque durante a medição. Para limpar um resultado, segure. Toque curto em 30 s faz o teste comum.


O botão de avanço rápido mostra a velocidade emulada medida por segundo. Em Máx. offline, a A8.1 ajusta automaticamente o limite de quadros pulados entre 6 e 10 conforme o desempenho. Segure a engrenagem para personalizar os controles. Exporte o .sav após salvar dentro do jogo e sair.
A detecção de saves e do servidor é silenciosa. O turbo preserva a resolução configurada como na A6.1. Wi-Fi Direct aguarda a interface de rede e libera grupos recusados. 
## WFC experimental
Inicie o WFC Reborn 4.8 neste celular antes de abrir a ROM. Feche e reabra a ROM se o servidor for reiniciado. O botão ▶▶ permanece disponível durante a exploração. O indicador WFC sinaliza a pausa do turbo quando há tráfego. No jogo, procure Reborn, selecione IP e DNS automáticos e teste a conexão. O turbo retorna ao estado anterior após 2,5 segundos sem tráfego. Salve dentro do jogo e saia antes de mudar de modo.
O ponto de acesso usa WifiAP.cpp e WifiAP.h do melonDS, GPL-3.0-or-later, mantidos com autoria no código e obtidos pela compilação em https://github.com/melonDS-emu/melonDS/tree/068ef39083b4983819ee4ee25c748ff4be59f049/src . A ponte atende apenas a rede local emulada e encaminha DNS, HTTP, HTTPS e portas de jogo selecionadas ao loopback do aparelho. Sem acesso geral à internet. Transporte TLS sem modificação. Testes sintéticos não certificam autenticação, presentes ou Game Sync.
