# Mutirão

Gerenciamento de projetos para equipes: organizações, equipes, quadro Kanban, comentários, anexos, notificações em
tempo real e relatórios. Implementação própria, inspirada em funcionalidades comuns de ferramentas como Trello e Jira.

![Duas pessoas no mesmo quadro: a da esquerda arrasta os cartões e a tela da direita se atualiza sozinha, com destaque amarelo](docs/img/tempo-real.gif)

*À esquerda a Ana arrasta os cartões; à direita, a tela da Bia acompanha na hora, sem recarregar.*

[![CI](https://github.com/Felipecm1911/mutirao/actions/workflows/ci.yml/badge.svg)](https://github.com/Felipecm1911/mutirao/actions/workflows/ci.yml)
[![CodeQL](https://github.com/Felipecm1911/mutirao/actions/workflows/codeql.yml/badge.svg)](https://github.com/Felipecm1911/mutirao/actions/workflows/codeql.yml)

## O que dá para fazer

- **Organizações e equipes**: convide pessoas por e-mail (link de uso único, válido por 7 dias), agrupe em equipes e
  coloque uma equipe inteira num projeto de uma vez.
- **Permissões por projeto**: gerente (quadro e pessoas), membro (cria e move tarefas), leitor (consulta e comenta).
  Admin e dono da organização gerenciam todos os projetos. Quem não tem acesso recebe 404, como se o projeto não
  existisse.
- **Tarefas**: código sequencial por projeto (SITE-42), prioridade, etiquetas, vários responsáveis, início e prazo.
- **Quadro Kanban**: colunas configuráveis (nome, ordem, o que conta como concluído, limite WIP). Arraste com mouse,
  toque ou teclado, com anúncios em português para leitor de tela.
- **Colaboração**: comentários com @menção, anexos até 10 MB, histórico completo de cada tarefa (de → para).
- **Tempo real**: quando alguém move ou cria uma tarefa, o quadro de todo mundo se atualiza e o cartão mexido ganha um
  destaque amarelo-ipê por alguns segundos.
- **Notificações**: atribuição, menção, comentário nas suas tarefas, tarefa concluída e "vence amanhã" (rotina diária).
- **Relatórios**: progresso, produtividade por semana, evolução de 30 dias, distribuição por responsável, tarefas por
  coluna e prioridade, planilha CSV para o Excel.

| Painel | Detalhe da tarefa |
|---|---|
| ![Painel inicial](docs/img/painel.png) | ![Painel lateral da tarefa](docs/img/tarefa.png) |
| **Relatórios** | **Modo escuro** |
| ![Relatórios do projeto](docs/img/relatorios.png) | ![Quadro no modo escuro](docs/img/quadro-escuro.png) |

## Rodar

Precisa de Docker.

```bash
cp .env.example .env        # troque POSTGRES_PASSWORD
docker compose up -d --build
```

- App: http://localhost:5186
- E-mails (convites, senha): http://localhost:8026 (Mailpit)
- API: http://localhost:5186/swagger-ui/index.html

Contas de demonstração da organização fictícia "Estúdio Aurora" (senha `demo1234`):

| E-mail | Papel |
|---|---|
| ana@mutirao.test | dona da organização |
| bruno@mutirao.test | administrador |
| carla@mutirao.test, diego@mutirao.test | membros |
| elisa@mutirao.test | leitora no projeto SITE, membro no MKT |

Para subir sem os dados demo: `FLYWAY_LOCATIONS=classpath:db/migration` no `.env`.

### Desenvolvimento

```bash
docker compose up -d db mailpit
cd backend && ./mvnw spring-boot:run          # API em :8084
cd frontend && npm install && npm run dev     # app em :5185 (proxy para a API e o WebSocket)
```

## Arquitetura

```
backend/   Java 21 · Spring Boot 4 · Spring Security (sessão + CSRF) · Spring Data JPA (contas) + JdbcTemplate
           Bean Validation · Flyway · PostgreSQL · Spring WebSocket · springdoc
frontend/  React 19 · TypeScript · Vite · Tailwind 4 · TanStack Query · dnd-kit · React Hook Form + Zod · Recharts
docs/      arquitetura e modelo de dados, decisões (ADRs)
```

Pacotes do backend por funcionalidade: `auth`, `users`, `orgs`, `projects`, `tasks`, `collab`, `history`,
`notifications`, `realtime`, `reports`, `shared`. O ArchUnit impede ciclos entre eles. Detalhes em
[docs/arquitetura.md](docs/arquitetura.md).

Decisões registradas:
1. [Posição decimal e trava na coluna](docs/adr/0001-posicao-decimal-e-trava-na-coluna.md): movimentos
   simultâneos sem cartão perdido.
2. [Versão otimista](docs/adr/0002-versao-otimista.md): ninguém sobrescreve a edição do outro sem saber.
3. [O WebSocket só avisa](docs/adr/0003-tempo-real-so-avisa.md): os dados sempre passam pelas checagens de acesso.
4. [Histórico só de inserção](docs/adr/0004-historico-so-insercao.md): um trigger no banco impede reescrever o passado.
5. [Anexos no banco](docs/adr/0005-anexos-no-banco.md): tipo conferido pelos bytes, download sempre como anexo.

## Segurança

- Sessão em cookie HttpOnly + CSRF; limite de login por e-mail+IP e por conta; senhas em BCrypt.
- Toda autorização no backend, por uma porta única (`ProjectAccess`); 404 para quem não tem acesso, 403 para papel
  insuficiente.
- Tokens de convite e de senha guardados só como hash; uso único e com validade.
- Anexos: tipo pelos bytes, nome limpo, download com `Content-Disposition: attachment`, `nosniff` e CSP `sandbox`.
- WebSocket com origem conferida e fechado quando a sessão acaba.
- CSV com fórmulas neutralizadas; nginx com CSP, `nosniff` e `frame-ancestors 'none'`.

## Testes

| Camada | O quê | Comando |
|---|---|---|
| Unitários (JUnit) | permissões, posição no quadro, @menções, tipo de arquivo, CSV, arquitetura | `cd backend && ./mvnw test` |
| Integração (Testcontainers + Postgres) | permissões de cada papel, movimentos simultâneos, conflito de versão, upload, notificações, histórico imutável, relatórios, WebSocket real | `cd backend && ./mvnw verify` |
| Mutação (PIT) | regras puras | `./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage` |
| Vitest | datas e prazos no fuso de Brasília, quadro otimista, formulários | `cd frontend && npm test` |
| Playwright + axe | criar, arrastar (mouse e teclado), mover no celular, duas pessoas em tempo real, conflito, leitor, menção, anexo, convite pelo e-mail, acessibilidade nos dois temas | `cd frontend && npm run e2e` (com o compose no ar) |

## Licença

MIT
