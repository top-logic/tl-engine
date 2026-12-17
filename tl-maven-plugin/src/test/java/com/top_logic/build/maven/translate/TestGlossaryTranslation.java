/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.apache.maven.settings.Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.top_logic.tools.resources.translate.deepl.DeepLTranslator;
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
 * Tests the glossary specifications of the translation goals ({@link AbstractTextTranslateMojo}) with
 * the goal {@link TranslateHelp} against a simulated DeepL API.
 */
public class TestGlossaryTranslation {

	private static final String EN = "en";

	private static final String DE = "de";

	private static final String GLOSSARIES_PATH = "/glossaries";

	private static final String GET = "GET";

	private static final String POST = "POST";

	private static final String GLOSSARY_BASE_NAME = "tl-en-de";

	private static final String GLOSSARY_CONTENTS = "model\tModell\n";

	private static final String NAMED_GLOSSARY = "named";

	private static final String NAMED_GLOSSARY_ID = "named-1";

	/** Temporary project folder. */
	@Rule
	public TemporaryFolder _tmp = new TemporaryFolder();

	private HttpServer _server;

	private final List<String> _requests = new CopyOnWriteArrayList<>();

	private final List<Map<String, String>> _parameters = new CopyOnWriteArrayList<>();

	private final List<Glossary> _glossaries = new CopyOnWriteArrayList<>();

	private File _helpDir;

	/**
	 * Starts the simulated DeepL API and creates a help folder with an untranslated page.
	 */
	@Before
	public void setUp() throws IOException {
		_server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		_server.createContext(DeepLTranslator.TRANSLATE, this::handleTranslate);
		_server.createContext(GLOSSARIES_PATH, this::handleGlossaries);
		_server.start();

		_glossaries.add(Glossary.create()
			.setGlossaryId(NAMED_GLOSSARY_ID)
			.setName(NAMED_GLOSSARY)
			.setSourceLang(EN)
			.setTargetLang(DE)
			.setCreationTime(Instant.now().toString()));

		_helpDir = new File(_tmp.getRoot(), "help");
		write(new File(_helpDir, "en/page.md"), "---\ndescription: A page.\n---\n\n# Page\n\nA model.\n");
		new File(_helpDir, DE).mkdirs();
	}

	/**
	 * Stops the simulated DeepL API.
	 */
	@After
	public void tearDown() {
		_server.stop(0);
	}

	/**
	 * A glossary file is uploaded before the first translation, which uses it.
	 */
	@Test
	public void testGlossaryFile() throws Exception {
		File glossary = new File(_tmp.getRoot(), "glossaries/" + GLOSSARY_BASE_NAME + GlossaryFile.EXTENSION);
		write(glossary, GLOSSARY_CONTENTS);

		TranslateHelp mojo = mojo("key", EN + ":" + DE + ":" + glossary.getAbsolutePath());
		mojo.execute();

		assertEquals(List.of(GET + " " + GLOSSARIES_PATH, POST + " " + GLOSSARIES_PATH,
			POST + " " + DeepLTranslator.TRANSLATE), _requests);
		assertEquals(DeepLTranslator.glossaryName(GLOSSARY_BASE_NAME, GLOSSARY_CONTENTS),
			_parameters.get(1).get(DeepLTranslator.GLOSSARY_NAME));
		assertEquals(GLOSSARY_CONTENTS, _parameters.get(1).get(DeepLTranslator.ENTRIES));
		assertEquals("created-1", _parameters.get(2).get(DeepLTranslator.GLOSSARY_ID));
		assertTrue(new File(_helpDir, "de/page.md").isFile());
	}

	/**
	 * A relative glossary file is resolved against the base directory of the project.
	 */
	@Test
	public void testRelativeGlossaryFile() throws Exception {
		write(new File(_tmp.getRoot(), "glossaries/" + GLOSSARY_BASE_NAME + GlossaryFile.EXTENSION),
			GLOSSARY_CONTENTS);

		TranslateHelp mojo = mojo("key", EN + ":" + DE + ":glossaries/" + GLOSSARY_BASE_NAME + GlossaryFile.EXTENSION);
		set(mojo, "basedir", _tmp.getRoot());
		mojo.execute();

		assertEquals(DeepLTranslator.glossaryName(GLOSSARY_BASE_NAME, GLOSSARY_CONTENTS),
			_parameters.get(1).get(DeepLTranslator.GLOSSARY_NAME));
	}

	/**
	 * A glossary given by name is used as it is, without uploading.
	 */
	@Test
	public void testNamedGlossary() throws Exception {
		TranslateHelp mojo = mojo("key", EN + ":" + DE + ":" + NAMED_GLOSSARY);
		mojo.execute();

		assertEquals(List.of(GET + " " + GLOSSARIES_PATH, POST + " " + DeepLTranslator.TRANSLATE), _requests);
		assertEquals(NAMED_GLOSSARY_ID, _parameters.get(1).get(DeepLTranslator.GLOSSARY_ID));
	}

