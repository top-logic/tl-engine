/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.function.Function;

import com.top_logic.ai.core.message.AttachmentNames;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ContentPartReplacer;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.pdf.PdfPages;
import com.top_logic.ai.core.tools.perception.Modality;
import com.top_logic.ai.core.tools.perception.ModelPerception;
import com.top_logic.ai.core.tools.perception.PerceptionSupport;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.credential.RequestAuthentication;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

/**
 * Base class for streaming LLM providers that share a common HTTP lifecycle.
 *
 * <p>Implements the template method pattern: {@link #stream} is final and owns the full
 * HTTP request/response/streaming lifecycle. Subclasses provide endpoint-specific details
 * via abstract methods and hooks.</p>
 */
public abstract class AbstractStreamingProvider implements LLMProvider {

	/** Authentication of the requests to the provider API. */
	private final CredentialProvider _credentials;

	/**
	 * The client TLS of the connections, <code>null</code> for the default TLS settings of the JVM
	 * or a client given by the subclass.
	 */
	private final ClientTLS _tls;

	/** The base URL of the provider API (without trailing slash). */
	protected final String _baseUrl;

	/** The HTTP client used for provider requests. */
	protected final HttpClient _httpClient;

	/** The timeout for individual HTTP requests. */
	private final Duration _requestTimeout;

	/** Custom headers applied after all other headers, allowing overrides. */
	private final Map<String, String> _customHeaders;

	/**
	 * How a PDF in a request reaches the model.
	 *
	 * @see LLMProviderConfig#pdfInput()
	 */
	private PdfInput _pdfInput = PdfInput.FILE;

	/** The most pages of one PDF that are converted, see {@link PdfInput#CONVERT}. */
	private int _pdfMaxPages = PdfPages.Options.DEFAULT_MAX_PAGES;

	/** The name of the configured provider, see {@link #withName(String)}. */
	private String _name;

	/** The converter of PDFs, see {@link #convertingWith(PdfPages)}. */
	private PdfPages _pdfPages = new PdfPages();

	/**
	 * Creates a new {@link AbstractStreamingProvider} with default timeout (10 minutes) and no
	 * custom headers.
	 *
	 * @param credentials
	 *        Authentication of the requests to the provider API.
	 * @param baseUrl
	 *        The base URL. A trailing slash is stripped.
	 * @param httpClient
	 *        The HTTP client to use.
	 */
	protected AbstractStreamingProvider(CredentialProvider credentials, String baseUrl, HttpClient httpClient) {
		this(credentials, baseUrl, httpClient, Duration.ofMinutes(10), Map.of());
	}

	/**
	 * Creates a new {@link AbstractStreamingProvider}.
	 *
	 * @param credentials
	 *        Authentication of the requests to the provider API.
	 * @param baseUrl
	 *        The base URL. A trailing slash is stripped.
	 * @param httpClient
	 *        The HTTP client to use.
	 * @param requestTimeout
	 *        The timeout for individual HTTP requests.
	 * @param customHeaders
	 *        Additional headers applied after provider-specific headers, allowing overrides.
	 */
	protected AbstractStreamingProvider(CredentialProvider credentials, String baseUrl, HttpClient httpClient,
			Duration requestTimeout, Map<String, String> customHeaders) {
		this(credentials, null, baseUrl, httpClient, requestTimeout, customHeaders);
	}

	/**
	 * Creates a new {@link AbstractStreamingProvider} with a {@link #defaultHttpClient(ClientTLS, int)
	 * default client}.
	 *
	 * @param credentials
	 *        Authentication of the requests to the provider API.
	 * @param tls
	 *        The client TLS of the connections, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @param baseUrl
	 *        The base URL. A trailing slash is stripped.
	 * @param connectTimeoutSeconds
	 *        The connect timeout in seconds.
	 * @param requestTimeout
	 *        The timeout for individual HTTP requests.
	 * @param customHeaders
	 *        Additional headers applied after provider-specific headers, allowing overrides.
	 */
	protected AbstractStreamingProvider(CredentialProvider credentials, ClientTLS tls, String baseUrl,
			int connectTimeoutSeconds, Duration requestTimeout, Map<String, String> customHeaders) {
		this(credentials, tls, baseUrl, defaultHttpClient(tls, connectTimeoutSeconds), requestTimeout, customHeaders);
	}

