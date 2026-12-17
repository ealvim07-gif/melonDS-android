# Medição do multiplayer

A referência física informada foi o build 22 (09b8058a, núcleo a36de91f).
O teste anterior registrou P1 entre 37,9 e 54,7 FPS e P2 entre 59,8 e 60,2.
Não há pareamento comprovado nessa amostra e o relatório anterior repetia valores.
Não use esses intervalos como comparação controlada de velocidade.

## Reprodução em Linux x86-64

Use diretórios vazios distintos por variante e revisão. O teste gera um homebrew
mínimo em memória. Não há BIOS externa ou ROM comercial. Cada CPU incrementa um
registrador em um laço. Não é uma carga representativa de Pokémon.

```sh
root=$(mktemp -d)
bash tests/build-host.sh "$root/o2"
HOST_OPT=-O3 bash tests/build-host.sh "$root/o3"
HOST_OPT="-O2 -flto=3" bash tests/build-host.sh "$root/lto"
python3 tests/compare-host.py "$root/o2/dual" "$root/o3/dual" "$root/lto/dual"
bash tests/run-local-mp.sh
```

Medianas de cinco rodadas alternadas, 360 quadros por execução, JIT ligado,
software sem thread 3D adicional. A referência usa o mesmo trecho de medição
sem acesso aos novos campos de omissão e áudio. Na coluna individual com
otimização, dois de cada três quadros deixam de ser compostos. Com dois DS,
o primeiro desenha todos os quadros e o segundo fica invisível e sem saída
de áudio. O tempo da thread secundária exclui o trabalho de outras threads.

| Núcleo e flags | Um DS, FPS | Dois DS, FPS por DS | CPU do segundo, ms/quadro |
| --- | ---: | ---: | ---: |
| a36de91f O2, completo | 667,62 | 614,82 | 1,6248 |
| 0bbd8a63 O2, completo | 669,68 | 643,06 | 1,5534 |
| 0bbd8a63 O2, otimizado | 771,19 | 627,96 | 1,3196 |
| 0bbd8a63 O3, otimizado | 812,36 | 681,82 | 1,1437 |
| 0bbd8a63 O2 LTO GCC, otimizado | 899,13 | 738,33 | 1,0850 |

O custo da segunda thread caiu, mas o par O2 otimizado foi mais lento que o
mesmo binário com os dois desenhos completos nessa rodada. O ritmo do par
depende da thread mais lenta e da carga do computador. O LTO do GCC não
mede o ThinLTO do NDK. O teste de limites usa relógio do host e 60 quadros
por limite. O teste de rádio configura registradores na bancada, alterna a
visibilidade em 90 quadros e verifica pacotes nos dois sentidos ao final.

## Android

Use cópias dos saves. Não desinstale o aplicativo para contornar divergências
de assinatura sem exportar os dois saves. Confirme no relatório o SHA e
o modo de compilação. Mantenha a mesma cena e a temperatura inicial próxima.
Espere os shaders compilarem. No menu de desempenho selecione Medir por 30 s,
retorne ao jogo, aguarde 35 segundos sem pausar e exporte o diagnóstico.
Repita três vezes por cenário. Compare a mediana de actual em cada DS.
Pausar antes do fim gera interrupted=true. Compare também com o benchmark
desligado, pois a instrumentação de um quadro em 29 tem custo.

1. Um DS, equilibrado, sem frameskip. Repita com desempenho máximo, automático,
   em 2x, 3x, 4x e ilimitado. Compare JIT ativo e inativo após reiniciar.
2. Dois DS fora da sala, depois dentro da sala, primeiro P1 visível e depois P2.
   Compare equilibrado, multiplayer e economia. Repita com software, OpenGL e
   Compute quando disponíveis. O segundo DS pode usar um renderizador diferente.
3. Alterne 20 vezes, converse, faça uma troca e uma batalha. Saia da sala,
   feche e reabra P2. Confira os dois saves após reiniciar. Repita o perfil
   mais rápido após 15 minutos para investigar redução térmica.

presentFPS conta texturas novas entregues ao frontend. repeats conta repetições.
Nenhum deles mede varreduras físicas do painel. cpuMs mede a thread emuladora.
Os tempos por componente incluem esperas e são amostrados. rasterSubmit fica
dentro de lcd. wirelessMs e paceMs já entram em waitMs. gpuIntervalMs é um
intervalo GLES que pode incluir ociosidade, com NA sem resultado válido.
batteryC é a temperatura da bateria. thermalStatus é o nível térmico do sistema.
As seções P1 RunFrame e P2 RunFrame podem ser capturadas no Perfetto durante a
medição. Sem avanço rápido, o alvo é 60 FPS em cada DS.

## Benchmarks no telefone a partir da engrenagem

Abra a engrenagem no canto superior direito. Em Resultados confira o build,
o perfil e os estados reais do JIT, memória rápida e renderizador. P2 usa
software nativo. Para comparar OpenGL e Compute use P1 e reabra os jogos
após mudar opções de inicialização. Não altere ajustes durante uma troca.

Meça na mesma cena. O histórico mantém oito registros locais. A comparação
agrupa por jogador selecionado, número de DS, JIT, renderizador, solicitação
de velocidade, pareamento, memória rápida e thread 3D. A pontuação é a
velocidade do jogador mais lento. Uma mudança detectada ou pausa torna a
medição parcial. Não há identificação automática da cena ou da ROM.

Nos TXT, semaphoreMs e mutexMs cobrem esperas instrumentadas da plataforma
na thread emuladora. Elas podem coincidir com wirelessMs. hidden conta
quadros em segundo plano e published conta novas entregas à fila. Omitir
a composição não elimina a rasterização 3D. cpuMHz reflete apenas leituras
permitidas pelo Android no início e fim da medição. O perfil Máximo limita
a apresentação automática em avanço rápido a 30 por segundo, mantendo
a CPU emulada livre para buscar a velocidade solicitada.

Para comparar janelas e sprites no teste de host, execute
`OBJ_BENCH=1 python3 tests/compare-host.py /caminho/antes/dual /caminho/depois/dual`
compilando o mesmo teste em diretórios limpos com cada revisão do núcleo.
O teste de sprites usa como referência a saída do núcleo 0bbd8a63.

## Avanço rápido por jogador

Segure ⏩ para configurar o jogador visível. Na engrenagem, Avanço rápido
permite configurar P1 e P2 antes de iniciar uma partida. Um toque curto
liga ou desliga a aceleração. Os alvos são 120, 480 e 960 quadros emulados
por segundo. A opção Geral mantém a preferência anterior.

Fora do pareamento o DS oculto mantém 60 FPS. Com os dois rádios ativos,
ambos seguem o alvo do jogador visível. O modo geral ilimitado passa a 2×
enquanto pareado. Três quadros consecutivos de um DS com novos timeouts
ativam fallback=1. O par tenta acelerar após 180 quadros limpos de cada jogador, com espera progressiva até 1440 quadros em falhas repetidas.
Compare targetFPS com actual e emuFPS. A proteção não garante estabilidade.
Teste 2× primeiro, com cópias dos saves e sem troca de itens importantes.
