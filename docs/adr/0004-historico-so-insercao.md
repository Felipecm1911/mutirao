# 4. Histórico auditável só de inserção, garantido pelo banco

## Contexto
O histórico precisa ser confiável: quem mudou o quê, quando, de qual valor para qual.

## Decisão
- `task_event` guarda tipo, autor, data e as mudanças em JSON (`campo`, `de`, `para`, já com nomes legíveis).
- Um trigger recusa `UPDATE` e `DELETE` na tabela. A única exceção é a cascata de quando o projeto inteiro é apagado.
- A tabela não tem chave estrangeira para a tarefa: apagar a tarefa não apaga o registro de que ela existiu e foi
  apagada.

## Consequências
- Nem um bug no código consegue reescrever o passado (há teste tentando).
- Corrigir um registro errado é inserir outro, nunca editar.
