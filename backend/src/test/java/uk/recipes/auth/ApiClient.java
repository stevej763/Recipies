package uk.recipes.auth;

import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** One browser: its own cookie jar, and it sends the CSRF cookie back as a header like the React app. */
final class ApiClient {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	record Response(int status, String body, HttpResponse<String> raw) {
		JsonNode json() {
			return JSON.readTree(body);
		}

		String contentType() {
			return raw.headers().firstValue("Content-Type").orElse("");
		}
	}

	private final String base;
	private final CookieManager cookies = new CookieManager();
	private final HttpClient http;
	boolean sendCsrf = true;

	ApiClient(int port) {
		this.base = "http://localhost:" + port;
		this.http = HttpClient.newBuilder().cookieHandler(cookies).build();
	}

	Response get(String path) {
		return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
	}

	Response post(String path, String json) {
		return send(withBody(path, "POST", json));
	}

	Response put(String path, String json) {
		return send(withBody(path, "PUT", json));
	}

	Response signUp(String email, String password) {
		return post("/api/auth/signup", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
	}

	Response signIn(String email, String password) {
		return post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
	}

	String cookie(String name) {
		return cookies.getCookieStore().getCookies().stream()
			.filter(c -> c.getName().equals(name)).map(HttpCookie::getValue).findFirst().orElse(null);
	}

	private HttpRequest.Builder withBody(String path, String method, String json) {
		if (sendCsrf && cookie("XSRF-TOKEN") == null) {
			get("/api/health"); // any response sets the CSRF cookie, as loading the app does
		}
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
			.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json))
			.header("Content-Type", "application/json");
		if (sendCsrf) {
			request.header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"));
		}
		return request;
	}

	private Response send(HttpRequest.Builder request) {
		try {
			HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
			return new Response(response.statusCode(), response.body(), response);
		}
		catch (IOException | InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}
}
