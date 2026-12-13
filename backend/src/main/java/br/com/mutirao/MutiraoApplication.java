package br.com.mutirao;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@OpenAPIDefinition(info = @Info(title = "Mutirão API", version = "1.0",
        description = "Gerenciamento de projetos colaborativo. Autenticação por cookie de sessão + header X-XSRF-TOKEN."))
public class MutiraoApplication {

    public static void main(String[] args) {
        SpringApplication.run(MutiraoApplication.class, args);
    }
}
