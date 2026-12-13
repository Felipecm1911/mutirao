-- Dados demonstrativos: a organização fictícia "Estúdio Aurora". Todas as contas usam a senha "demo1234".
-- Ids determinísticos via md5(chave)::uuid. Datas relativas a hoje: o painel sempre parece "vivo".

CREATE OR REPLACE FUNCTION pg_temp.k(key text) RETURNS uuid LANGUAGE sql IMMUTABLE AS $$ SELECT md5(key)::uuid $$;

INSERT INTO app_user (id, name, email, password_hash, created_at) VALUES
 (pg_temp.k('ana'),   'Ana Souza',    'ana@mutirao.test',   '{bcrypt}$2a$10$lOxvOw.poaczJBy8N0Oee.wthxzZNzXM5dL/WsNjeYiSgAErLkr7m', now() - interval '90 days'),
 (pg_temp.k('bruno'), 'Bruno Lima',   'bruno@mutirao.test', '{bcrypt}$2a$10$lOxvOw.poaczJBy8N0Oee.wthxzZNzXM5dL/WsNjeYiSgAErLkr7m', now() - interval '90 days'),
 (pg_temp.k('carla'), 'Carla Mendes', 'carla@mutirao.test', '{bcrypt}$2a$10$lOxvOw.poaczJBy8N0Oee.wthxzZNzXM5dL/WsNjeYiSgAErLkr7m', now() - interval '80 days'),
 (pg_temp.k('diego'), 'Diego Rocha',  'diego@mutirao.test', '{bcrypt}$2a$10$lOxvOw.poaczJBy8N0Oee.wthxzZNzXM5dL/WsNjeYiSgAErLkr7m', now() - interval '70 days'),
 (pg_temp.k('elisa'), 'Elisa Prado',  'elisa@mutirao.test', '{bcrypt}$2a$10$lOxvOw.poaczJBy8N0Oee.wthxzZNzXM5dL/WsNjeYiSgAErLkr7m', now() - interval '60 days');

INSERT INTO organization (id, name, created_at) VALUES (pg_temp.k('aurora'), 'Estúdio Aurora', now() - interval '90 days');

INSERT INTO org_member (org_id, user_id, role) VALUES
 (pg_temp.k('aurora'), pg_temp.k('ana'),   'OWNER'),
 (pg_temp.k('aurora'), pg_temp.k('bruno'), 'ADMIN'),
 (pg_temp.k('aurora'), pg_temp.k('carla'), 'MEMBER'),
 (pg_temp.k('aurora'), pg_temp.k('diego'), 'MEMBER'),
 (pg_temp.k('aurora'), pg_temp.k('elisa'), 'MEMBER');

INSERT INTO team (id, org_id, name, description) VALUES
 (pg_temp.k('t-prod'), pg_temp.k('aurora'), 'Produto',    'Descoberta, priorização e design'),
 (pg_temp.k('t-eng'),  pg_temp.k('aurora'), 'Engenharia', 'Front-end, back-end e infraestrutura'),
 (pg_temp.k('t-mkt'),  pg_temp.k('aurora'), 'Marketing',  'Conteúdo, campanhas e redes');

INSERT INTO team_member (team_id, org_id, user_id) VALUES
 (pg_temp.k('t-prod'), pg_temp.k('aurora'), pg_temp.k('ana')),
 (pg_temp.k('t-prod'), pg_temp.k('aurora'), pg_temp.k('carla')),
 (pg_temp.k('t-eng'),  pg_temp.k('aurora'), pg_temp.k('bruno')),
 (pg_temp.k('t-eng'),  pg_temp.k('aurora'), pg_temp.k('diego')),
 (pg_temp.k('t-eng'),  pg_temp.k('aurora'), pg_temp.k('carla')),
 (pg_temp.k('t-mkt'),  pg_temp.k('aurora'), pg_temp.k('elisa'));

-- ===== projetos, membros, colunas, etiquetas =====

INSERT INTO project (id, org_id, key, name, description, created_by, created_at) VALUES
 (pg_temp.k('SITE'), pg_temp.k('aurora'), 'SITE', 'Novo site institucional',
  'Redesenho do site com páginas de serviços, portfólio e blog.', pg_temp.k('ana'), now() - interval '75 days'),
 (pg_temp.k('APP'),  pg_temp.k('aurora'), 'APP',  'App de agendamentos',
  'Aplicativo para clientes marcarem sessões no estúdio.', pg_temp.k('bruno'), now() - interval '60 days'),
 (pg_temp.k('MKT'),  pg_temp.k('aurora'), 'MKT',  'Campanha de lançamento',
  'Lançamento do site e do app nas redes e por e-mail.', pg_temp.k('ana'), now() - interval '30 days');

