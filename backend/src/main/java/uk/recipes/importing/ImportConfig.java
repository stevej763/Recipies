package uk.recipes.importing;

import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import uk.recipes.web.AttemptLimiter;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class ImportConfig {

	/** The plan's limits: 10 seconds, 5 MB, public addresses only. */
	@Bean(destroyMethod = "close")
	PageFetcher pageFetcher() {
		return new PageFetcher(AddressPolicy.PUBLIC_ONLY, InetAddress::getAllByName, Duration.ofSeconds(10),
				5L * 1024 * 1024, 5);
	}

	/** Reading a photo keeps a processor busy for a second or two. */
	@Bean
	AttemptLimiter photoReads(Clock clock, @Value("${recipes.limits.photo-reads-per-hour:30}") int max) {
		return new AttemptLimiter(max, Duration.ofHours(1), clock);
	}

	@Bean
	AttemptLimiter linkImports(Clock clock, @Value("${recipes.limits.link-imports-per-hour:30}") int max) {
		return new AttemptLimiter(max, Duration.ofHours(1), clock);
	}
}
