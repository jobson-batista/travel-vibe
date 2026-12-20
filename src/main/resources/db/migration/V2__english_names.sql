-- Renames the schema from Portuguese to English (project rule: all code in English).
-- V1 is already applied and is never edited; data is preserved.

-- Stored sessions hold a serialized principal class that no longer exists: everyone signs in again.
DELETE FROM SPRING_SESSION;

-- users
ALTER TABLE usuarios RENAME TO users;
ALTER TABLE users RENAME COLUMN nome TO name;
ALTER TABLE users RENAME COLUMN senha_hash TO password_hash;
ALTER TABLE users RENAME COLUMN criado_em TO created_at;
ALTER TABLE users RENAME CONSTRAINT usuarios_pkey TO users_pkey;
ALTER INDEX usuarios_email_uk RENAME TO users_email_uk;

-- places
ALTER TABLE lugares RENAME TO places;
ALTER TABLE places RENAME COLUMN usuario_id TO user_id;
ALTER TABLE places RENAME COLUMN nome TO name;
ALTER TABLE places RENAME COLUMN tipo TO type;
ALTER TABLE places RENAME COLUMN endereco TO address;
ALTER TABLE places RENAME COLUMN cidade TO city;
ALTER TABLE places RENAME COLUMN nota TO rating;
ALTER TABLE places RENAME COLUMN comentario TO comment;
ALTER TABLE places RENAME COLUMN visitado_em TO visited_on;
ALTER TABLE places RENAME COLUMN criado_em TO created_at;
ALTER TABLE places RENAME COLUMN atualizado_em TO updated_at;
ALTER TABLE places RENAME CONSTRAINT lugares_pkey TO places_pkey;
ALTER TABLE places RENAME CONSTRAINT lugares_usuario_id_fkey TO places_user_id_fkey;
ALTER TABLE places RENAME CONSTRAINT lugares_latitude_check TO places_latitude_check;
ALTER TABLE places RENAME CONSTRAINT lugares_longitude_check TO places_longitude_check;
ALTER TABLE places RENAME CONSTRAINT lugares_nota_check TO places_rating_check;
ALTER INDEX lugares_usuario_idx RENAME TO places_user_idx;
UPDATE places SET type = CASE type
    WHEN 'RESTAURANTE' THEN 'RESTAURANT'
    WHEN 'MUSEU' THEN 'MUSEUM'
    WHEN 'PRAIA' THEN 'BEACH'
    WHEN 'PARQUE' THEN 'PARK'
    WHEN 'ATRACAO' THEN 'ATTRACTION'
    WHEN 'COMPRAS' THEN 'SHOPPING'
    WHEN 'OUTRO' THEN 'OTHER'
    ELSE type END;

-- photos
ALTER TABLE fotos RENAME TO photos;
ALTER TABLE photos RENAME COLUMN lugar_id TO place_id;
ALTER TABLE photos RENAME COLUMN tipo_conteudo TO content_type;
ALTER TABLE photos RENAME COLUMN tamanho TO size_bytes;
ALTER TABLE photos RENAME COLUMN criado_em TO created_at;
ALTER TABLE photos RENAME CONSTRAINT fotos_pkey TO photos_pkey;
ALTER TABLE photos RENAME CONSTRAINT fotos_lugar_id_fkey TO photos_place_id_fkey;
ALTER INDEX fotos_lugar_idx RENAME TO photos_place_idx;

-- friendships
ALTER TABLE amizades RENAME TO friendships;
ALTER TABLE friendships RENAME COLUMN solicitante_id TO requester_id;
ALTER TABLE friendships RENAME COLUMN destinatario_id TO addressee_id;
ALTER TABLE friendships RENAME COLUMN criado_em TO created_at;
ALTER TABLE friendships RENAME CONSTRAINT amizades_pkey TO friendships_pkey;
ALTER TABLE friendships RENAME CONSTRAINT amizades_solicitante_id_fkey TO friendships_requester_id_fkey;
ALTER TABLE friendships RENAME CONSTRAINT amizades_destinatario_id_fkey TO friendships_addressee_id_fkey;
ALTER TABLE friendships RENAME CONSTRAINT amizades_check TO friendships_not_self_check;
ALTER INDEX amizades_par_uk RENAME TO friendships_pair_uk;
ALTER INDEX amizades_destinatario_idx RENAME TO friendships_addressee_idx;
ALTER TABLE friendships DROP CONSTRAINT amizades_status_check;
UPDATE friendships SET status = CASE status WHEN 'PENDENTE' THEN 'PENDING' WHEN 'ACEITA' THEN 'ACCEPTED' ELSE status END;
ALTER TABLE friendships ADD CONSTRAINT friendships_status_check CHECK (status IN ('PENDING', 'ACCEPTED'));