INSERT INTO project_member (project_id, org_id, user_id, role) VALUES
 (pg_temp.k('SITE'), pg_temp.k('aurora'), pg_temp.k('ana'),   'MANAGER'),
 (pg_temp.k('SITE'), pg_temp.k('aurora'), pg_temp.k('carla'), 'MEMBER'),
 (pg_temp.k('SITE'), pg_temp.k('aurora'), pg_temp.k('diego'), 'MEMBER'),
 (pg_temp.k('SITE'), pg_temp.k('aurora'), pg_temp.k('elisa'), 'VIEWER'),
 (pg_temp.k('APP'),  pg_temp.k('aurora'), pg_temp.k('bruno'), 'MANAGER'),
 (pg_temp.k('APP'),  pg_temp.k('aurora'), pg_temp.k('carla'), 'MEMBER'),
 (pg_temp.k('APP'),  pg_temp.k('aurora'), pg_temp.k('diego'), 'MEMBER'),
 (pg_temp.k('MKT'),  pg_temp.k('aurora'), pg_temp.k('ana'),   'MANAGER'),
 (pg_temp.k('MKT'),  pg_temp.k('aurora'), pg_temp.k('elisa'), 'MEMBER');

INSERT INTO board_column (id, project_id, name, position, category, wip_limit)
SELECT pg_temp.k(p || '-c' || c.pos), pg_temp.k(p), c.name, c.pos, c.cat, c.wip
FROM unnest(array['SITE', 'APP', 'MKT']) p,
     (VALUES (0, 'A fazer', 'TODO', NULL::int), (1, 'Em andamento', 'IN_PROGRESS', 3), (2, 'Em revisão', 'IN_PROGRESS', 2),
             (3, 'Concluído', 'DONE', NULL)) AS c(pos, name, cat, wip);

INSERT INTO label (id, project_id, name, color)
SELECT pg_temp.k(p || '-l-' || l.name), pg_temp.k(p), l.name, l.color
FROM unnest(array['SITE', 'APP', 'MKT']) p,
     (VALUES ('front', '#3b82f6'), ('back', '#10b981'), ('design', '#d946ef'), ('bug', '#ef4444'), ('conteúdo', '#f59e0b')) AS l(name, color);

-- ===== tarefas =====
-- col: 0 a fazer, 1 em andamento, 2 em revisão, 3 concluído. due/created/done: dias relativos a hoje.
CREATE OR REPLACE FUNCTION pg_temp.t(proj text, num int, col int, title text, prio text, due int, created int, done int,
                                     people text[], labels text[], descr text DEFAULT '') RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    tid uuid := pg_temp.k(proj || '-' || num);
    p text;
BEGIN
    INSERT INTO task (id, project_id, number, column_id, position, title, description, priority, due_date, completed_at,
                      created_by, created_at, updated_at)
    VALUES (tid, pg_temp.k(proj), num, pg_temp.k(proj || '-c' || col), num * 1024, title, descr, prio,
            CASE WHEN due IS NULL THEN NULL ELSE current_date + due END,
            CASE WHEN done IS NULL THEN NULL ELSE now() - make_interval(days => done) END,
            (SELECT created_by FROM project WHERE id = pg_temp.k(proj)),
            now() - make_interval(days => created), now() - make_interval(days => coalesce(done, created)));
    FOREACH p IN ARRAY people LOOP
        INSERT INTO task_assignee (task_id, project_id, user_id) VALUES (tid, pg_temp.k(proj), pg_temp.k(p));
    END LOOP;
    FOREACH p IN ARRAY labels LOOP
        INSERT INTO task_label (task_id, project_id, label_id) VALUES (tid, pg_temp.k(proj), pg_temp.k(proj || '-l-' || p));
    END LOOP;
    INSERT INTO task_event (project_id, task_id, task_ref, actor_id, type, changes, created_at)
    VALUES (pg_temp.k(proj), tid, proj || '-' || num, (SELECT created_by FROM project WHERE id = pg_temp.k(proj)), 'CREATED',
            jsonb_build_array(jsonb_build_object('field', 'title', 'from', NULL, 'to', title)), now() - make_interval(days => created));
    IF done IS NOT NULL THEN
        INSERT INTO task_event (project_id, task_id, task_ref, actor_id, type, changes, created_at)
        VALUES (pg_temp.k(proj), tid, proj || '-' || num, pg_temp.k(coalesce(people[1], 'ana')), 'MOVED',
                jsonb_build_array(jsonb_build_object('field', 'column', 'from', 'Em revisão', 'to', 'Concluído')),
                now() - make_interval(days => done));
    END IF;
END $$;

