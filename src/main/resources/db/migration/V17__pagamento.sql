-- V17: pagamento online do pedido pelo Mercado Pago (ADR-016, revisa o ADR-008)
-- Um pagamento por pedido (DER: PEDIDO 0..1 PAGAMENTO). O comprador paga depois que a loja
-- aceita; sem pagamento na plataforma, o pedido segue como antes (combinado com a loja).
-- Nenhum dado de cartao passa pela API: o comprador paga na pagina do Mercado Pago.

CREATE TABLE pagamento (
    id_pagamento          BIGINT        NOT NULL AUTO_INCREMENT,
    id_pedido             BIGINT        NOT NULL,
    provedor              VARCHAR(20)   NOT NULL,
    metodo                VARCHAR(30),
    valor                 DECIMAL(10,2) NOT NULL,
    status_pagamento      VARCHAR(20)   NOT NULL DEFAULT 'PENDENTE',
    id_transacao_externa  VARCHAR(64),
    url_checkout          VARCHAR(500),
    data_pagamento        DATETIME,
    criado_em             DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    atualizado_em         DATETIME      NULL ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT pk_pagamento PRIMARY KEY (id_pagamento),
    CONSTRAINT uk_pagamento_pedido UNIQUE (id_pedido),
    CONSTRAINT uk_pagamento_transacao UNIQUE (id_transacao_externa),
    CONSTRAINT fk_pagamento_pedido FOREIGN KEY (id_pedido) REFERENCES pedido (id_pedido),
    CONSTRAINT ck_pagamento_valor CHECK (valor > 0),
    CONSTRAINT ck_pagamento_provedor CHECK (provedor IN ('MERCADO_PAGO', 'SIMULADO')),
    CONSTRAINT ck_pagamento_metodo CHECK (metodo IS NULL OR metodo IN ('PIX', 'CARTAO_CREDITO',
        'CARTAO_DEBITO', 'BOLETO', 'SALDO_MERCADO_PAGO', 'OUTRO')),
    CONSTRAINT ck_pagamento_status CHECK (status_pagamento IN ('PENDENTE', 'EM_ANALISE', 'APROVADO',
        'RECUSADO', 'CANCELADO', 'ESTORNADO'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
