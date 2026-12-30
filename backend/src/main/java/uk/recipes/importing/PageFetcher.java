package uk.recipes.importing;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.util.Timeout;

/**
 * Fetches a recipe page for link import, safely. Only http and https, only public addresses (checked
 * before connecting, after every redirect, and by the resolver the connection itself uses, so a name
 * can't switch to a private address in between), at most {@code maxRedirects} redirects, and the
 * whole fetch stops at {@code timeout} or {@code maxBytes}. Cookies aren't kept and nothing is run.
 */
class PageFetcher implements AutoCloseable {

	static final String USER_AGENT = "RecipesApp/1.0 (personal recipe import; reads schema.org recipe data)";

	enum Problem {
		/** Not an http or https address, or a private or local one. */
		NOT_ALLOWED,
		/** The site couldn't be found or reached. */
		UNREACHABLE,
		/** The site answered, but not with the page: refused, missing or broken. */
		REFUSED,
		/** No such page. */
		NOT_FOUND,
		TOO_BIG,
		TOO_SLOW,
		TOO_MANY_REDIRECTS,
		/** An image, PDF or anything else that isn't a web page; or, for a picture, anything but one. */
		NOT_A_PAGE
	}

	static final class FetchException extends Exception {

		private final Problem problem;

		FetchException(Problem problem, String message) {
			super(message);
			this.problem = problem;
		}

		Problem problem() {
			return problem;
		}
	}

	record Page(URI uri, String html) {
	}

	interface Lookup {
		InetAddress[] lookup(String host) throws UnknownHostException;
	}

	/** Thrown inside the client when a name resolves to an address the policy refuses. */
	static final class RefusedAddressException extends UnknownHostException {
		RefusedAddressException(String host) {
			super("Refused address for " + host);
		}
	}

	/** Resolves names and refuses the lot if any address isn't allowed. The connection uses only these. */
	static final class CheckingResolver implements DnsResolver {

		private final AddressPolicy policy;
		private final Lookup lookup;

		CheckingResolver(AddressPolicy policy, Lookup lookup) {
			this.policy = policy;
			this.lookup = lookup;
		}

		@Override
		public InetAddress[] resolve(String host) throws UnknownHostException {
			String bare = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
			InetAddress[] addresses = lookup.lookup(bare);
			if (addresses.length == 0) {
				throw new UnknownHostException(host);
			}
			for (InetAddress address : addresses) {
				if (!policy.allows(address)) {
					throw new RefusedAddressException(host);
				}
			}
			return addresses;
		}

		@Override
		public List<InetSocketAddress> resolve(String host, int port) throws UnknownHostException {
			List<InetSocketAddress> result = new ArrayList<>();
			for (InetAddress address : resolve(host)) {
				result.add(new InetSocketAddress(address, port));
			}
			return result;
		}

		@Override
		public String resolveCanonicalHostname(String host) throws UnknownHostException {
			return host; // never needed for plain requests; don't do a reverse lookup
		}
	}

	private static final Pattern META_CHARSET = Pattern.compile("<meta[^>]+charset\\s*=\\s*[\"']?([\\w-]+)",
			Pattern.CASE_INSENSITIVE);

