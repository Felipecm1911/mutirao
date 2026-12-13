CREATE TABLE app_user (
    id            uuid PRIMARY KEY,
    name          varchar(120) NOT NULL,
    email         varchar(254) NOT NULL UNIQUE, -- sempre normalizado (minúsculo, sem espaços)
    password_hash varchar(100) NOT NULL,
    active        boolean      NOT NULL DEFAULT true,
    created_at    timestamptz  NOT NULL DEFAULT now()
);

-- ===== organizações, equipes, convites =====

CREATE TABLE organization (
    id         uuid PRIMARY KEY,
    name       varchar(120) NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE org_member (
    org_id    uuid        NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    user_id   uuid        NOT NULL REFERENCES app_user (id),
    role      varchar(6)  NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    joined_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (org_id, user_id)
);
CREATE INDEX org_member_user_idx ON org_member (user_id);

CREATE TABLE team (
    id          uuid PRIMARY KEY,
    org_id      uuid         NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    name        varchar(80)  NOT NULL,
    description varchar(500) NOT NULL DEFAULT '',
    created_at  timestamptz  NOT NULL DEFAULT now(),
    UNIQUE (org_id, name)
);

-- só membros da organização (a FK composta garante; sair da org tira das equipes)
CREATE TABLE team_member (
    team_id uuid NOT NULL REFERENCES team (id) ON DELETE CASCADE,
    org_id  uuid NOT NULL,
    user_id uuid NOT NULL,
    PRIMARY KEY (team_id, user_id),
    FOREIGN KEY (org_id, user_id) REFERENCES org_member (org_id, user_id) ON DELETE CASCADE
);

CREATE TABLE invite (
    id          uuid PRIMARY KEY,
    org_id      uuid         NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    email       varchar(254) NOT NULL,
    role        varchar(6)   NOT NULL CHECK (role IN ('ADMIN', 'MEMBER')),
    token_hash  char(64)     NOT NULL UNIQUE, -- só o hash: quem lê o banco não usa o convite
    invited_by  uuid         NOT NULL REFERENCES app_user (id),
    expires_at  timestamptz  NOT NULL,
    accepted_at timestamptz,
    created_at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX invite_org_idx ON invite (org_id) WHERE accepted_at IS NULL;

-- ===== projetos =====

CREATE TABLE project (
    id          uuid PRIMARY KEY,
    org_id      uuid          NOT NULL REFERENCES organization (id) ON DELETE CASCADE,
    key         varchar(10)   NOT NULL CHECK (key ~ '^[A-Z][A-Z0-9]{1,9}$'),
    name        varchar(120)  NOT NULL,
    description varchar(2000) NOT NULL DEFAULT '',
    archived_at timestamptz,
    next_number int           NOT NULL DEFAULT 1,
    created_by  uuid          NOT NULL REFERENCES app_user (id),
    created_at  timestamptz   NOT NULL DEFAULT now(),
    version     int           NOT NULL DEFAULT 0,
    UNIQUE (org_id, key),
    UNIQUE (id, org_id)
);

-- só membros da organização podem estar no projeto
CREATE TABLE project_member (
    project_id uuid       NOT NULL,
    org_id     uuid       NOT NULL,
    user_id    uuid       NOT NULL,
    role       varchar(7) NOT NULL CHECK (role IN ('MANAGER', 'MEMBER', 'VIEWER')),
    PRIMARY KEY (project_id, user_id),
    FOREIGN KEY (project_id, org_id) REFERENCES project (id, org_id) ON DELETE CASCADE,
    FOREIGN KEY (org_id, user_id) REFERENCES org_member (org_id, user_id) ON DELETE CASCADE
);
CREATE INDEX project_member_user_idx ON project_member (user_id);

CREATE TABLE board_column (
    id         uuid PRIMARY KEY,
    project_id uuid        NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name       varchar(40) NOT NULL,
    position   int         NOT NULL,
    category   varchar(11) NOT NULL CHECK (category IN ('TODO', 'IN_PROGRESS', 'DONE')),
    wip_limit  int CHECK (wip_limit BETWEEN 1 AND 999),
    UNIQUE (id, project_id)
);
CREATE INDEX board_column_project_idx ON board_column (project_id, position);

CREATE TABLE label (
    id         uuid PRIMARY KEY,
    project_id uuid        NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    name       varchar(30) NOT NULL,
    color      varchar(7)  NOT NULL CHECK (color ~ '^#[0-9a-fA-F]{6}$'),
    UNIQUE (project_id, name),
    UNIQUE (id, project_id)
);

CREATE TABLE task (
    id           uuid PRIMARY KEY,
    project_id   uuid           NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    number       int            NOT NULL,
    column_id    uuid           NOT NULL,
    position     numeric(30, 10) NOT NULL,
    title        varchar(200)   NOT NULL,
    description  varchar(20000) NOT NULL DEFAULT '',
    priority     varchar(6)     NOT NULL CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    start_date   date,
    due_date     date,
    completed_at timestamptz,
    created_by   uuid           NOT NULL REFERENCES app_user (id),
    created_at   timestamptz    NOT NULL DEFAULT now(),
    updated_at   timestamptz    NOT NULL DEFAULT now(),
    version      int            NOT NULL DEFAULT 0,
    UNIQUE (project_id, number),
    UNIQUE (id, project_id),
    -- a coluna precisa ser do mesmo projeto; apagar coluna com tarefas é barrado
    FOREIGN KEY (column_id, project_id) REFERENCES board_column (id, project_id),
    CHECK (start_date IS NULL OR due_date IS NULL OR start_date <= due_date)
);
CREATE INDEX task_column_idx ON task (column_id, position);
CREATE INDEX task_project_due_idx ON task (project_id, due_date) WHERE completed_at IS NULL;

-- responsável precisa ser membro do projeto; sair do projeto tira das tarefas
CREATE TABLE task_assignee (
    task_id    uuid NOT NULL,
    project_id uuid NOT NULL,
    user_id    uuid NOT NULL,
    PRIMARY KEY (task_id, user_id),
    FOREIGN KEY (task_id, project_id) REFERENCES task (id, project_id) ON DELETE CASCADE,
    FOREIGN KEY (project_id, user_id) REFERENCES project_member (project_id, user_id) ON DELETE CASCADE
);
CREATE INDEX task_assignee_user_idx ON task_assignee (user_id);

CREATE TABLE task_label (
    task_id    uuid NOT NULL,
    project_id uuid NOT NULL,
    label_id   uuid NOT NULL,
    PRIMARY KEY (task_id, label_id),
    FOREIGN KEY (task_id, project_id) REFERENCES task (id, project_id) ON DELETE CASCADE,
    FOREIGN KEY (label_id, project_id) REFERENCES label (id, project_id) ON DELETE CASCADE
);

-- ===== colaboração =====

CREATE TABLE comment (
    id         uuid PRIMARY KEY,
    task_id    uuid          NOT NULL REFERENCES task (id) ON DELETE CASCADE,
    author_id  uuid          NOT NULL REFERENCES app_user (id),
    body       varchar(5000) NOT NULL,
    created_at timestamptz   NOT NULL DEFAULT now(),
    edited_at  timestamptz
);
CREATE INDEX comment_task_idx ON comment (task_id, created_at);

CREATE TABLE attachment (
    id           uuid PRIMARY KEY,
    task_id      uuid         NOT NULL REFERENCES task (id) ON DELETE CASCADE,
    uploader_id  uuid         NOT NULL REFERENCES app_user (id),
    filename     varchar(200) NOT NULL,
    content_type varchar(100) NOT NULL,
    size_bytes   int          NOT NULL CHECK (size_bytes > 0),
    sha256       char(64)     NOT NULL,
    data         bytea        NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX attachment_task_idx ON attachment (task_id);

-- histórico: sem FK para a tarefa (o registro sobrevive à exclusão dela)
CREATE TABLE task_event (
    id         bigserial PRIMARY KEY,
    project_id uuid        NOT NULL REFERENCES project (id) ON DELETE CASCADE,
    task_id    uuid,
    task_ref   varchar(20) NOT NULL, -- ex.: SITE-42, legível mesmo depois de apagada
    actor_id   uuid        NOT NULL REFERENCES app_user (id),
    type       varchar(20) NOT NULL,
    changes    jsonb       NOT NULL DEFAULT '{}',
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX task_event_task_idx ON task_event (task_id, id);
CREATE INDEX task_event_project_idx ON task_event (project_id, id DESC);

-- livro de eventos: só inserção. Apagar o projeto inteiro (cascata) continua permitido.
CREATE FUNCTION task_event_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' AND NOT EXISTS (SELECT 1 FROM project WHERE id = OLD.project_id) THEN
        RETURN OLD;
    END IF;
    RAISE EXCEPTION 'task_event é somente inserção';
END $$;
CREATE TRIGGER task_event_immutable BEFORE UPDATE OR DELETE ON task_event
    FOR EACH ROW EXECUTE FUNCTION task_event_append_only();

CREATE TABLE notification (
    id         bigserial PRIMARY KEY,
    user_id    uuid         NOT NULL REFERENCES app_user (id),
    type       varchar(20)  NOT NULL,
    project_id uuid REFERENCES project (id) ON DELETE CASCADE,
    task_id    uuid REFERENCES task (id) ON DELETE CASCADE,
    actor_id   uuid REFERENCES app_user (id),
    text       varchar(300) NOT NULL,
    dedup_key  varchar(120) UNIQUE,
    read_at    timestamptz,
    created_at timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX notification_user_idx ON notification (user_id, id DESC);

-- ===== infraestrutura =====

CREATE TABLE login_attempt (
    id           bigserial PRIMARY KEY,
    email        varchar(254) NOT NULL,
    ip           varchar(45)  NOT NULL,
    attempted_at timestamptz  NOT NULL DEFAULT now(),
    success      boolean      NOT NULL
);
CREATE INDEX login_attempt_email_ip_idx ON login_attempt (email, ip, attempted_at);

CREATE TABLE rate_event (
    id  bigserial PRIMARY KEY,
    key varchar(200) NOT NULL,
    at  timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX rate_event_key_idx ON rate_event (key, at);

CREATE TABLE password_reset (
    id         bigserial PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES app_user (id),
    token_hash char(64)    NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX password_reset_user_idx ON password_reset (user_id);

-- Spring Session JDBC (schema oficial para PostgreSQL)
CREATE TABLE spring_session (
    primary_id            char(36) NOT NULL,
    session_id            char(36) NOT NULL,
    creation_time         bigint   NOT NULL,
    last_access_time      bigint   NOT NULL,
    max_inactive_interval int      NOT NULL,
    expiry_time           bigint   NOT NULL,
    principal_name        varchar(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);
CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

CREATE TABLE spring_session_attributes (
    session_primary_id char(36)     NOT NULL,
    attribute_name     varchar(200) NOT NULL,
    attribute_bytes    bytea        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES spring_session (primary_id) ON DELETE CASCADE
);
