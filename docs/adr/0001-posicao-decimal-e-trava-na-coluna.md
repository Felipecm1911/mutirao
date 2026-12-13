# 1. Posição decimal no cartão e trava na coluna de destino

## Contexto
Arrastar um cartão muda a ordem da coluna. Renumerar a coluna inteira a cada movimento grava muitas linhas e briga
com outras pessoas movendo cartões ao mesmo tempo.

## Decisão
- Cada tarefa guarda uma posição decimal. Mover grava só a linha do cartão, com a média entre o vizinho de cima e o de
  baixo (`tasks/domain/Positions`). Sem espaço entre os vizinhos, a coluna é renumerada (1024, 2048…).
- O cliente não manda a posição, só "abaixo de qual cartão" (`afterTaskId`). O servidor calcula com o estado do banco.
- Antes de calcular, a linha da coluna de destino é travada (`select … for update`). Movimentos simultâneos para a
  mesma coluna entram em fila; colunas diferentes não se bloqueiam.

## Consequências
- Teste com 16 movimentos simultâneos para o mesmo lugar: nenhum cartão perdido, nenhuma posição repetida.
- Se o cartão de referência saiu da coluna no meio do caminho, a resposta é 409 e o quadro recarrega.
