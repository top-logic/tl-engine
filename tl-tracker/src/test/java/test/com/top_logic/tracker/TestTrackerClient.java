/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.fasterxml.jackson.core.JsonFactory;
import com.sun.net.httpserver.HttpServer;

import junit.framework.TestCase;

import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerClient;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link TrackerClient} against a local HTTP server answering given statuses.
 */
@SuppressWarnings("javadoc")
public class TestTrackerClient extends TestCase {

	private static final String PLACE = "org/app";

	private static final String FILE = "log.txt";

	/** The statuses of the next answers; without one, the answer is a success. */
	private final Deque<Integer> _statuses = new ArrayDeque<>();

	/** The credentials of the requests the server got. */
	private final List<String> _requests = new ArrayList<>();

	private String _answer = "{}";

	private HttpServer _server;

	private Client _client;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_server.createContext("/", exchange -> {
			_requests.add(exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION));
			byte[] answer = _answer.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Location", "/elsewhere");
			exchange.sendResponseHeaders(_statuses.isEmpty() ? 200 : _statuses.poll().intValue(), answer.length);
			exchange.getResponseBody().write(answer);
			exchange.close();
		});
		_server.start();
		_client = new Client("http://127.0.0.1:" + _server.getAddress().getPort());
	}

	@Override
	protected void tearDown() throws Exception {
		_server.stop(0);
		super.tearDown();
	}

	public void testFreshCredentials() throws Exception {
		_statuses.add(Integer.valueOf(401));
		assertEquals("{}", _client.request());
		assertEquals(List.of("version 1", "version 2"), _requests);
	}

	public void testRejectedCredentials() {
		_statuses.addAll(List.of(Integer.valueOf(401), Integer.valueOf(401)));
		assertEquals(I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(_client.url()),
			_client.refusal(failure(), PLACE).getErrorKey());
		assertEquals("Not tried again and again.", 2, _requests.size());
	}

	public void testOtherFailureNotRepeated() {
		_statuses.add(Integer.valueOf(500));
		_answer = "x".repeat(1000);
		TopLogicException error = _client.refusal(failure(), PLACE);
		assertEquals(I18NConstants.ERROR_TRACKER_FAILED__TRACKER_PROBLEM.fill(_client.url(),
			"HTTP 500: " + "x".repeat(300) + "..."), error.getErrorKey());
		assertEquals(1, _requests.size());
	}

	public void testPermissionDenied() {
		_statuses.addAll(List.of(Integer.valueOf(403), Integer.valueOf(403)));
		_answer = "no right";
		assertEquals(
			I18NConstants.ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM.fill(_client.url(), PLACE, "no right"),
			_client.refusal(failure(), PLACE).getErrorKey());
		assertEquals("About no place.",
			I18NConstants.ERROR_TRACKER_FAILED__TRACKER_PROBLEM.fill(_client.url(), "HTTP 403: no right"),
			_client.refusal(failure(), null).getErrorKey());
	}

	/** The credentials are not sent to another address. */
	public void testNoRedirect() {
		_statuses.add(Integer.valueOf(302));
		assertEquals(302, failure().status());
		assertEquals(1, _requests.size());
	}

	public void testUnreachable() {
		_server.stop(0);
		TopLogicException error = _client.refusal(failure(), PLACE);
		assertEquals(I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.fill(_client.url(),
			com.top_logic.basic.I18NConstants.REASON_NO_CONNECTION), error.getErrorKey());
	}

	public void testUnexpectedAnswer() {
		_answer = "<html>";
		TopLogicException error = _client.refusal(failure(), PLACE);
		assertEquals(I18NConstants.ERROR_UNEXPECTED_ANSWER__TRACKER_PROBLEM.getKey(),
			error.getErrorKey().plain().getKey());
	}

	public void testAttachmentRefusal() {
		assertEquals(Reason.TOO_LARGE, attachmentRefusal(413));
		assertEquals(Reason.PERMISSION_DENIED, attachmentRefusal(403));
		assertEquals(Reason.FILE_REFUSED, attachmentRefusal(422));
		assertEquals("The server may have failed after storing the file.", Reason.NOT_CONFIRMED,
			attachmentRefusal(500));
		assertEquals("The answer is lost.", Reason.NOT_CONFIRMED, attachmentRefusal(RequestFailure.NO_RESPONSE));

		TopLogicException rejected =
			_client.attachmentRefusal(new RequestFailure(401, null, null, null), PLACE, FILE);
		assertEquals(I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(_client.url()), rejected.getErrorKey());
	}

	private Reason attachmentRefusal(int status) {
		RequestFailure failure = new RequestFailure(status, "problem", null, new IOException("lost"));
		return ((AttachmentException) _client.attachmentRefusal(failure, PLACE, FILE)).getReason();
	}

	private RequestFailure failure() {
		try {
			_client.request();
		} catch (RequestFailure ex) {
			return ex;
		}
		throw new AssertionError("Expected a failure.");
	}

	private static final class Client extends TrackerClient {

		private final HttpClient _http = httpClient(Duration.ofSeconds(10)).build();

		Client(String url) {
			super(new TrackerConnectionSettings(url, new Credentials()));
		}

		String request() throws RequestFailure {
			return call(() -> {
				HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url()));
				prepare(request);
				HttpResponse<String> answer = _http.send(request.build(), HttpResponse.BodyHandlers.ofString());
				if (answer.statusCode() != 200) {
					throw new RequestFailure(answer.statusCode(), answer.body(), answer.headers().map(), null);
				}
				new JsonFactory().createParser(answer.body()).nextToken();
				return answer.body();
			});
		}

		@Override
		protected RequestFailure failure(Exception ex) {
			return ex instanceof RequestFailure failure ? failure
				: ex instanceof IOException ? new RequestFailure(RequestFailure.NO_RESPONSE, null, null, ex) : null;
		}
	}

	/** Credentials that are others after they were rejected. */
	private static final class Credentials implements CredentialProvider {

		private int _version = 1;

		@Override
		public void authenticate(RequestAuthentication request) {
			request.setHeader(AUTHORIZATION, "version " + _version);
		}

		@Override
		public void invalidate() {
			_version++;
		}
	}

}
