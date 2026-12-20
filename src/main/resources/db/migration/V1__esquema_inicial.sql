-- Usuários
CREATE TABLE usuarios (
    id          UUID PRIMARY KEY,
    email       VARCHAR(254) NOT NULL,
    nome        VARCHAR(60)  NOT NULL,
    senha_hash  VARCHAR(255) NOT NULL,
    criado_em   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX usuarios_email_uk ON usuarios (lower(email));

-- Lugares visitados (o id é gerado no celular, para o envio offline ser idempotente)
CREATE TABLE lugares (
    id            UUID PRIMARY KEY,
    usuario_id    UUID          NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    nome          VARCHAR(120)  NOT NULL,
    tipo          VARCHAR(20)   NOT NULL,
    latitude      DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude     DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    endereco      VARCHAR(300),
    cidade        VARCHAR(100),
    nota          SMALLINT      NOT NULL CHECK (nota BETWEEN 1 AND 5),
    comentario    VARCHAR(2000),
    visitado_em   DATE          NOT NULL,
    criado_em     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    atualizado_em TIMESTAMPTZ   NOT NULL
);
CREATE INDEX lugares_usuario_idx ON lugares (usuario_id, visitado_em DESC);

-- Fotos (o arquivo fica no armazenamento; aqui só os metadados)
CREATE TABLE fotos (
    id            UUID PRIMARY KEY,
    lugar_id      UUID        NOT NULL REFERENCES lugares (id) ON DELETE CASCADE,
    tipo_conteudo VARCHAR(20) NOT NULL,
    tamanho       INTEGER     NOT NULL,
    criado_em     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX fotos_lugar_idx ON fotos (lugar_id);

-- Amizades (mútuas): PENDENTE até o destinatário aceitar
CREATE TABLE amizades (
    id              UUID PRIMARY KEY,
    solicitante_id  UUID        NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    destinatario_id UUID        NOT NULL REFERENCES usuarios (id) ON DELETE CASCADE,
    status          VARCHAR(10) NOT NULL CHECK (status IN ('PENDENTE', 'ACEITA')),
    criado_em       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (solicitante_id <> destinatario_id)
);
CREATE UNIQUE INDEX amizades_par_uk ON amizades (LEAST(solicitante_id, destinatario_id), GREATEST(solicitante_id, destinatario_id));
CREATE INDEX amizades_destinatario_idx ON amizades (destinatario_id);

-- Sessões do Spring Session (esquema oficial do spring-session-jdbc 4.2)
CREATE TABLE SPRING_SESSION (
    PRIMARY_ID CHAR(36) NOT NULL,
    SESSION_ID CHAR(36) NOT NULL,
    CREATION_TIME BIGINT NOT NULL,
    LAST_ACCESS_TIME BIGINT NOT NULL,
    MAX_INACTIVE_INTERVAL INT NOT NULL,
    EXPIRY_TIME BIGINT NOT NULL,
    PRINCIPAL_NAME VARCHAR(100),
    CONSTRAINT SPRING_SESSION_PK PRIMARY KEY (PRIMARY_ID)
);
CREATE UNIQUE INDEX SPRING_SESSION_IX1 ON SPRING_SESSION (SESSION_ID);
CREATE INDEX SPRING_SESSION_IX2 ON SPRING_SESSION (EXPIRY_TIME);
CREATE INDEX SPRING_SESSION_IX3 ON SPRING_SESSION (PRINCIPAL_NAME);

CREATE TABLE SPRING_SESSION_ATTRIBUTES (
    SESSION_PRIMARY_ID CHAR(36) NOT NULL,
    ATTRIBUTE_NAME VARCHAR(200) NOT NULL,
    ATTRIBUTE_BYTES BYTEA NOT NULL,
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_PK PRIMARY KEY (SESSION_PRIMARY_ID, ATTRIBUTE_NAME),
    CONSTRAINT SPRING_SESSION_ATTRIBUTES_FK FOREIGN KEY (SESSION_PRIMARY_ID) REFERENCES SPRING_SESSION (PRIMARY_ID) ON DELETE CASCADE
);
