package uk.recipes.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import uk.recipes.importing.PageFetcher.FetchException;
import uk.recipes.importing.PageFetcher.Problem;

/**
 * Runs against a small server on 127.0.0.1. The policy here allows that one address and nothing else
 * private, so redirects to other private addresses are refused just as they are for real.
 */
class PageFetcherTests {

	private static final InetAddress TEST_SERVER = InetAddress.getLoopbackAddress();
	private static final AddressPolicy ONLY_TEST_SERVER = a -> a.equals(TEST_SERVER) || AddressPolicy.isPublic(a);
	private static final PageFetcher.Lookup LITERALS_ONLY = host -> {
		if (!host.matches("[0-9.]+|[0-9a-fA-F:]+")) {
			throw new UnknownHostException(host); // no real DNS in tests
		}
		return InetAddress.getAllByName(host);
	};

	private HttpServer server;
	private String base;
	private PageFetcher fetcher;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(TEST_SERVER, 0), 0);
		server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
		server.start();
		base = "http://127.0.0.1:" + server.getAddress().getPort();
		fetcher = new PageFetcher(ONLY_TEST_SERVER, LITERALS_ONLY, Duration.ofSeconds(1), 100_000, 3);
	}

	@AfterEach
	void stop() throws IOException {
		fetcher.close();
		server.stop(0);
	}

	private void page(String path, int status, String type, String body) {
		server.createContext(path, exchange -> send(exchange, status, type, body.getBytes(StandardCharsets.UTF_8)));
	}

	private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
		if (type != null) {
			exchange.getResponseHeaders().set("Content-Type", type);
		}
		exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

	private void redirect(String path, String location) {
		server.createContext(path, exchange -> {
			exchange.getResponseHeaders().set("Location", location);
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
	}

	private Problem problemFetching(String link) {
		try {
			fetcher.fetch(link);
		}
		catch (FetchException e) {
			return e.problem();
		}
		throw new AssertionError("Expected " + link + " to be refused");
	}

	@Test
	void fetchesAPageAndFollowsARedirect() throws FetchException {
		page("/recipe", 200, "text/html; charset=utf-8", "<h1>Crème brûlée</h1>");
		redirect("/short", "/recipe");
		PageFetcher.Page fetched = fetcher.fetch(base + "/short");
		assertThat(fetched.uri().toString()).isEqualTo(base + "/recipe");
		assertThat(fetched.html()).isEqualTo("<h1>Crème brûlée</h1>");
	}

	@Test
	void readsTheCharsetFromThePageWhenTheHeaderHasNone() throws FetchException {
		server.createContext("/latin1", exchange -> send(exchange, 200, "text/html",
				"<meta charset=\"iso-8859-1\"><p>Café</p>".getBytes(StandardCharsets.ISO_8859_1)));
		assertThat(fetcher.fetch(base + "/latin1").html()).contains("Café");
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://127.0.0.2/", "http://10.0.0.1/recipe", "http://169.254.169.254/latest/meta-data/",
			"http://[::1]/", "http://192.168.1.1:8080/", "http://0.0.0.0/", "file:///etc/passwd", "ftp://127.0.0.1/",
			"javascript:alert(1)", "not a link", "http://user:pass@127.0.0.1/", "http:///nohost" })
	void refusesPrivateAddressesAndOtherSchemes(String link) {
		assertThat(problemFetching(link)).isEqualTo(Problem.NOT_ALLOWED);
	}

	@Test
	void refusesTheAppsOwnServerWithTheRealPolicy() throws IOException {
		page("/recipe", 200, "text/html", "<p>hi</p>");
		try (PageFetcher strict = new PageFetcher(AddressPolicy.PUBLIC_ONLY, LITERALS_ONLY, Duration.ofSeconds(1), 1000, 3)) {
			assertThatThrownBy(() -> strict.fetch(base + "/recipe"))
				.isInstanceOfSatisfying(FetchException.class, e -> assertThat(e.problem()).isEqualTo(Problem.NOT_ALLOWED));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://169.254.169.254/latest/meta-data/", "http://10.1.2.3/", "http://[::1]:5432/",
			"file:///etc/passwd", "gopher://127.0.0.1/" })
	void refusesARedirectToAPrivateAddress(String target) {
		redirect("/hop", target);
		assertThat(problemFetching(base + "/hop")).isEqualTo(Problem.NOT_ALLOWED);
	}

	@Test
	void stopsAfterTooManyRedirects() {
		redirect("/loop", "/loop");
		assertThat(problemFetching(base + "/loop")).isEqualTo(Problem.TOO_MANY_REDIRECTS);
	}

	@Test
	void refusesAnOversizedPage() {
		byte[] big = new byte[150_000];
		java.util.Arrays.fill(big, (byte) 'a');
		server.createContext("/big", exchange -> send(exchange, 200, "text/html", big));
		server.createContext("/big-chunked", exchange -> {
			exchange.getResponseHeaders().set("Content-Type", "text/html");
			exchange.sendResponseHeaders(200, 0); // no length given
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(big);
			}
			catch (IOException e) {
				// the fetcher hung up, as it should
			}
		});
		assertThat(problemFetching(base + "/big")).isEqualTo(Problem.TOO_BIG);
		assertThat(problemFetching(base + "/big-chunked")).isEqualTo(Problem.TOO_BIG);
	}

	@Test
	void givesUpOnASlowPageAtTheDeadline() {
		server.createContext("/slow", exchange -> {
			sleep(3000);
			send(exchange, 200, "text/html", "<p>late</p>".getBytes(StandardCharsets.UTF_8));
		});
		server.createContext("/drip", exchange -> {
			exchange.getResponseHeaders().set("Content-Type", "text/html");
			exchange.sendResponseHeaders(200, 0);
			try (OutputStream out = exchange.getResponseBody()) {
				for (int i = 0; i < 30; i++) { // a byte every 100 ms never trips a read timeout
					out.write('a');
					out.flush();
					sleep(100);
				}
			}
			catch (IOException e) {
				// the fetcher hung up, as it should
			}
		});
		for (String path : new String[] { "/slow", "/drip" }) {
			long start = System.nanoTime();
			assertThat(problemFetching(base + path)).as(path).isEqualTo(Problem.TOO_SLOW);
			assertThat(Duration.ofNanos(System.nanoTime() - start)).as(path).isLessThan(Duration.ofMillis(2000));
		}
	}

	@Test
	void refusesThingsThatArentWebPages() {
		page("/photo", 200, "image/jpeg", "jpeg");
		page("/blocked", 403, "text/html", "<p>No robots</p>");
		page("/gone", 404, "text/html", "<p>Not here</p>");
		assertThat(problemFetching(base + "/photo")).isEqualTo(Problem.NOT_A_PAGE);
		assertThat(problemFetching(base + "/blocked")).isEqualTo(Problem.REFUSED);
		assertThat(problemFetching(base + "/gone")).isEqualTo(Problem.NOT_FOUND);
	}

	@Test
	void fetchesAPictureButNothingElseAsOne() throws FetchException {
		page("/dish.webp", 200, "image/webp", "webp bytes");
		redirect("/cdn/dish", "/dish.webp");
		page("/page", 200, "text/html", "<p>Not a picture</p>");
		page("/vector", 200, "image/svg+xml", "<svg/>");
		assertThat(new String(fetcher.fetchImage(base + "/cdn/dish"), StandardCharsets.UTF_8)).isEqualTo("webp bytes");
		for (String path : List.of("/page", "/vector")) {
			try {
				fetcher.fetchImage(base + path);
				throw new AssertionError("Expected " + path + " to be refused");
			}
			catch (FetchException e) {
				assertThat(e.problem()).as(path).isEqualTo(Problem.NOT_A_PAGE);
			}
		}
		try {
			fetcher.fetchImage("http://169.254.169.254/dish.jpg");
			throw new AssertionError("Expected a private address to be refused");
		}
		catch (FetchException e) {
			assertThat(e.problem()).isEqualTo(Problem.NOT_ALLOWED);
		}
	}

	@Test
	void checksTheAddressAgainWhenConnecting() throws UnknownHostException {
		// A name that answers public first and private next must still be refused when it's used.
		AtomicInteger lookups = new AtomicInteger();
		PageFetcher.CheckingResolver resolver = new PageFetcher.CheckingResolver(AddressPolicy.PUBLIC_ONLY,
				host -> new InetAddress[] { InetAddress.getByName(lookups.getAndIncrement() == 0 ? "151.101.0.1" : "127.0.0.1") });
		assertThat(resolver.resolve("rebind.example")).hasSize(1);
		assertThatThrownBy(() -> resolver.resolve("rebind.example", 80))
			.isInstanceOf(PageFetcher.RefusedAddressException.class);
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
