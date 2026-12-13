# Mutirão — arquitetura e modelo de dados

Plataforma colaborativa de gerenciamento de projetos: organizações, equipes, projetos, quadro Kanban,
comentários, anexos, histórico, notificações em tempo real e relatórios. Implementação própria, inspirada
em funcionalidades comuns de ferramentas como Trello e Jira.

## 1. Conceitos

```
Organização ─┬─ Membros (OWNER · ADMIN · MEMBER)
             ├─ Equipes ── membros da organização
             ├─ Convites (e-mail + link com token, expira em 7 dias)
             └─ Projetos ─┬─ Membros do projeto (MANAGER · MEMBER · VIEWER)
                          ├─ Colunas do quadro (ordem, categoria A FAZER/EM ANDAMENTO/CONCLUÍDO, limite WIP)
                          ├─ Etiquetas (nome + cor)
                          ├─ Tarefas ─┬─ responsáveis, etiquetas, prioridade, datas, descrição
                          │           ├─ Comentários (com @menção)
                          │           └─ Anexos
                          └─ Histórico (livro de eventos, só inserção)
```

- Um usuário pode estar em várias organizações; o app tem um seletor de organização na sidebar.
- Cada projeto tem uma **sigla** (ex.: `SITE`) e as tarefas recebem número sequencial: `SITE-42`.
- O **status** da tarefa é a coluna em que ela está. A categoria da coluna diz o que é "concluído":
  ao entrar numa coluna CONCLUÍDO a tarefa ganha `completed_at`; ao sair, perde.
- "Adicionar equipe ao projeto" adiciona os membros atuais da equipe como MEMBER (cópia, não vínculo vivo).

## 2. Permissões

Autorização sempre no backend. Sem acesso a um recurso, a API responde **404** (não revela que existe);
com acesso de leitura mas sem permissão para a ação, **403**.

| Ação | VIEWER | MEMBER | MANAGER | Admin/Owner da org |
|---|---|---|---|---|
| Ver projeto, quadro, tarefas, histórico, relatórios | ✅ | ✅ | ✅ | ✅ (todos os projetos da org) |
| Comentar | ✅ | ✅ | ✅ | ✅ |
| Criar, editar e mover tarefas; anexar | — | ✅ | ✅ | ✅ |
| Apagar o próprio comentário ou anexo | ✅ | ✅ | ✅ | ✅ |
| Apagar tarefa, comentário ou anexo de outros | — | — | ✅ | ✅ |
| Colunas, etiquetas, membros, dados e arquivamento do projeto | — | — | ✅ | ✅ |

| Organização | MEMBER | ADMIN | OWNER |
|---|---|---|---|
| Criar projeto (vira MANAGER dele) | ✅ | ✅ | ✅ |
| Equipes, convites, remover membros | — | ✅ | ✅ |
| Mudar papéis, promover a ADMIN | — | — | ✅ |

A organização sempre tem ao menos um OWNER (o último não pode sair nem ser rebaixado).

## 3. Modelo de dados (PostgreSQL)

| Tabela | Campos principais |
|---|---|
| `app_user` | id, name, email (único, minúsculo), password_hash, created_at |
| `organization` | id, name, created_at |
| `org_member` | (org_id, user_id), role, joined_at |
| `team` / `team_member` | id, org_id, name, description / (team_id, user_id) |
| `invite` | id, org_id, email, role, token_hash, invited_by, expires_at, accepted_at |
| `project` | id, org_id, key (único na org), name, description, archived_at, next_number, created_by, version |
| `project_member` | (project_id, user_id), role |
| `board_column` | id, project_id, name, position, category, wip_limit, version |
| `label` | id, project_id, name, color |
| `task` | id, project_id, number, column_id, position, title, description, priority, start_date, due_date, completed_at, created_by, created_at, updated_at, **version** |
| `task_assignee` / `task_label` | (task_id, user_id) / (task_id, label_id) |
| `comment` | id, task_id, author_id, body, created_at, edited_at |
| `attachment` | id, task_id, uploader_id, filename, content_type, size, sha256, data (bytea), created_at |
| `task_event` | id, project_id, task_id, task_ref, actor_id, type, changes (jsonb), created_at — **trigger bloqueia UPDATE/DELETE** |
| `notification` | id, user_id, type, project_id, task_id, actor_id, text, dedup_key (único), read_at, created_at |
| `rate_limit_hit` | chave, instante (limites de login, cadastro e convites) |

Sessões em `spring_session` (Spring Session JDBC).

## 4. Kanban e concorrência

- **Posição**: número decimal; mover um cartão entre `A` e `B` grava a média das posições. Quando o espaço
  entre vizinhos fica pequeno demais, a coluna é renumerada (1024, 2048, …).
- **Mover**: `POST /api/tasks/{id}/move { columnId, afterTaskId?, version }`. O servidor trava a linha da coluna
  de destino (`SELECT … FOR UPDATE`) para serializar movimentos simultâneos na mesma coluna e calcula a posição
  com os dados atuais do banco (o cliente não manda posição).
- **Conflito**: toda escrita em tarefa leva a `version` que o cliente viu. Se outra pessoa alterou antes,
  a API responde **409** com o estado atual; o quadro desfaz o movimento otimista e mostra um aviso.