	private AbstractStreamingProvider(CredentialProvider credentials, ClientTLS tls, String baseUrl,
			HttpClient httpClient, Duration requestTimeout, Map<String, String> customHeaders) {
		_credentials = Objects.requireNonNull(credentials, "Credentials must not be null.");
		_tls = tls;
		_baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
		_httpClient = Objects.requireNonNull(httpClient, "HTTP client must not be null.");
		_requestTimeout = Objects.requireNonNull(requestTimeout, "Request timeout must not be null.");
		_customHeaders = Map.copyOf(Objects.requireNonNull(customHeaders, "Custom headers must not be null."));
	}

	@Override
	public final void stream(ProviderRequest originalRequest, StreamHandler handler) throws ProviderException {
		Objects.requireNonNull(originalRequest, "Request must not be null.");
		Objects.requireNonNull(handler, "Handler must not be null.");

		FailedCallLog log = new FailedCallLog(_name != null ? _name : getClass().getSimpleName(),
			originalRequest.model(), handler);
		try {
			call(originalRequest, log);
		} catch (ProviderException e) {
			log.failed(e);
			throw e;
		}
	}

	private void call(ProviderRequest originalRequest, FailedCallLog handler) throws ProviderException {
		ProviderRequest request = sentRequest(originalRequest);
		String body = buildRequestJson(request);
		validateRequest(body);

		String path = endpointPath(request);
		URI uri = URI.create(_baseUrl + path);
		Duration timeout = request.timeout() != null ? request.timeout() : _requestTimeout;

		String dumpLabel = getClass().getSimpleName() + " " + request.model() + " @" + uri.getHost();
		boolean dumpStream = StreamDump.enabled(dumpLabel);
		long startNanos = System.nanoTime();

		HttpResponse<InputStream> response = send(newHttpRequest(uri, body, timeout), handler);
		if (response.statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED) {
			// Cached credentials (an access token) may have expired or been revoked before their
			// announced end. Nothing has been streamed yet, so the request is repeated once with
			// fresh credentials. A second rejection is reported as authentication failure.
			drainResponseBody(response);
			_credentials.invalidate();
			response = send(newHttpRequest(uri, body, timeout), handler);
			if (response.statusCode() == HttpURLConnection.HTTP_UNAUTHORIZED) {
				_credentials.invalidate();
			}
		}

		handler.setRequestId(requestId(response.headers()));

		if (dumpStream) {
			Logger.info("[stream-dump " + dumpLabel + "] response status=" + response.statusCode()
				+ ", headers received +" + (System.nanoTime() - startNanos) / 1_000_000L + "ms",
				AbstractStreamingProvider.class);
		}

		if (response.statusCode() != 200) {
			if (Logger.isDebugEnabled(AbstractStreamingProvider.class)) {
				Logger.debug("LLM provider request failed: " + response.statusCode() + " "
					+ _baseUrl + path + "; request body: " + body, AbstractStreamingProvider.class);
			}
			handleErrorResponse(response);
		}

		try (InputStream responseBody = response.body()) {
			InputStream parseInput =
				dumpStream ? StreamDump.wrap(responseBody, dumpLabel, startNanos) : responseBody;
			// Abort a cancelled run promptly: closing the response stream from the cancelling
			// thread unblocks the socket read in processStream, which surfaces as an IOException
			// below. Without this, a run cancelled mid-turn keeps reading until the model has
			// streamed its entire response. The read is on this thread; the close is on whoever
			// calls cancel(). If the token is already cancelled, onCancel closes immediately.
			CancellationToken cancellation = handler.cancellation();
			try (CancellationToken.Registration ignored = cancellation.onCancel(() -> closeQuietly(responseBody))) {
				processStream(parseInput, handler);
			}
			if (cancellation.isCancelled()) {
				throw new ProviderException(ProviderException.Kind.UNKNOWN, 0, "Stream cancelled.");
			}
		} catch (ProviderException e) {
			throw e;
		} catch (IOException e) {
			if (handler.cancellation().isCancelled()) {
				throw new ProviderException(ProviderException.Kind.UNKNOWN, 0, "Stream cancelled.", e);
			}
			throw new ProviderException(ProviderException.Kind.UNKNOWN, 0,
				"Stream read error: " + e.getMessage(), e);
		}
	}

