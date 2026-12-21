/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tools.resources.translate.deepl;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.TestCase;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.top_logic.tools.resources.translate.deepl.DeepLTranslator.GlossaryContent;
import com.top_logic.tools.resources.translate.deepl.protocol.Glossaries;
import com.top_logic.tools.resources.translate.deepl.protocol.Glossary;
import com.top_logic.tools.resources.translate.deepl.protocol.TranslateRequest;
import com.top_logic.tools.resources.translate.deepl.protocol.Translation;
import com.top_logic.tools.resources.translate.deepl.protocol.TranslationResult;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Tests how {@link DeepLTranslator} ensures glossaries given by their contents, deletes outdated
 * ones, and reports glossaries it cannot use, against a simulated DeepL API.
 */
@SuppressWarnings("javadoc")
public class TestDeepLGlossaries extends TestCase {

	private static final String GLOSSARIES_PATH = "/glossaries";

	private static final String GET = "GET";

	private static final String POST = "POST";

	private static final String DELETE = "DELETE";

	private static final String SOURCE = "en";

	private static final String TARGET = "de";

	private static final String BASE_NAME = "tl-en-de";

	private static final String CONTENTS = "model\tModell\nattribute\tAttribut\n";

	private static final String TRANSLATION = "Hallo";

	/**
	 * A request received by the {@link MockApi}.
	 *
	 * @param method
	 *        The HTTP method.
	 * @param path
	 *        The request path.
	 * @param query
	 *        The raw query string, <code>null</code> for none.
	 * @param body
	 *        The request body.
	 * @param parameters
	 *        The parameters of the query string and the form encoded body, or the fields of a
	 *        {@link TranslateRequest} in JSON format.
	 */
	record Request(String method, String path, String query, String body, Map<String, String> parameters) {

		boolean is(String expectedMethod, String expectedPath) {
			return method.equals(expectedMethod) && path.equals(expectedPath);
		}
	}

	/**
	 * Simulated DeepL API holding a list of glossaries.
	 */
	private static final class MockApi implements AutoCloseable {

		private final HttpServer _server;

		final List<Request> _requests = new CopyOnWriteArrayList<>();

		final List<Glossary> _glossaries = new CopyOnWriteArrayList<>();

		/** Status of the answer to a glossary creation request. */
		volatile int _createStatus = 200;

		private int _nextId = 1;

		MockApi() throws IOException {
			_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
			_server.createContext(DeepLTranslator.TRANSLATE, this::handleTranslate);
			_server.createContext(GLOSSARIES_PATH, this::handleGlossaries);
			_server.start();
		}

		void addGlossary(String id, String name, Instant created) {
			_glossaries.add(Glossary.create()
				.setGlossaryId(id)
				.setName(name)
				.setReady(true)
				.setSourceLang(SOURCE)
				.setTargetLang(TARGET)
				.setCreationTime(created.toString()));
		}

		List<String> glossaryNames() {
			return _glossaries.stream().map(Glossary::getName).toList();
		}

		List<Request> requests(String method, String path) {
			return _requests.stream().filter(r -> r.is(method, path)).toList();
		}

		private void handleTranslate(HttpExchange exchange) throws IOException {
			Request request = record(exchange);
			if (request.query() != null) {
				// DeepL rejects query parameters in translation requests.
				respond(exchange, 400, "{\"message\":\"query parameters\"}");
				return;
			}
			TranslationResult result = TranslationResult.create()
				.addTranslation(Translation.create().setText(TRANSLATION));
			StringW out = new StringW();
			try (JsonWriter json = new JsonWriter(out)) {
				result.writeTo(json);
			}
			respond(exchange, 200, out.toString());
		}