SELECT pg_temp.t('SITE', 1,  3, 'Levantar requisitos com a diretoria', 'HIGH',   NULL, 74, 68, array['ana'], array['conteúdo'],
                 'Entrevistas com os sócios e lista das páginas obrigatórias.');
SELECT pg_temp.t('SITE', 2,  3, 'Mapa do site e fluxo de navegação', 'MEDIUM', NULL, 70, 60, array['carla'], array['design']);
SELECT pg_temp.t('SITE', 3,  3, 'Protótipo da página inicial', 'HIGH', NULL, 65, 49, array['carla'], array['design']);
SELECT pg_temp.t('SITE', 4,  3, 'Configurar repositório e CI', 'MEDIUM', NULL, 62, 55, array['diego'], array['back']);
SELECT pg_temp.t('SITE', 5,  3, 'Componentes base (botões, cards, grid)', 'MEDIUM', NULL, 50, 33, array['diego'], array['front']);
SELECT pg_temp.t('SITE', 6,  3, 'Página de serviços', 'MEDIUM', NULL, 40, 19, array['diego','carla'], array['front']);
SELECT pg_temp.t('SITE', 7,  3, 'Formulário de contato com anti-spam', 'HIGH', NULL, 35, 11, array['diego'], array['front','back']);
SELECT pg_temp.t('SITE', 8,  2, 'Página de portfólio com filtros', 'HIGH', 2, 28, NULL, array['diego'], array['front'],
                 'Filtrar por tipo de projeto e ano. Imagens com carregamento preguiçoso.');
SELECT pg_temp.t('SITE', 9,  1, 'Blog: listagem e página do post', 'MEDIUM', 6, 21, NULL, array['carla'], array['front']);
SELECT pg_temp.t('SITE', 10, 1, 'Corrigir menu que some no Safari', 'URGENT', -2, 9, NULL, array['diego'], array['bug','front'],
                 'No iPhone o menu fixo some ao rolar. Reproduz no Safari 17.');
SELECT pg_temp.t('SITE', 11, 0, 'Textos da página "Sobre"', 'MEDIUM', -4, 18, NULL, array['ana'], array['conteúdo']);
SELECT pg_temp.t('SITE', 12, 0, 'Otimizar imagens (WebP e tamanhos)', 'LOW', 12, 7, NULL, array[]::text[], array['front']);
SELECT pg_temp.t('SITE', 13, 0, 'Política de privacidade e cookies', 'HIGH', 1, 5, NULL, array['ana'], array['conteúdo']);
SELECT pg_temp.t('SITE', 14, 0, 'Testes de acessibilidade', 'MEDIUM', 15, 3, NULL, array['carla'], array['front']);

SELECT pg_temp.t('APP', 1,  3, 'Definir fluxo de agendamento', 'HIGH', NULL, 58, 51, array['bruno'], array['design']);
SELECT pg_temp.t('APP', 2,  3, 'API de horários disponíveis', 'HIGH', NULL, 52, 37, array['diego'], array['back']);
SELECT pg_temp.t('APP', 3,  3, 'Login com e-mail e senha', 'MEDIUM', NULL, 49, 30, array['diego'], array['back','front']);
SELECT pg_temp.t('APP', 4,  3, 'Telas de escolha de serviço e horário', 'MEDIUM', NULL, 42, 24, array['carla'], array['front','design']);
SELECT pg_temp.t('APP', 5,  3, 'Lembrete por e-mail um dia antes', 'MEDIUM', NULL, 30, 8, array['bruno'], array['back']);
SELECT pg_temp.t('APP', 6,  2, 'Cancelamento e remarcação', 'HIGH', 3, 20, NULL, array['diego'], array['back','front']);
SELECT pg_temp.t('APP', 7,  1, 'Pagamento antecipado (Pix)', 'URGENT', -1, 16, NULL, array['bruno','diego'], array['back']);
SELECT pg_temp.t('APP', 8,  1, 'Horário duplicado em fuso diferente', 'HIGH', 0, 4, NULL, array['diego'], array['bug','back']);
SELECT pg_temp.t('APP', 9,  0, 'Painel do estúdio com agenda do dia', 'MEDIUM', 10, 12, NULL, array['carla'], array['front']);
SELECT pg_temp.t('APP', 10, 0, 'Publicar nas lojas', 'LOW', 25, 2, NULL, array[]::text[], array[]::text[]);

