package uk.recipes;

import java.util.List;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import uk.recipes.auth.HomeHousehold;
import uk.recipes.web.AttemptLimiter;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	/** Keep in step with the Postgres image in compose.dev.yaml. */
	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:18.7"));
	}

	@Bean
	TestHome testHome(JdbcClient jdbc, HomeHousehold home, List<AttemptLimiter> limiters) {
		return new TestHome(jdbc, home, limiters);
	}
}
