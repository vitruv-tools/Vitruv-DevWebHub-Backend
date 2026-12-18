package tools.vitruv.framework.remote.vsumcore.config;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Configures the thread pool executor used for change propagation tasks. */
@Configuration
public class PropagationExecutorConfig {

  /**
   * Creates the propagation executor sized by the given properties; when the queue is full, the
   * calling thread runs the task.
   */
  @Bean(name = "propagationExecutor")
  public Executor propagationExecutor(PropagationProperties properties) {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(properties.corePoolSize());
    executor.setMaxPoolSize(properties.maxPoolSize());
    executor.setQueueCapacity(properties.queueCapacity());
    executor.setThreadNamePrefix("propagation-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
    executor.initialize();
    return executor;
  }
}