SELECT pg_temp.t('MKT', 1, 3, 'Calendário de posts do lançamento', 'MEDIUM', NULL, 29, 20, array['elisa'], array['conteúdo']);
SELECT pg_temp.t('MKT', 2, 3, 'Identidade visual da campanha', 'HIGH', NULL, 27, 14, array['elisa'], array['design']);
SELECT pg_temp.t('MKT', 3, 2, 'Vídeo curto para redes', 'HIGH', 4, 15, NULL, array['elisa'], array['conteúdo','design']);
SELECT pg_temp.t('MKT', 4, 1, 'E-mail de lançamento para clientes', 'MEDIUM', 7, 10, NULL, array['ana'], array['conteúdo']);
SELECT pg_temp.t('MKT', 5, 0, 'Parcerias com perfis locais', 'LOW', 20, 6, NULL, array['elisa'], array[]::text[]);

UPDATE project p SET next_number = (SELECT max(number) + 1 FROM task t WHERE t.project_id = p.id);

-- ===== conversas e notificações =====

INSERT INTO comment (id, task_id, author_id, body, created_at) VALUES
 (pg_temp.k('cm1'), pg_temp.k('SITE-10'), pg_temp.k('ana'),   '@Diego Rocha consegue olhar hoje? Os clientes estão reclamando.', now() - interval '2 days'),
 (pg_temp.k('cm2'), pg_temp.k('SITE-10'), pg_temp.k('diego'), 'Reproduzi. É o position: sticky dentro do overflow hidden. Corrijo amanhã cedo.', now() - interval '1 day'),
 (pg_temp.k('cm3'), pg_temp.k('SITE-8'),  pg_temp.k('carla'), 'Deixei as imagens finais na pasta do projeto.', now() - interval '3 days'),
 (pg_temp.k('cm4'), pg_temp.k('APP-7'),   pg_temp.k('bruno'), 'O banco liberou o ambiente de testes do Pix. @Diego Rocha bora integrar?', now() - interval '20 hours');

INSERT INTO task_event (project_id, task_id, task_ref, actor_id, type, changes, created_at) VALUES
 (pg_temp.k('SITE'), pg_temp.k('SITE-10'), 'SITE-10', pg_temp.k('ana'), 'COMMENTED',
  '[{"field":"comment","from":null,"to":"@Diego Rocha consegue olhar hoje? Os clientes estão reclamando."}]', now() - interval '2 days'),
 (pg_temp.k('SITE'), pg_temp.k('SITE-10'), 'SITE-10', pg_temp.k('diego'), 'MOVED',
  '[{"field":"column","from":"A fazer","to":"Em andamento"}]', now() - interval '1 day 2 hours'),
 (pg_temp.k('SITE'), pg_temp.k('SITE-10'), 'SITE-10', pg_temp.k('diego'), 'COMMENTED',
  '[{"field":"comment","from":null,"to":"Reproduzi. É o position: sticky dentro do overflow hidden. Corrijo amanhã cedo."}]', now() - interval '1 day'),
 (pg_temp.k('SITE'), pg_temp.k('SITE-8'), 'SITE-8', pg_temp.k('diego'), 'MOVED',
  '[{"field":"column","from":"Em andamento","to":"Em revisão"}]', now() - interval '5 hours'),
 (pg_temp.k('APP'), pg_temp.k('APP-7'), 'APP-7', pg_temp.k('bruno'), 'COMMENTED',
  '[{"field":"comment","from":null,"to":"O banco liberou o ambiente de testes do Pix. @Diego Rocha bora integrar?"}]', now() - interval '20 hours');

INSERT INTO notification (user_id, type, project_id, task_id, actor_id, text, read_at, created_at) VALUES
 (pg_temp.k('diego'), 'MENTIONED', pg_temp.k('SITE'), pg_temp.k('SITE-10'), pg_temp.k('ana'),
  'Ana Souza mencionou você em SITE-10: @Diego Rocha consegue olhar hoje? Os clientes estão reclamando.', now() - interval '1 day', now() - interval '2 days'),
 (pg_temp.k('diego'), 'MENTIONED', pg_temp.k('APP'), pg_temp.k('APP-7'), pg_temp.k('bruno'),
  'Bruno Lima mencionou você em APP-7: O banco liberou o ambiente de testes do Pix. @Diego Rocha bora integrar?', NULL, now() - interval '20 hours'),
 (pg_temp.k('ana'), 'COMMENTED', pg_temp.k('SITE'), pg_temp.k('SITE-10'), pg_temp.k('diego'),
  'Diego Rocha comentou em SITE-10: Reproduzi. É o position: sticky dentro do overflow hidden. Corrijo amanhã cedo.', NULL, now() - interval '1 day'),
 (pg_temp.k('ana'), 'DUE_SOON', pg_temp.k('SITE'), pg_temp.k('SITE-13'), NULL,
  'SITE-13 vence amanhã: Política de privacidade e cookies', NULL, now() - interval '3 hours');
