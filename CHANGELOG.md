# Changelog

Formato baseado em [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/); versões em [SemVer](https://semver.org/lang/pt-BR/).

## [1.0.0] - 2026-12-12

### Adicionado
- Contas, login por sessão com CSRF, limite de tentativas (por e-mail e IP, e por conta), recuperação de senha.
- Organizações com papéis (dono, administrador, membro), equipes e convites por e-mail com link de uso único.
- Projetos com sigla, papéis por projeto (gerente, membro, leitor), arquivamento e exclusão.
- Tarefas com prioridade, etiquetas, responsáveis, início e prazo; número sequencial por projeto (SITE-42).
- Quadro Kanban com colunas configuráveis, limite WIP, arrastar e soltar por mouse, toque e teclado.
- Concorrência: trava por coluna nos movimentos e versão otimista nas edições (409 com aviso na tela).
- Comentários com @menção, anexos de até 10 MB com tipo conferido pelos bytes, histórico só de inserção.
- Notificações no app e atualização em tempo real por WebSocket; aviso diário de "vence amanhã".
- Relatórios: progresso, produtividade semanal, evolução de 30 dias, distribuição por responsável, CSV.
- Painel inicial, lista com filtros, modo escuro e layout para celular.