		private synchronized void handleGlossaries(HttpExchange exchange) throws IOException {
			Request request = record(exchange);
			String method = request.method();
			String path = request.path();
			if (method.equals(GET) && path.equals(GLOSSARIES_PATH)) {
				StringW out = new StringW();
				try (JsonWriter json = new JsonWriter(out)) {
					Glossaries.create().setGlossaries(new ArrayList<>(_glossaries)).writeTo(json);
				}
				respond(exchange, 200, out.toString());
			} else if (method.equals(POST) && path.equals(GLOSSARIES_PATH)) {
				if (_createStatus != 200) {
					respond(exchange, _createStatus, "{\"message\":\"rejected\"}");
					return;
				}
				Map<String, String> parameters = request.parameters();
				Glossary created = Glossary.create()
					.setGlossaryId("created-" + _nextId++)
					.setName(parameters.get(DeepLTranslator.GLOSSARY_NAME))
					.setReady(true)
					.setSourceLang(parameters.get(DeepLTranslator.SOURCE_LANG))
					.setTargetLang(parameters.get(DeepLTranslator.TARGET_LANG))
					.setCreationTime(Instant.now().toString());
				_glossaries.add(created);
				StringW out = new StringW();
				try (JsonWriter json = new JsonWriter(out)) {
					created.writeTo(json);
				}
				respond(exchange, 200, out.toString());
			} else if (method.equals(DELETE) && path.startsWith(GLOSSARIES_PATH + "/")) {
				String id = path.substring(GLOSSARIES_PATH.length() + 1);
				boolean removed = _glossaries.removeIf(g -> g.getGlossaryId().equals(id));
				respond(exchange, removed ? 204 : 404, "");
			} else {
				respond(exchange, 400, "");
			}
		}

		private Request record(HttpExchange exchange) throws IOException {
			Map<String, String> parameters = new HashMap<>();
			parse(parameters, exchange.getRequestURI().getRawQuery());
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
			if (contentType != null && contentType.startsWith("application/json")) {
				parseJson(parameters, body);
			} else {
				parse(parameters, body);
			}
			Request request = new Request(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
				exchange.getRequestURI().getRawQuery(), body, parameters);
			_requests.add(request);
			return request;
		}

		/**
		 * Enters the fields of a {@link TranslateRequest} in JSON format into the given parameters.
		 */
		private static void parseJson(Map<String, String> parameters, String json) throws IOException {
			TranslateRequest request = TranslateRequest.readTranslateRequest(new JsonReader(new StringR(json)));
			parameters.put(DeepLTranslator.TEXT, String.join("", request.getText()));
			putOptional(parameters, DeepLTranslator.SOURCE_LANG, request.getSourceLang());
			putOptional(parameters, DeepLTranslator.TARGET_LANG, request.getTargetLang());
			putOptional(parameters, DeepLTranslator.GLOSSARY_ID, request.getGlossaryId());
		}

		private static void putOptional(Map<String, String> parameters, String name, String value) {
			if (value != null) {
				parameters.put(name, value);
			}
		}

		private static void parse(Map<String, String> parameters, String encoded) {
			if (encoded == null || encoded.isEmpty()) {
				return;
			}
			for (String pair : encoded.split("&")) {
				int separator = pair.indexOf('=');
				String key = separator < 0 ? pair : pair.substring(0, separator);
				String value = separator < 0 ? "" : pair.substring(separator + 1);
				parameters.put(URLDecoder.decode(key, StandardCharsets.UTF_8),
					URLDecoder.decode(value, StandardCharsets.UTF_8));
			}
		}

		private static void respond(HttpExchange exchange, int code, String body) throws IOException {
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			if (bytes.length == 0) {
				exchange.sendResponseHeaders(code, -1);
				exchange.close();
				return;
			}
			exchange.sendResponseHeaders(code, bytes.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(bytes);
			}
		}

		String origin() {
			return "http://" + _server.getAddress().getHostString() + ":" + _server.getAddress().getPort();
		}

		@Override
		public void close() {
			_server.stop(0);
		}
	}

	private static DeepLTranslator.Builder builder(MockApi api) {
		DeepLTranslator.Builder builder = new DeepLTranslator.Builder();
		builder.setApiHost(api.origin());
		return builder;
	}

	private static DeepLTranslator contentTranslator(MockApi api, String contents) {
		DeepLTranslator.Builder builder = builder(api);
		builder.setGlossaryContents(Map.of(SOURCE, Map.of(TARGET, new GlossaryContent(BASE_NAME, contents))));
		return builder.build();
	}

	private static Instant daysAgo(int days) {
		return Instant.now().minus(Duration.ofDays(days));
	}

