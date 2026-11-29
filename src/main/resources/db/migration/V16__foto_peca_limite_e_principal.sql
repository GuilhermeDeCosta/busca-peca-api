-- V16: fotos das pecas, uma so principal por anuncio (BP1-142)
-- O arquivo fica fora do banco, em app.upload-diretorio; foto_peca guarda so a URL.
-- Sem upload, o anuncio aparece sem imagem. Ou o upload fecha ate domingo (29/11),
-- ou o MVP sai com uma imagem padrao.

-- ordem comeca em 1. O limite de 5 fotos fica na API: ao reordenar, ela move as fotos
-- para posicoes provisorias (ordem + 100) antes das finais, por causa do uk_foto_peca_ordem
ALTER TABLE foto_peca
    ADD CONSTRAINT ck_foto_peca_ordem CHECK (ordem >= 1);

-- So uma foto principal por peca. O MySQL nao tem indice unico parcial, entao a coluna
-- gerada vale id_peca quando a foto e principal e NULL nas outras (o UNIQUE aceita varios NULL)
ALTER TABLE foto_peca
    ADD COLUMN id_peca_principal BIGINT AS (IF(principal, id_peca, NULL)) VIRTUAL;

ALTER TABLE foto_peca
    ADD CONSTRAINT uk_foto_peca_principal UNIQUE (id_peca_principal);