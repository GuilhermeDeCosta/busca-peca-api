package br.com.buscapeca.buscapecaapi.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Serve as imagens gravadas pelo ArmazenamentoServiceDisco em /api/uploads/** (BP1-142).
 * A rota e publica (RotasPublicas). Cada arquivo tem nome UUID e nunca muda depois de
 * gravado, entao o navegador pode guardar em cache por bastante tempo.
 */
@Configuration
public class UploadConfig implements WebMvcConfigurer {

    private static final Duration CACHE = Duration.ofDays(30);

    private final Path raiz;

    public UploadConfig(AppProperties props) {
        this.raiz = Path.of(props.uploadDiretorio()).toAbsolutePath().normalize();
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        try {
            Files.createDirectories(raiz);
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel criar o diretorio de upload " + raiz, e);
        }
        // toUri() funciona no Windows e no Linux; a barra no fim marca que e uma pasta
        String local = raiz.toUri().toString();
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(local.endsWith("/") ? local : local + "/")
                .setCacheControl(CacheControl.maxAge(CACHE).cachePublic());
    }
}