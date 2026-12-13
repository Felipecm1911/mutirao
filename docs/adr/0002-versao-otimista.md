# 2. Versão otimista nas tarefas

## Contexto
Duas pessoas editam a mesma tarefa. Sem controle, quem salva por último apaga o que a outra fez sem saber.

## Decisão
- Toda escrita em tarefa (editar, mover) envia a `version` que o cliente viu. O `UPDATE … WHERE version = ?` não
  encontra linha se alguém salvou antes, e a API responde 409.
- No painel da tarefa, a versão de referência é a do momento em que a edição começou. A atualização em tempo real
  troca os dados exibidos, mas não essa versão (senão o "Salvar" passaria por cima do colega).
- No 409 o formulário mantém o texto digitado e oferece "Ver a versão atual".

## Consequências
- Mover um cartão que outra pessoa acabou de editar também dá 409. O quadro recarrega e a pessoa tenta de novo.
- Teste: 6 pedidos simultâneos movendo o mesmo cartão com a mesma versão, exatamente 1 vence.