	private final CheckingResolver resolver;
	private final Duration timeout;
	private final long maxBytes;
	private final int maxRedirects;
	private final CloseableHttpClient client;
	private final ScheduledExecutorService stopwatch = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "link-import-timeout");
		t.setDaemon(true);
		return t;
	});

	PageFetcher(AddressPolicy policy, Lookup lookup, Duration timeout, long maxBytes, int maxRedirects) {
		this.resolver = new CheckingResolver(policy, lookup);
		this.timeout = timeout;
		this.maxBytes = maxBytes;
		this.maxRedirects = maxRedirects;
		Timeout t = Timeout.of(timeout);
		this.client = HttpClients.custom()
			.setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
				.setDnsResolver(resolver)
				.setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(t).setSocketTimeout(t).build())
				.build())
			.disableRedirectHandling()
			.disableAutomaticRetries()
			.disableCookieManagement()
			.disableAuthCaching()
			.setUserAgent(USER_AGENT)
			.build();
	}

	Page fetch(String link) throws FetchException {
		Body body = get(link, false);
		return new Page(body.uri, decode(body.bytes, body.type == null ? null : body.type.getCharset()));
	}

	/**
	 * Fetches a recipe's picture, with the same checks as a page. Only a JPEG, PNG or WebP answer is
	 * taken; the photo processor checks the bytes themselves.
	 */
	byte[] fetchImage(String link) throws FetchException {
		return get(link, true).bytes;
	}

	private record Body(URI uri, ContentType type, byte[] bytes) {
	}

	private Body get(String link, boolean image) throws FetchException {
		long deadline = System.nanoTime() + timeout.toNanos();
		URI uri = check(parse(link));
		for (int hop = 0; hop <= maxRedirects; hop++) {
			long left = deadline - System.nanoTime();
			if (left <= 0) {
				throw new FetchException(Problem.TOO_SLOW, "Took too long");
			}
			HttpGet get = new HttpGet(uri);
			if (image) {
				get.setHeader("Accept", "image/jpeg,image/png,image/webp;q=0.9");
			}
			else {
				get.setHeader("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1");
				get.setHeader("Accept-Language", "en-GB,en;q=0.8");
			}
			get.setConfig(RequestConfig.custom().setResponseTimeout(Timeout.ofNanoseconds(left)).build());
			ScheduledFuture<?> stop = stopwatch.schedule(get::cancel, left, TimeUnit.NANOSECONDS);
			try {
				URI current = uri;
				Result result = client.execute(get, response -> handle(current, response, image, deadline));
				if (result.body != null) {
					return result.body;
				}
				uri = check(result.next);
			}
			catch (FetchException e) {
				throw e;
			}
			catch (RefusedAddressException e) {
				throw new FetchException(Problem.NOT_ALLOWED, e.getMessage());
			}
			catch (UnknownHostException e) {
				throw new FetchException(Problem.UNREACHABLE, e.getMessage());
			}
			catch (IOException e) {
				if (e.getCause() instanceof FetchException fetch) {
					throw fetch;
				}
				if (get.isCancelled() || e instanceof InterruptedIOException || System.nanoTime() >= deadline) {
					throw new FetchException(Problem.TOO_SLOW, "Took too long");
				}
				throw new FetchException(Problem.UNREACHABLE, e.getMessage());
			}
			finally {
				stop.cancel(false);
			}
		}
		throw new FetchException(Problem.TOO_MANY_REDIRECTS, "More than " + maxRedirects + " redirects");
	}

	private record Result(Body body, URI next) {
	}

	private static final List<String> IMAGE_TYPES = List.of("image/jpeg", "image/png", "image/webp");

	private Result handle(URI uri, ClassicHttpResponse response, boolean image, long deadline) throws IOException {
		int status = response.getCode();
		if (status >= 300 && status < 400) {
			Header location = response.getFirstHeader("Location");
			if (location == null) {
				throw wrapped(Problem.REFUSED, "Redirect without a location");
			}
			try {
				return new Result(null, uri.resolve(new URI(location.getValue().strip())));
			}
			catch (URISyntaxException | IllegalArgumentException e) {
				throw wrapped(Problem.NOT_ALLOWED, "Bad redirect");
			}
		}
		if (status == 404 || status == 410) {
			throw wrapped(Problem.NOT_FOUND, "Status " + status);
		}
		if (status < 200 || status >= 300) {
			throw wrapped(Problem.REFUSED, "Status " + status);
		}
		HttpEntity entity = response.getEntity();
		if (entity == null) {
			throw wrapped(Problem.NOT_A_PAGE, "No body");
		}
		ContentType type = entity.getContentType() == null ? null : ContentType.parseLenient(entity.getContentType());
		String mime = type == null ? "" : type.getMimeType().toLowerCase(Locale.ROOT);
		boolean wanted = image ? IMAGE_TYPES.contains(mime)
				: mime.isEmpty() || mime.equals("text/html") || mime.equals("application/xhtml+xml");
		if (!wanted) {
			throw wrapped(Problem.NOT_A_PAGE, "Content type " + mime);
		}
		if (entity.getContentLength() > maxBytes) {
			throw wrapped(Problem.TOO_BIG, "Content length " + entity.getContentLength());
		}
		return new Result(new Body(uri, type, read(entity, deadline)), null);
	}

	private byte[] read(HttpEntity entity, long deadline) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (InputStream in = entity.getContent()) {
			byte[] buffer = new byte[16 * 1024];
			int n;
			while ((n = in.read(buffer)) != -1) {
				if (out.size() + n > maxBytes) {
					throw wrapped(Problem.TOO_BIG, "Over " + maxBytes + " bytes");
				}
				if (System.nanoTime() >= deadline) {
					throw wrapped(Problem.TOO_SLOW, "Took too long");
				}
				out.write(buffer, 0, n);
			}
		}
		return out.toByteArray();
	}

	private static String decode(byte[] body, Charset declared) {
		Charset charset = declared;
		if (charset == null) {
			String head = new String(body, 0, Math.min(body.length, 2048), StandardCharsets.ISO_8859_1);
			Matcher m = META_CHARSET.matcher(head);
			if (m.find()) {
				try {
					charset = Charset.forName(m.group(1));
				}
				catch (IllegalArgumentException e) {
					charset = null;
				}
			}
		}
		return new String(body, charset == null ? StandardCharsets.UTF_8 : charset);
	}

	private static IOException wrapped(Problem problem, String message) {
		return new IOException(message, new FetchException(problem, message));
	}

	private static URI parse(String link) throws FetchException {
		try {
			return new URI(link.strip());
		}
		catch (URISyntaxException e) {
			throw new FetchException(Problem.NOT_ALLOWED, "Not a web address");
		}
	}

	/** http or https, a host, no user name or password, and every address it resolves to allowed. */
	private URI check(URI uri) throws FetchException {
		String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
		if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null || uri.getRawUserInfo() != null) {
			throw new FetchException(Problem.NOT_ALLOWED, "Not an http or https address");
		}
		try {
			resolver.resolve(uri.getHost());
		}
		catch (RefusedAddressException e) {
			throw new FetchException(Problem.NOT_ALLOWED, e.getMessage());
		}
		catch (UnknownHostException e) {
			throw new FetchException(Problem.UNREACHABLE, e.getMessage());
		}
		return uri;
	}

	@Override
	public void close() throws IOException {
		stopwatch.shutdownNow();
		client.close();
	}
}
