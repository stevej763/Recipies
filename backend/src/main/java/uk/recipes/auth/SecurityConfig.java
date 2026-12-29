package uk.recipes.auth;

import java.time.Clock;
import java.time.Duration;

import uk.recipes.web.AttemptLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;

import jakarta.servlet.http.HttpServletResponse;

@Configuration(proxyBeanMethods = false)
class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokens,
			SecurityContextRepository contexts) throws Exception {
		http
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/api/auth/signup", "/api/auth/login", "/api/health/**", "/api/openapi.json")
					.permitAll()
				.requestMatchers("/api/**").authenticated()
				// Everything else is the React app's own files and routes; it asks /api/me who is signed in.
				.anyRequest().permitAll())
			.csrf(csrf -> csrf
				.csrfTokenRepository(csrfTokens)
				.csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
			.securityContext(context -> context.securityContextRepository(contexts))
			.formLogin(form -> form.disable())
			.httpBasic(basic -> basic.disable())
			.requestCache(cache -> cache.disable())
			.logout(logout -> logout
				.logoutUrl("/api/auth/logout")
				.logoutSuccessHandler((request, response, auth) -> response.setStatus(HttpStatus.NO_CONTENT.value())))
			.exceptionHandling(errors -> errors
				.authenticationEntryPoint((request, response, e) ->
					problem(response, HttpStatus.UNAUTHORIZED, "Sign in to carry on."))
				.accessDeniedHandler((request, response, e) ->
					problem(response, HttpStatus.FORBIDDEN, "This request was refused. Reload the page and try again.")));
		return http.build();
	}

	/** The app reads this cookie and sends it back as the X-XSRF-TOKEN header. */
	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax").path("/"));
		return repository;
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

	@Bean
	AuthenticationManager authenticationManager(AppUserDetailsService users, PasswordEncoder passwordEncoder) {
		DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
		provider.setPasswordEncoder(passwordEncoder);
		return new ProviderManager(provider);
	}

	@Bean
	Clock clock() {
		return Clock.systemUTC();
	}

	/** Failed sign-ins for one email address. */
	@Bean
	AttemptLimiter signInByEmail(Clock clock, @Value("${recipes.limits.sign-in-per-email:5}") int max) {
		return new AttemptLimiter(max, Duration.ofMinutes(15), clock);
	}

	/** Failed sign-ins, sign-ups and password changes from one network address. */
	@Bean
	AttemptLimiter attemptsByAddress(Clock clock, @Value("${recipes.limits.per-address:30}") int max) {
		return new AttemptLimiter(max, Duration.ofMinutes(15), clock);
	}

	private static void problem(HttpServletResponse response, HttpStatus status, String detail)
			throws java.io.IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase()
				+ "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\"}");
	}
}