	/**
	 * The request as it is sent: attachments with their file name and identifier, PDFs in the form of the
	 * {@link #pdfInput() PDF input} of this provider, files the model cannot read as text about them.
	 *
	 * <p>
	 * Every PDF and every image with a known file name or the identifier of a stored file is preceded by a
	 * {@link AttachmentNames#line(String, String) line} naming it. A {@link FileContent} is replaced by
	 * its {@link FileContent#text() description}. With {@link PdfInput#CONVERT}, every PDF of
	 * a user message and of a tool result is replaced by the {@link PdfPages pages} it has, each as
	 * text and image; for a model the model catalog knows to read no images, as text only. The
	 * conversation of the caller is not changed.
	 * </p>
	 *
	 * <p>
	 * What takes the place of an attachment depends on the attachment and the settings of this provider
	 * only, so an attachment is sent in the same form in every round of a conversation.
	 * </p>
	 */
	private ProviderRequest sentRequest(ProviderRequest request) {
		// Images first: those of converted PDF pages are no attachments of their own.
		List<Message> messages = ContentPartReplacer.replace(request.messages(), ImageContent.class,
			image -> withNameLine(image.name(), image.fileId(), List.of(image)));
		Function<PdfContent, List<? extends ContentPart>> pdfForm = pdfForm(request.model());
		messages = ContentPartReplacer.replace(messages, PdfContent.class,
			pdf -> withNameLine(pdf.name(), pdf.fileId(), pdfForm.apply(pdf)));
		messages = ContentPartReplacer.replace(messages, FileContent.class,
			file -> List.of(new TextContent(file.text())));
		return messages == request.messages() ? request : request.withMessages(messages);
	}

	/**
	 * The parts a PDF is sent as to the given model.
	 */
	private Function<PdfContent, List<? extends ContentPart>> pdfForm(String model) {
		if (pdfInput() != PdfInput.CONVERT) {
			return List::of;
		}
		PdfPages pdfPages = _pdfPages;
		PdfPages.Options options = new PdfPages.Options(_pdfMaxPages, PdfPages.Options.DEFAULT_TEXT_DPI,
			PdfPages.Options.DEFAULT_SCAN_DPI, PdfPages.Options.DEFAULT_SCAN_TEXT_THRESHOLD,
			PdfPages.Options.DEFAULT_MAX_IMAGE_EDGE, readsImages(model));
		return pdf -> pdfPages.convert(pdf, options);
	}

	/**
	 * The parts an attachment is sent as, preceded by the line with its file name and the identifier of
	 * the stored file if one of them is known.
	 */
	private static List<? extends ContentPart> withNameLine(String name, String fileId,
			List<? extends ContentPart> parts) {
		String line = AttachmentNames.line(name, fileId);
		if (line == null) {
			return parts;
		}
		List<ContentPart> result = new ArrayList<>(parts.size() + 1);
		result.add(new TextContent(line));
		result.addAll(parts);
		return result;
	}

	/**
	 * Whether the given model of this provider may read images: unless the model catalog says it reads
	 * none.
	 */
	private boolean readsImages(String model) {
		ModelPerception perception = ModelPerception.forModel(ModelRef.of(_name, model));
		return perception == null || perception.support(Modality.IMAGE) != PerceptionSupport.UNSUPPORTED;
	}

	/**
	 * How a PDF in a request reaches the model of this provider.
	 *
	 * @return The way {@link #withPdfInput(PdfInput, int) set}, {@link PdfInput#FILE} for a
	 *         provider that is not set up from a configuration.
	 */
	public final PdfInput pdfInput() {
		return _pdfInput;
	}

	/**
	 * Sets how a PDF in a request reaches the model.
	 *
	 * <p>
	 * Called before the provider is used.
	 * </p>
	 *
	 * @param pdfInput
	 *        The way; must not be <code>null</code>.
	 * @param maxPages
	 *        The most pages of one PDF that are converted with {@link PdfInput#CONVERT}.
	 * @return This provider.
	 *
	 * @see LLMProviderConfig#pdfInput()
	 * @see LLMProviderConfig.Config#getPdfMaxPages()
	 */
	public AbstractStreamingProvider withPdfInput(PdfInput pdfInput, int maxPages) {
		if (maxPages < 1) {
			throw new IllegalArgumentException("The most pages of a PDF must be positive: " + maxPages);
		}
		_pdfInput = Objects.requireNonNull(pdfInput, "PDF input must not be null.");
		_pdfMaxPages = maxPages;
		return this;
	}

	/**
	 * Tells this provider the name it is configured with, under which the {@link LLMProviderService}
	 * knows the metadata of its models.
	 *
	 * <p>
	 * Called before the provider is used.
	 * </p>
	 *
	 * @param name
	 *        The {@link LLMProviderConfig.Config#getName() name}, <code>null</code> for a provider that
	 *        is not set up from a configuration.
	 * @return This provider.
	 */
	public AbstractStreamingProvider withName(String name) {
		_name = name;
		return this;
	}

