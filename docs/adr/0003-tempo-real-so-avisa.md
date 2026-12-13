# 3. O WebSocket só avisa; os dados vêm da API

## Contexto
O quadro precisa refletir na hora o que outras pessoas fazem. Mandar os dados pelo WebSocket duplicaria as regras de
permissão (quem pode ver qual tarefa, quais campos).

## Decisão
- WebSocket simples em `/ws` (sem STOMP). O aperto de mão exige a sessão e confere a origem.
- Depois do commit, o servidor envia só `{type, projectId, taskId, actorId}` para quem enxerga o projeto.
- O navegador transforma o aviso em recarga das consultas afetadas (TanStack Query). Os dados passam sempre pelas
  mesmas rotas e checagens de acesso.
- Conexões de sessões encerradas (sair, trocar a senha) são fechadas a cada 30 segundos.

## Consequências
- Um aviso perdido custa no máximo uma tela desatualizada até a próxima ação; ao reconectar, o app recarrega tudo.
- As conexões vivem na memória de uma instância. Para escalar horizontalmente, repassar os avisos por
  `LISTEN/NOTIFY` do Postgres ou por um broker.
