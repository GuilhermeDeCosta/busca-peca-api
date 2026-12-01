package br.com.buscapeca.buscapecaapi;

import br.com.buscapeca.buscapecaapi.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
@EnableScheduling
public class BuscaPecaApiApplication {

    public static void main(String[] args) {
        // Datas do pedido (criacao, prazo de aceite de 24 h) no horario de Brasilia: o servidor do
        // Railway roda em UTC e o front mostra a data como veio, sem fuso.
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"));
        SpringApplication.run(BuscaPecaApiApplication.class, args);
    }

}
