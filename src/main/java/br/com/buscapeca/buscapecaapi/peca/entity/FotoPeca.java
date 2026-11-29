package br.com.buscapeca.buscapecaapi.peca.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Foto do anuncio (BP1-142). O arquivo fica fora do banco, em app.upload-diretorio;
 * aqui fica so a URL (ADR-010). Guarda so o id da peca, como os outros registros do modulo.
 *
 * A coluna gerada id_peca_principal (V16) nao e mapeada: ela so existe para o
 * uk_foto_peca_principal garantir uma foto principal por peca.
 */
@Entity
@Table(name = "foto_peca")
@Getter
@NoArgsConstructor
public class FotoPeca {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_foto")
    private Long id;

    @Column(name = "id_peca", nullable = false, updatable = false)
    private Long idPeca;

    @Column(name = "url_imagem", nullable = false, length = 500, updatable = false)
    private String urlImagem;

    /** Posicao na galeria, a partir de 1. TINYINT no banco (V4). */
    @Setter
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "ordem", nullable = false)
    private Integer ordem;

    /** Foto de capa: a busca e a vitrine mostram esta. */
    @Setter
    @Column(name = "principal", nullable = false)
    private boolean principal;

    public FotoPeca(Long idPeca, String urlImagem, Integer ordem, boolean principal) {
        this.idPeca = idPeca;
        this.urlImagem = urlImagem;
        this.ordem = ordem;
        this.principal = principal;
    }
}