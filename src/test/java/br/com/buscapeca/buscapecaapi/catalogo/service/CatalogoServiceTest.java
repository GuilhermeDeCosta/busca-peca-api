package br.com.buscapeca.buscapecaapi.catalogo.service;

import br.com.buscapeca.buscapecaapi.catalogo.entity.Veiculo;
import br.com.buscapeca.buscapecaapi.catalogo.repository.CategoriaRepository;
import br.com.buscapeca.buscapecaapi.catalogo.repository.TagRepository;
import br.com.buscapeca.buscapecaapi.catalogo.repository.VeiculoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Veiculo da compatibilidade: reaproveita a grafia do catalogo e cria o que ainda nao existe. Sem banco. */
@ExtendWith(MockitoExtension.class)
class CatalogoServiceTest {

    @Mock
    private CategoriaRepository categoriaRepository;

    @Mock
    private VeiculoRepository veiculoRepository;

    @Mock
    private TagRepository tagRepository;

    private CatalogoService service;

    @BeforeEach
    void preparar() {
        service = new CatalogoService(categoriaRepository, veiculoRepository, tagRepository);
    }

    @Test
    @DisplayName("Veiculo que ja existe: devolve o id, sem gravar")
    void jaExiste() {
        Veiculo onix = veiculo(5L, "Chevrolet", "Onix", 2020, "1.0 Turbo");
        when(veiculoRepository.findFirstByMarcaIgnoreCaseAndModeloIgnoreCase("chevrolet", "onix"))
                .thenReturn(Optional.of(onix));
        when(veiculoRepository.buscar("Chevrolet", "Onix", (short) 2020, "1.0 Turbo")).thenReturn(Optional.of(onix));

        assertThat(service.obterOuCriarVeiculo(" chevrolet ", "onix", (short) 2020, "1.0 Turbo")).isEqualTo(5L);
        verify(veiculoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Modelo do catalogo com ano novo: cria com a grafia do catalogo")
    void anoNovo() {
        when(veiculoRepository.findFirstByMarcaIgnoreCaseAndModeloIgnoreCase("chevrolet", "onix"))
                .thenReturn(Optional.of(veiculo(5L, "Chevrolet", "Onix", 2020, null)));
        when(veiculoRepository.buscar("Chevrolet", "Onix", (short) 2024, null)).thenReturn(Optional.empty());
        ArgumentCaptor<Veiculo> gravado = gravar(40L);

        assertThat(service.obterOuCriarVeiculo("chevrolet", "onix", (short) 2024, " ")).isEqualTo(40L);
        assertThat(gravado.getValue().getMarca()).isEqualTo("Chevrolet");
        assertThat(gravado.getValue().getModelo()).isEqualTo("Onix");
        assertThat(gravado.getValue().getVersao()).isNull();
    }

    @Test
    @DisplayName("Modelo fora do catalogo, de marca conhecida: entra no catalogo com a grafia da marca")
    void modeloNovo() {
        when(veiculoRepository.findFirstByMarcaIgnoreCaseAndModeloIgnoreCase("CHEVROLET", "Corsa"))
                .thenReturn(Optional.empty());
        when(veiculoRepository.findFirstByMarcaIgnoreCase("CHEVROLET"))
                .thenReturn(Optional.of(veiculo(5L, "Chevrolet", "Onix", 2020, null)));
        when(veiculoRepository.buscar("Chevrolet", "Corsa", (short) 2005, "1.0 / 1.4")).thenReturn(Optional.empty());
        ArgumentCaptor<Veiculo> gravado = gravar(41L);

        assertThat(service.obterOuCriarVeiculo("CHEVROLET", "Corsa", (short) 2005, "1.0 / 1.4")).isEqualTo(41L);
        assertThat(gravado.getValue().getMarca()).isEqualTo("Chevrolet");
        assertThat(gravado.getValue().getModelo()).isEqualTo("Corsa");
        assertThat(gravado.getValue().getAno()).isEqualTo((short) 2005);
    }

    @Test
    @DisplayName("Marca fora do catalogo: entra como veio")
    void marcaNova() {
        when(veiculoRepository.findFirstByMarcaIgnoreCaseAndModeloIgnoreCase("Jeep", "Renegade"))
                .thenReturn(Optional.empty());
        when(veiculoRepository.findFirstByMarcaIgnoreCase("Jeep")).thenReturn(Optional.empty());
        when(veiculoRepository.buscar("Jeep", "Renegade", (short) 2018, null)).thenReturn(Optional.empty());
        ArgumentCaptor<Veiculo> gravado = gravar(42L);

        assertThat(service.obterOuCriarVeiculo("Jeep", "Renegade", (short) 2018, null)).isEqualTo(42L);
        assertThat(gravado.getValue().getMarca()).isEqualTo("Jeep");
        assertThat(gravado.getValue().getModelo()).isEqualTo("Renegade");
    }

    /** Simula o save do JPA: devolve o mesmo veiculo com o id preenchido. */
    private ArgumentCaptor<Veiculo> gravar(Long id) {
        ArgumentCaptor<Veiculo> captor = ArgumentCaptor.forClass(Veiculo.class);
        when(veiculoRepository.save(captor.capture())).thenAnswer(chamada -> {
            Veiculo v = chamada.getArgument(0);
            ReflectionTestUtils.setField(v, "id", id);
            return v;
        });
        return captor;
    }

    private static Veiculo veiculo(Long id, String marca, String modelo, int ano, String versao) {
        Veiculo v = new Veiculo(marca, modelo, (short) ano, versao);
        ReflectionTestUtils.setField(v, "id", id);
        return v;
    }
}
