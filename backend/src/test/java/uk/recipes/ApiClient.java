package uk.recipes;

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
public final class ApiClient {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	public record Response(int status, String body, HttpResponse<String> raw) {
		public JsonNode json() {
			return JSON.readTree(body);
		}

		public String contentType() {
			return raw.headers().firstValue("Content-Type").orElse("");
		}
	}

	public static final String PASSWORD = "correct horse battery";

	private final String base;
	private final CookieManager cookies = new CookieManager();
	private final HttpClient http;
	public boolean sendCsrf = true;

	public ApiClient(int port) {
		this.base = "http://localhost:" + port;
		this.http = HttpClient.newBuilder().cookieHandler(cookies).build();
	}

	public Response get(String path) {
		return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
	}

	public Response post(String path, String json) {
		return send(withBody(path, "POST", json));
	}

	public Response put(String path, String json) {
		return send(withBody(path, "PUT", json));
	}

	public Response delete(String path) {
		return send(withBody(path, "DELETE", null));
	}

	public Response patch(String path, String json) {
		return send(withBody(path, "PATCH", json));
	}

	/** Sends one file as multipart/form-data, as a browser's FormData does. */
	public Response upload(String path, String field, String filename, String contentType, byte[] file) {
		String boundary = "----recipes" + java.util.UUID.randomUUID();
		byte[] head = ("--" + boundary + "\r\n"
				+ "Content-Disposition: form-data; name=\"" + field + "\"; filename=\"" + filename + "\"\r\n"
				+ "Content-Type: " + contentType + "\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
		byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
		byte[] body = new byte[head.length + file.length + tail.length];
		System.arraycopy(head, 0, body, 0, head.length);
		System.arraycopy(file, 0, body, head.length, file.length);
		System.arraycopy(tail, 0, body, head.length + file.length, tail.length);
		HttpRequest.Builder request = withBody(path, "POST", null)
			.POST(HttpRequest.BodyPublishers.ofByteArray(body))
			.setHeader("Content-Type", "multipart/form-data; boundary=" + boundary);
		return send(request);
	}

	/** A GET whose body is bytes, such as a photo. Extra headers come in name, value pairs. */
	public HttpResponse<byte[]> getBytes(String path, String... headers) {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path)).GET();
		for (int i = 0; i + 1 < headers.length; i += 2) {
			request.header(headers[i], headers[i + 1]);
		}
		try {
			return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
		}
		catch (IOException | InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A new browser signed in to a new account. */
	public static ApiClient newAccount(int port) {
		ApiClient client = new ApiClient(port);
		Response response = client.signUp("cook-" + java.util.UUID.randomUUID() + "@example.com", PASSWORD);
		if (response.status() != 201) {
			throw new IllegalStateException("Sign-up failed: " + response.body());
		}
		return client;
	}

	public Response signUp(String email, String password) {
		return post("/api/auth/signup", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
	}

	public Response signIn(String email, String password) {
		return post("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
	}

	public String cookie(String name) {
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