- **Limite WIP**: aviso visual (coluna acima do limite fica destacada); não bloqueia.

## 5. Tempo real

- WebSocket simples em `/ws` (Spring WebSocket, sem STOMP). O aperto de mão usa o cookie de sessão; sem sessão, recusa.
- Depois que a transação confirma (`@TransactionalEventListener(AFTER_COMMIT)`), o servidor envia
  `{ type, projectId, taskId, actorId }` às conexões dos membros do projeto, e as notificações novas ao destinatário.
- O cliente não confia no conteúdo do evento: ele só invalida as consultas do TanStack Query, que buscam de novo pela API
  (com as permissões de sempre).
- Limite conhecido: as conexões vivem na memória de uma instância. Para várias instâncias, usar Postgres LISTEN/NOTIFY ou um broker.

## 6. Colaboração

- **Comentários**: texto puro (renderizado como texto, nunca HTML), `@nome` menciona membros do projeto.
- **Anexos**: até 10 MB por arquivo e 50 por tarefa. Tipos aceitos conferidos pelos **bytes iniciais** (não pela extensão):
  PNG, JPEG, GIF, WebP, PDF, ZIP/DOCX/XLSX/PPTX, TXT/CSV/MD (UTF-8 sem bytes nulos). Download com
  `Content-Disposition: attachment` e `X-Content-Type-Options: nosniff`.
- **Histórico**: cada criação, edição (campo de → para), movimento, comentário, anexo e exclusão grava um `task_event`.
  O banco impede alterar ou apagar eventos.
- **Notificações** (no app, em tempo real): atribuído a uma tarefa, mencionado, comentário em tarefa sua, tarefa sua
  movida para concluído, convite aceito, e "vence amanhã" (rotina diária, sem duplicar via `dedup_key`).

## 7. Relatórios

Por projeto (e um resumo da organização no dashboard):
- Progresso: % concluído, abertas, atrasadas (`due_date < hoje` e não concluída), concluídas.
- Produtividade: concluídas por semana (12 semanas) e criadas × concluídas.
- Distribuição por responsável: abertas, atrasadas e concluídas de cada pessoa.
- Burnup: total de tarefas × concluídas acumuladas por dia (30 dias).
- Exportação CSV das tarefas (";" + BOM, fórmulas neutralizadas).

## 8. Arquitetura

```
mutirao/
  backend/    Java 21 · Spring Boot 4 · Spring Security (sessão + CSRF) · Spring Data JPA · JdbcTemplate · Bean Validation
              Flyway · PostgreSQL · Spring WebSocket · springdoc
  frontend/   React · TypeScript · Vite · Tailwind 4 · TanStack Query · dnd-kit · React Hook Form + Zod · Recharts
  docs/       arquitetura, ADRs
  docker-compose.yml   db · backend · frontend (nginx) · mailpit
```

- Backend em pacotes por funcionalidade: `auth`, `users`, `orgs` (organizações, equipes, convites), `projects`
  (projetos, membros, colunas, etiquetas), `tasks`, `collab` (comentários, anexos, histórico), `notifications`,
  `realtime`, `reports`, `shared`. Regras de dependência travadas com ArchUnit.
- Toda checagem de acesso passa por um único `ProjectAccess` (`require(projectId, ação)`), testado à parte.
- Erros como ProblemDetail (RFC 9457). Bean Validation no servidor, Zod no cliente.
- Frontend: sidebar (organização, projetos, equipes), dashboard, quadro, lista com filtros, painel lateral da tarefa,
  relatórios, equipes, configurações do projeto. Modo claro/escuro (segue o sistema, com botão).
- Portas locais (escolhidas para não colidir com outros projetos na mesma máquina): web 5186, Vite 5185, backend 8084, Postgres 5436, Mailpit 8026.

## 9. Testes

- Unitários (TDD primeiro): cálculo de posição e renumeração, regra de permissão, detecção de tipo de arquivo,
  extração de @menções, cálculos dos relatórios.
- Integração (Testcontainers + PostgreSQL): permissões de cada papel em cada endpoint (404/403), movimentos simultâneos
  (várias threads movendo cartões na mesma coluna: sem posições repetidas, sem perder cartão), conflito de versão (409),
  upload (limite, tipo falso), notificações, histórico imutável, integridade (cascatas, chaves únicas).
- Vitest: utilitários e componentes (cálculo otimista do quadro, formulários).
- Playwright: criar tarefa, arrastar entre colunas (mouse e teclado), dois navegadores vendo a mudança em tempo real,
  conflito, acessibilidade com axe.

## 10. Etapas

1. Planejamento (este documento)
2. Usuários: cadastro, login, organizações, equipes, convites, acesso por projeto
3. Projetos e tarefas: CRUD, prioridades, etiquetas, responsáveis, datas, descrições
4. Kanban: colunas configuráveis, arrastar e soltar, posição e status persistidos
5. Colaboração: comentários, anexos, histórico, notificações, tempo real
6. Relatórios
7. Testes de ponta a ponta, revisão de permissões e concorrência

## Fora do escopo (por ora)

Subtarefas, sprints, campos personalizados, integração com e-mail além de convites, aplicativo móvel nativo,
várias instâncias do backend.