	/**
	 * All parameters of a translation are sent as JSON in the request body, none as query
	 * parameter.
	 */
	public void testParametersInBody() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("existing-1", DeepLTranslator.glossaryName(BASE_NAME, CONTENTS), daysAgo(1));

			DeepLTranslator.Builder builder = builder(api);
			builder.setGlossaryContents(Map.of(SOURCE, Map.of(TARGET, new GlossaryContent(BASE_NAME, CONTENTS))));
			builder.setTagHandling(true);
			builder.setSplitSentences("1");
			builder.setIgnoreTags(List.of("code", "pre"));
			builder.setNonSplittingTags(List.of("b"));
			builder.setSplittingTags(List.of("p"));
			builder.setOutlineDetection(false);
			DeepLTranslator translator = builder.build();
			assertEquals(TRANSLATION, translator.translate("Hello & <b>world</b>", SOURCE, TARGET));

			List<Request> translations = api.requests(POST, DeepLTranslator.TRANSLATE);
			assertEquals(1, translations.size());
			Request translation = translations.get(0);
			assertNull(translation.query());

			TranslateRequest request =
				TranslateRequest.readTranslateRequest(new JsonReader(new StringR(translation.body())));
			assertEquals(List.of("Hello & <b>world</b>"), request.getText());
			assertEquals(SOURCE, request.getSourceLang());
			assertEquals(TARGET, request.getTargetLang());
			assertEquals("existing-1", request.getGlossaryId());
			assertEquals("xml", request.getTagHandling());
			assertEquals("1", request.getSplitSentences());
			assertEquals(List.of("code", "pre"), request.getIgnoreTags());
			assertEquals(List.of("b"), request.getNonSplittingTags());
			assertEquals(List.of("p"), request.getSplittingTags());
			assertFalse(request.isOutlineDetection());
		}
	}

	/**
	 * Without source language, DeepL detects it; the request has no source language.
	 */
	public void testDetectingWithoutSourceLanguage() throws IOException {
		try (MockApi api = new MockApi()) {
			DeepLTranslator translator = builder(api).build();
			assertEquals(TRANSLATION, translator.translateDetecting("Hello", TARGET).text());

			Request translation = api.requests(POST, DeepLTranslator.TRANSLATE).get(0);
			assertNull(translation.query());
			assertFalse(translation.body().contains(DeepLTranslator.SOURCE_LANG));
			assertFalse(translation.body().contains(DeepLTranslator.GLOSSARY_ID));
		}
	}

	/**
	 * (a) An existing glossary of the name is used without uploading, also for later translations.
	 */
	public void testExistingGlossaryUsed() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("existing-1", DeepLTranslator.glossaryName(BASE_NAME, CONTENTS), daysAgo(100));

			DeepLTranslator translator = contentTranslator(api, CONTENTS);
			assertEquals(TRANSLATION, translator.translate("Hello", SOURCE, TARGET));
			assertEquals(TRANSLATION, translator.translate("World", SOURCE, TARGET));

			assertEquals(List.of(), api.requests(POST, GLOSSARIES_PATH));
			assertEquals(1, api.requests(GET, GLOSSARIES_PATH).size());
			List<Request> translations = api.requests(POST, DeepLTranslator.TRANSLATE);
			assertEquals(2, translations.size());
			for (Request translation : translations) {
				assertEquals("existing-1", translation.parameters().get(DeepLTranslator.GLOSSARY_ID));
			}
		}
	}

	/**
	 * (b) A missing glossary is created, other glossaries stay.
	 */
	public void testMissingGlossaryCreated() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("other-1", "tl-de-en-0123abcd", daysAgo(100));
			api.addGlossary("manual-1", BASE_NAME, daysAgo(100));

			DeepLTranslator translator = contentTranslator(api, CONTENTS);
			assertEquals(TRANSLATION, translator.translate("Hello", SOURCE, TARGET));

			String expectedName = DeepLTranslator.glossaryName(BASE_NAME, CONTENTS);
			List<Request> creations = api.requests(POST, GLOSSARIES_PATH);
			assertEquals(1, creations.size());
			Map<String, String> created = creations.get(0).parameters();
			assertEquals(expectedName, created.get(DeepLTranslator.GLOSSARY_NAME));
			assertEquals(SOURCE, created.get(DeepLTranslator.SOURCE_LANG));
			assertEquals(TARGET, created.get(DeepLTranslator.TARGET_LANG));
			assertEquals(DeepLTranslator.ENTRIES_FORMAT_TSV, created.get(DeepLTranslator.ENTRIES_FORMAT));
			assertEquals(CONTENTS, created.get(DeepLTranslator.ENTRIES));

			assertEquals(List.of(), api.requests(DELETE, GLOSSARIES_PATH + "/other-1"));
			assertEquals(List.of(), api.requests(DELETE, GLOSSARIES_PATH + "/manual-1"));
			assertEquals(List.of("tl-de-en-0123abcd", BASE_NAME, expectedName), api.glossaryNames());

			List<Request> translations = api.requests(POST, DeepLTranslator.TRANSLATE);
			assertEquals(1, translations.size());
			assertEquals("created-1", translations.get(0).parameters().get(DeepLTranslator.GLOSSARY_ID));
		}
	}

	/**
	 * (c) Changed contents result in another name, so the glossary of the earlier contents is not
	 * used.
	 */
	public void testChangedContentsChangeName() throws IOException {
		String changed = CONTENTS + "class\tKlasse\n";
		String name = DeepLTranslator.glossaryName(BASE_NAME, CONTENTS);
		String changedName = DeepLTranslator.glossaryName(BASE_NAME, changed);
		assertFalse(name.equals(changedName));
		assertTrue(name, name.matches(BASE_NAME + "-[0-9a-f]{" + DeepLTranslator.CHECKSUM_LENGTH + "}"));
		assertEquals(name, DeepLTranslator.glossaryName(BASE_NAME, CONTENTS));
		assertEquals(name, new GlossaryContent(BASE_NAME, CONTENTS).name());

		try (MockApi api = new MockApi()) {
			api.addGlossary("earlier-1", name, daysAgo(1));

			DeepLTranslator translator = contentTranslator(api, changed);
			translator.translate("Hello", SOURCE, TARGET);

			List<Request> creations = api.requests(POST, GLOSSARIES_PATH);
			assertEquals(1, creations.size());
			assertEquals(changedName, creations.get(0).parameters().get(DeepLTranslator.GLOSSARY_NAME));
			assertEquals("created-1",
				api.requests(POST, DeepLTranslator.TRANSLATE).get(0).parameters().get(DeepLTranslator.GLOSSARY_ID));
		}
	}

	/**
	 * (d) Glossaries of the same base name older than the maximum age are deleted, a younger one and
	 * one of another base name are kept.
	 */
	public void testOutdatedGlossariesDeleted() throws IOException {
		try (MockApi api = new MockApi()) {
			String current = DeepLTranslator.glossaryName(BASE_NAME, CONTENTS);
			api.addGlossary("current-1", current, daysAgo(100));
			api.addGlossary("old-1", BASE_NAME + "-aaaaaaaa", daysAgo(31));
			api.addGlossary("young-1", BASE_NAME + "-bbbbbbbb", daysAgo(29));
			api.addGlossary("foreign-1", "tl-de-en-cccccccc", daysAgo(100));
			api.addGlossary("prefix-1", BASE_NAME + "-x-dddddddd", daysAgo(100));
			api.addGlossary("manual-1", BASE_NAME, daysAgo(100));

			DeepLTranslator translator = contentTranslator(api, CONTENTS);
			translator.translate("Hello", SOURCE, TARGET);

			assertEquals(1, api.requests(DELETE, GLOSSARIES_PATH + "/old-1").size());
			assertEquals(List.of(current, BASE_NAME + "-bbbbbbbb", "tl-de-en-cccccccc", BASE_NAME + "-x-dddddddd",
				BASE_NAME), api.glossaryNames());
			assertEquals(List.of(), api.requests(POST, GLOSSARIES_PATH));
		}
	}

	/**
	 * (d) The maximum age is configurable.
	 */
	public void testConfiguredMaxAge() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("young-1", BASE_NAME + "-bbbbbbbb", daysAgo(3));

			DeepLTranslator.Builder builder = builder(api);
			builder.setGlossaryContents(
				Map.of(SOURCE, Map.of(TARGET, new GlossaryContent(BASE_NAME, CONTENTS))));
			builder.setGlossaryMaxAge(Duration.ofDays(2));
			builder.build().translate("Hello", SOURCE, TARGET);

			assertEquals(1, api.requests(DELETE, GLOSSARIES_PATH + "/young-1").size());
		}
	}

	/**
	 * (e) If the glossary cannot be created, translating fails instead of translating without
	 * glossary.
	 */
	public void testCreationFailure() throws IOException {
		try (MockApi api = new MockApi()) {
			api._createStatus = 403;

			DeepLTranslator translator = contentTranslator(api, CONTENTS);
			try {
				translator.translate("Hello", SOURCE, TARGET);
				fail("Translation without glossary.");
			} catch (IllegalStateException ex) {
				assertTrue(ex.getMessage(),
					ex.getMessage().contains(DeepLTranslator.glossaryName(BASE_NAME, CONTENTS)));
			}
			assertEquals(List.of(), api.requests(POST, DeepLTranslator.TRANSLATE));
		}
	}

	/**
	 * (f) A glossary given by name that does not exist at DeepL is an error, if glossaries are
	 * required.
	 */
	public void testUnknownNamedGlossaryRequired() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("other-1", "other", daysAgo(1));

			DeepLTranslator.Builder builder = builder(api);
			builder.setGlossaries(Map.of(SOURCE, Map.of(TARGET, "missing")));
			builder.setGlossariesRequired(true);
			DeepLTranslator translator = builder.build();
			try {
				translator.translate("Hello", SOURCE, TARGET);
				fail("Translation without glossary.");
			} catch (IllegalStateException ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains("missing"));
			}
			assertEquals(List.of(), api.requests(POST, DeepLTranslator.TRANSLATE));
		}
	}

	/**
	 * Without required glossaries (the default), a glossary given by name that does not exist at
	 * DeepL is left out of the translation.
	 */
	public void testUnknownNamedGlossaryLenient() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("other-1", "other", daysAgo(1));

			DeepLTranslator.Builder builder = builder(api);
			builder.setGlossaries(Map.of(SOURCE, Map.of(TARGET, "missing")));
			assertFalse(builder.getGlossariesRequired());
			assertEquals(TRANSLATION, builder.build().translate("Hello", SOURCE, TARGET));

			List<Request> translations = api.requests(POST, DeepLTranslator.TRANSLATE);
			assertEquals(1, translations.size());
			assertNull(translations.get(0).parameters().get(DeepLTranslator.GLOSSARY_ID));
			assertEquals(List.of(), api.requests(POST, GLOSSARIES_PATH));
		}
	}

	/**
	 * A glossary given by name that exists at DeepL is used as before.
	 */
	public void testKnownNamedGlossary() throws IOException {
		try (MockApi api = new MockApi()) {
			api.addGlossary("named-1", "named", daysAgo(1));

			DeepLTranslator.Builder builder = builder(api);
			builder.setGlossaries(Map.of(SOURCE, Map.of(TARGET, "named")));
			builder.build().translate("Hello", SOURCE, TARGET);

			assertEquals("named-1",
				api.requests(POST, DeepLTranslator.TRANSLATE).get(0).parameters().get(DeepLTranslator.GLOSSARY_ID));
			assertEquals(List.of(), api.requests(POST, GLOSSARIES_PATH));
		}
	}

	/**
	 * Without a glossary for the direction, no glossary is looked up.
	 */
	public void testNoGlossary() throws IOException {
		try (MockApi api = new MockApi()) {
			DeepLTranslator translator = contentTranslator(api, CONTENTS);
			translator.translate("Hallo", TARGET, SOURCE);

			assertEquals(List.of(), api.requests(GET, GLOSSARIES_PATH));
			assertNull(
				api.requests(POST, DeepLTranslator.TRANSLATE).get(0).parameters().get(DeepLTranslator.GLOSSARY_ID));
		}
	}

}