	/**
	 * Lets this provider convert PDFs with the given converter.
	 *
	 * <p>
	 * A provider is created per run, while its conversions are needed again in every turn and every
	 * following run on the same conversation. The given converter outlives the provider and keeps
	 * them; without it, the provider converts with a converter of its own. Called before the provider
	 * is used.
	 * </p>
	 *
	 * @param pdfPages
	 *        The converter shared by the providers of its owner.
	 * @return This provider.
	 */
	public AbstractStreamingProvider convertingWith(PdfPages pdfPages) {
		_pdfPages = Objects.requireNonNull(pdfPages, "PDF converter must not be null.");
		return this;
	}

	/**
	 * Creates the HTTP request of a stream, authenticated with the current credentials.
	 */
	private HttpRequest newHttpRequest(URI uri, String body, Duration timeout) throws ProviderException {
		HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
			.uri(uri)
			.header("Content-Type", "application/json")
			.header("Accept", acceptHeader())
			.POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
			.timeout(timeout);

		addAuthHeaders(requestBuilder);
		addExtraHeaders(requestBuilder);
		addCustomHeaders(requestBuilder);

		return requestBuilder.build();
	}

	/**
	 * Sends the given request and waits for the response headers.
	 */
	private HttpResponse<InputStream> send(HttpRequest httpRequest, StreamHandler handler) throws ProviderException {
		try {
			// Stopping the run ends the wait for the response headers, which a model can keep open
			// for a long time; the stream itself is ended by closing it, in stream().
			return handler.cancellation()
				.whileBlocked(() -> _httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream()));
		} catch (CancellationException e) {
			throw new ProviderException(ProviderException.Kind.UNKNOWN, 0, "Stream cancelled.", e);
		} catch (IOException e) {
			throw new ProviderException(ProviderException.Kind.UNKNOWN, 0,
				"Connection failed: " + e.getMessage(), e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new ProviderException(ProviderException.Kind.UNKNOWN, 0, "Interrupted", e);
		}
	}

	/** Closes a stream, swallowing any {@link IOException} (used from the cancellation listener). */
	private static void closeQuietly(InputStream stream) {
		try {
			stream.close();
		} catch (IOException ex) {
			// Best effort: the point of the close is to unblock the reader, which will now
			// observe the closed stream regardless of this exception.
		}
	}

	/**
	 * Whether the credentials and the client TLS material of this provider are available now.
	 *
	 * @see CredentialProvider#isAvailable()
	 * @see ClientTLS#isAvailable()
	 */
	@Override
	public boolean isAvailable() {
		return _credentials.isAvailable() && (_tls == null || _tls.isAvailable());
	}

	// --- Abstract methods (subclass must implement) ---

	/**
	 * The API endpoint path for the given request, e.g. {@code "/v1/messages"}.
	 *
	 * <p>The {@code request} parameter is provided so that providers whose endpoint encodes the
	 * model name (e.g. Azure <code>OpenAI</code>) can compute the path dynamically. Simple providers that use
	 * a fixed path may ignore it.</p>
	 *
	 * @param request
	 *        The request about to be sent. Never {@code null}.
	 */
	protected abstract String endpointPath(ProviderRequest request);

	/**
	 * Builds the provider-specific JSON request body.
	 */
	protected abstract String buildRequestJson(ProviderRequest request) throws ProviderException;

	/**
	 * Parses the SSE stream and emits events to the handler.
	 */
	protected abstract void processStream(InputStream input, StreamHandler handler)
		throws IOException, ProviderException;

	/**
	 * Handles a non-200 HTTP response by throwing an appropriate {@link ProviderException}.
	 *
	 * <p>Implementations can use {@link #drainResponseBody} and {@link #parseRetryAfter} as
	 * helpers.</p>
	 */
	protected abstract void handleErrorResponse(HttpResponse<InputStream> response)
		throws ProviderException;

	// --- Hooks with defaults ---

	/**
	 * Validates the request body before sending. Default is a no-op.
	 *
	 * <p>Override to add provider-specific validation (e.g. body size limits).</p>
	 */
	protected void validateRequest(String body) throws ProviderException {
		// No-op by default.
	}

	/**
	 * Adds the credentials of the configured {@link CredentialProvider} to the request.
	 *
	 * @throws ProviderException
	 *         of kind {@link ProviderException.Kind#NO_CREDENTIALS}, if no credentials are
	 *         available; the request is not sent.
	 */
	private void addAuthHeaders(HttpRequest.Builder builder) throws ProviderException {
		try {
			_credentials.authenticate(RequestAuthentication.of(builder));
		} catch (RuntimeException ex) {
			throw new ProviderException(ProviderException.Kind.NO_CREDENTIALS, 0,
				"No credentials available: " + ex.getMessage(), ex);
		}
	}

