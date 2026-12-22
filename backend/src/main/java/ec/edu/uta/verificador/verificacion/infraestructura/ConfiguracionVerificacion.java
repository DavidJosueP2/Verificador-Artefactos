package ec.edu.uta.verificador.verificacion.infraestructura;

import ec.edu.uta.verificador.verificacion.aplicacion.RevisarEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.EvaluadorEntrega;
import ec.edu.uta.verificador.verificacion.aplicacion.RepositorioRevisiones;
import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import javax.sql.DataSource;

@Configuration
@EnableScheduling
class ConfiguracionVerificacion {
    @Bean(initMethod = "migrate")
    Flyway migraciones(DataSource datos) {
        // Boot 2.7 configura opciones de Flyway 8 que ya no existen en Flyway 9.
        return Flyway.configure().dataSource(datos).locations("classpath:db/migration").load();
    }

    @Bean
    RevisarEntrega revisarEntrega(RepositorioRevisiones repositorio, DiscoEvidencias disco, EvaluadorEntrega evaluador) {
        return new RevisarEntrega(repositorio, disco, evaluador);
    }
}
