# 5. Anexos no banco, com tipo conferido pelos bytes

## Contexto
Anexos são documentos de trabalho pequenos (até 10 MB). Um storage à parte traz mais uma peça para configurar, fazer
backup e manter coerente com o banco.

## Decisão
- O conteúdo fica em `attachment.data` (bytea), apagado em cascata com a tarefa e incluído no mesmo backup.
- O tipo é decidido pela assinatura dos primeiros bytes (`collab/domain/FileType`); o nome só desempata ZIP × DOCX e
  texto × CSV. HTML com nome de imagem é recusado.
- O download sai sempre como anexo, com `nosniff` e CSP `sandbox`: um arquivo nunca vira página no domínio do app.
- Limites: 10 MB por arquivo, 50 por tarefa, 100 envios por hora por pessoa.

## Consequências
- Simples de operar no tamanho atual. Com volume grande, mover os bytes para um storage de objetos mantendo a mesma API.