	/**
	 * Adds extra headers beyond authentication. Default is a no-op.
	 *
	 * <p>Override to add provider-specific headers (e.g. API version).</p>
	 */
	protected void addExtraHeaders(HttpRequest.Builder builder) {
		// No-op by default.
	}

	/**
	 * The value for the {@code Accept} request header.
	 *
	 * <p>Defaults to {@code "text/event-stream"} for SSE-based providers. Override to specify a
	 * different media type (e.g. {@code "application/vnd.amazon.eventstream"} for Bedrock).</p>
	 */
	protected String acceptHeader() {
		return "text/event-stream";
	}

	/**
	 * Adds custom headers configured at construction time. Applied after all other headers so they
	 * can override provider-specific values.
	 */
	private void addCustomHeaders(HttpRequest.Builder builder) {
		for (Map.Entry<String, String> entry : _customHeaders.entrySet()) {
			builder.setHeader(entry.getKey(), entry.getValue());
		}
	}

	// --- Shared utilities ---

	/**
	 * Hands the HTTP client of this provider to the owner that ends it when it stops.
	 *
	 * <p>
	 * A provider is created per run and its client ends by itself after the run released the
	 * provider. The owner ends the clients of the providers that are still in use when the
	 * application stops.
	 * </p>
	 *
	 * @param owner
	 *        The clients of the owner.
	 * @return This provider.
	 */
	public AbstractStreamingProvider ownedBy(HttpClientRegistry owner) {
		owner.register(_httpClient);
		return this;
	}

	/**
	 * Creates a new default {@link HttpClient} with a 30-second connect timeout and the default TLS
	 * settings of the JVM.
	 */
	protected static HttpClient defaultHttpClient() {
		return defaultHttpClient(null, 30);
	}

	/**
	 * Creates a new default {@link HttpClient} with the given client TLS and connect timeout.
	 *
	 * @param tls
	 *        The client TLS of the connections, <code>null</code> for the default TLS settings of
	 *        the JVM.
	 * @param connectTimeoutSeconds
	 *        The connect timeout in seconds.
	 *
	 * @see HttpClients#newBuilder(ClientTLS)
	 */
	protected static HttpClient defaultHttpClient(ClientTLS tls, int connectTimeoutSeconds) {
		return HttpClients.newBuilder(tls)
			.connectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
			.build();
	}

	/** The response headers in which providers name the ID of a request, the most specific first. */
	private static final List<String> REQUEST_ID_HEADERS =
		List.of("request-id", "x-request-id", "x-amzn-requestid", "apim-request-id");

	/**
	 * The ID the provider gave the request, or <code>null</code> if it names none.
	 */
	protected static String requestId(java.net.http.HttpHeaders headers) {
		return REQUEST_ID_HEADERS.stream()
			.flatMap(name -> headers.firstValue(name).stream())
			.findFirst()
			.orElse(null);
	}

	/**
	 * Parses the {@code retry-after} header as a duration in seconds.
	 *
	 * <p>When {@code retry-after} is absent or unparseable, falls back to the
	 * {@code ratelimit-reset} header (also interpreted as whole seconds). This covers gateways
	 * that send only {@code ratelimit-reset} without a {@code retry-after} header.</p>
	 *
	 * @return the duration, or {@code null} if neither header is present or parseable.
	 */
	protected Duration parseRetryAfter(java.net.http.HttpHeaders headers) {
		Duration primary = headers.firstValue("retry-after")
			.map(value -> {
				try {
					return Duration.ofSeconds(Long.parseLong(value));
				} catch (NumberFormatException e) {
					return null;
				}
			})
			.orElse(null);
		if (primary != null) {
			return primary;
		}
		return headers.firstValue("ratelimit-reset")
			.map(value -> {
				try {
					return Duration.ofSeconds(Long.parseLong(value));
				} catch (NumberFormatException e) {
					return null;
				}
			})
			.orElse(null);
	}

	/**
	 * Creates a {@link JsonReader} from a JSON string.
	 */
	protected static JsonReader jsonReader(String json) {
		return new JsonReader(new StringR(json));
	}

	/**
	 * Reads the full response body as a UTF-8 string. Returns an empty string on I/O failure.
	 */
	protected static String drainResponseBody(HttpResponse<InputStream> response) {
		try (InputStream is = response.body()) {
			return new String(is.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "";
		}
	}
}
