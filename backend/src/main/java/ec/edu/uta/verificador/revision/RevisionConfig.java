package ec.edu.uta.verificador.revision;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
class RevisionConfig {

    @Bean("ejecutorRevisiones")
    ThreadPoolTaskExecutor ejecutorRevisiones() {
        ThreadPoolTaskExecutor ejecutor = new ThreadPoolTaskExecutor();
        ejecutor.setCorePoolSize(1);
        ejecutor.setMaxPoolSize(1);
        ejecutor.setQueueCapacity(8);
        ejecutor.setThreadNamePrefix("revision-war-");
        ejecutor.setWaitForTasksToCompleteOnShutdown(true);
        ejecutor.setAwaitTerminationSeconds(15);
        return ejecutor;
    }
}
