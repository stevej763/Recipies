package uk.recipes;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class RecipesApplicationTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void healthIsUpWithTheDatabase() {
		assertThat(mvc.get().uri("/api/health")).hasStatusOk()
				.bodyJson().extractingPath("$.status").isEqualTo("UP");
	}

	@Test
	void migrationsLeaveExactlyOneHousehold() {
		assertThat(jdbc.queryForObject("select count(*) from household", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from pg_tables where tablename in ('app_user', 'household_member')",
				Integer.class)).isZero();
	}
}