	/**
	 * A glossary given by name that DeepL does not have fails the translation.
	 */
	@Test
	public void testUnknownNamedGlossary() throws Exception {
		TranslateHelp mojo = mojo("key", EN + ":" + DE + ":missing");
		try {
			mojo.execute();
			fail("Translation without glossary.");
		} catch (IllegalStateException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("missing"));
		}
		assertEquals(List.of(GET + " " + GLOSSARIES_PATH), _requests);
		assertFalse(new File(_helpDir, "de/page.md").exists());
	}

	/**
	 * A missing glossary file is an error naming its path.
	 */
	@Test
	public void testMissingGlossaryFile() throws Exception {
		File glossary = new File(_tmp.getRoot(), "missing" + GlossaryFile.EXTENSION);
		TranslateHelp mojo = mojo("key", EN + ":" + DE + ":" + glossary.getAbsolutePath());
		try {
			mojo.execute();
			fail("Missing glossary file not reported.");
		} catch (MojoExecutionException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(glossary.getAbsolutePath()));
		}
		assertEquals(List.of(), _requests);
	}

	/**
	 * Without API key, DeepL is not contacted.
	 */
	@Test
	public void testNoKey() throws Exception {
		File glossary = new File(_tmp.getRoot(), GLOSSARY_BASE_NAME + GlossaryFile.EXTENSION);
		write(glossary, GLOSSARY_CONTENTS);

		TranslateHelp mojo = mojo(null, EN + ":" + DE + ":" + glossary.getAbsolutePath());
		mojo.execute();

		assertEquals(List.of(), _requests);
		assertFalse(new File(_helpDir, "de/page.md").exists());
	}

	/**
	 * A skipped translation does not contact DeepL.
	 */
	@Test
	public void testSkip() throws Exception {
		File glossary = new File(_tmp.getRoot(), GLOSSARY_BASE_NAME + GlossaryFile.EXTENSION);
		write(glossary, GLOSSARY_CONTENTS);

		TranslateHelp mojo = mojo("key", EN + ":" + DE + ":" + glossary.getAbsolutePath());
		set(mojo, "skip", true);
		mojo.execute();

		assertEquals(List.of(), _requests);
	}

	private TranslateHelp mojo(String apiKey, String glossaries) throws ReflectiveOperationException {
		TranslateHelp mojo = new TranslateHelp();
		mojo.setLog(new SystemStreamLog());
		set(mojo, "helpDir", _helpDir);
		set(mojo, "sourceLanguage", EN);
		set(mojo, "apiHost", "http://" + _server.getAddress().getHostString() + ":" + _server.getAddress().getPort());
		set(mojo, "apiKey", apiKey);
		set(mojo, "settings", new Settings());
		set(mojo, "glossaries", glossaries);
		return mojo;
	}

	/**
	 * Sets a parameter of a goal, as Maven does.
	 */
	private static void set(Object mojo, String name, Object value) throws ReflectiveOperationException {
		for (Class<?> type = mojo.getClass(); type != null; type = type.getSuperclass()) {
			try {
				Field field = type.getDeclaredField(name);
				field.setAccessible(true);
				field.set(mojo, value);
				return;
			} catch (NoSuchFieldException ex) {
				// Look in the super class.
			}
		}
		throw new NoSuchFieldException(name);
	}

	private void handleTranslate(HttpExchange exchange) throws IOException {
		Map<String, String> parameters = record(exchange);
		TranslationResult result = TranslationResult.create()
			.addTranslation(Translation.create().setText(parameters.get(DeepLTranslator.TEXT)));
		respond(exchange, 200, json(result::writeTo));
	}

	private synchronized void handleGlossaries(HttpExchange exchange) throws IOException {
		Map<String, String> parameters = record(exchange);
		if (exchange.getRequestMethod().equals(GET)) {
			respond(exchange, 200,
				json(Glossaries.create().setGlossaries(new ArrayList<>(_glossaries))::writeTo));
		} else {
			Glossary created = Glossary.create()
				.setGlossaryId("created-" + _glossaries.size())
				.setName(parameters.get(DeepLTranslator.GLOSSARY_NAME))
				.setSourceLang(parameters.get(DeepLTranslator.SOURCE_LANG))
				.setTargetLang(parameters.get(DeepLTranslator.TARGET_LANG))
				.setCreationTime(Instant.now().toString());
			_glossaries.add(created);
			respond(exchange, 200, json(created::writeTo));
		}
	}

	private interface JsonContent {
		void writeTo(JsonWriter out) throws IOException;
	}

	private static String json(JsonContent content) throws IOException {
		StringW out = new StringW();
		try (JsonWriter json = new JsonWriter(out)) {
			content.writeTo(json);
		}
		return out.toString();
	}

	private Map<String, String> record(HttpExchange exchange) throws IOException {
		_requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
		Map<String, String> parameters = new HashMap<>();
		parse(parameters, exchange.getRequestURI().getRawQuery());
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
		if (contentType != null && contentType.startsWith("application/json")) {
			parseJson(parameters, body);
		} else {
			parse(parameters, body);
		}
		_parameters.add(parameters);
		return parameters;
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
		exchange.sendResponseHeaders(code, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static void write(File file, String content) throws IOException {
		file.getParentFile().mkdirs();
		Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
	}

}
