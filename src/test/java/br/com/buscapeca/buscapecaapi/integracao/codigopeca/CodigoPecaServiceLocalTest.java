package br.com.buscapeca.buscapecaapi.integracao.codigopeca;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Base local de codigos: le o referencias.json de verdade, sem Spring. */
class CodigoPecaServiceLocalTest {

    private CodigoPecaServiceLocal base;

    @BeforeEach
    void preparar() {
        base = new CodigoPecaServiceLocal(JsonMapper.builder().build());
    }

    @Test
    @DisplayName("Acha pelo OEM mesmo com pontos, hifens e minusculas")
    void porOem() {
        Optional<ReferenciaPeca> r = base.consultar(TipoCodigo.OEM, "0124.325-163");

        assertThat(r).isPresent();
        assertThat(r.get().marcaPeca()).isEqualTo("Bosch");
        assertThat(r.get().categoria()).isEqualTo("Alternadores");
        assertThat(r.get().aplicacoes()).isNotEmpty();
    }

    @Test
    @DisplayName("Acha pelo EAN e pelo OEM da mesma peca (referencia incompleta)")
    void porEan() {
        Optional<ReferenciaPeca> porEan = base.consultar(TipoCodigo.EAN, "7891234567895");

        assertThat(porEan).isPresent();
        assertThat(porEan.get().categoria()).isNull();
        assertThat(base.consultar(TipoCodigo.OEM, "n-1185")).isPresent();
    }

    @Test
    @DisplayName("Codigo desconhecido: vazio")
    void desconhecido() {
        assertThat(base.consultar(TipoCodigo.OEM, "XYZ999")).isEmpty();
        assertThat(base.consultar(TipoCodigo.SKU, "QUALQUER")).isEmpty();
    }

    @Test
    @DisplayName("OEM 999 simula a base fora do ar")
    void foraDoAr() {
        assertThatThrownBy(() -> base.consultar(TipoCodigo.OEM, "999"))
                .isInstanceOf(CodigoPecaIndisponivelException.class);
    }
}
