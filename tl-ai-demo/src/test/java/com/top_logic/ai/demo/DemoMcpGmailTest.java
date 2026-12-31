/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import javax.xml.parsers.DocumentBuilderFactory;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.service.signin.SignInAccount;
import com.top_logic.service.signin.SignInMethod;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The connection to Gmail that <code>tl-ai-core</code> ships in <code>mcp-gmail.config.xml</code>, with
 * and without the variables of the OAuth client. No request goes to Google: a local server plays its
 * authorization server.
 */
public class DemoMcpGmailTest extends SecDemoPersonaTest {

	private static final String CONFIG = "/WEB-INF/conf/mcp-gmail.config.xml";

	private static final String ALIASES = "/WEB-INF/conf/mcp-gmail.xml";

	private static final String CLIENT_ID_ALIAS = "%GMAIL_CLIENT_ID%";

	private static final String SCOPE_ALIAS = "%GMAIL_SCOPE%";

	/** The issuer and the address of the server in {@link #CONFIG}. */
	private static final String GOOGLE = "https://accounts.google.com";

	private static final String GMAIL = "https://gmailmcp.googleapis.com";

	private static final String SERVER = "gmail";

	private static final String CLIENT_ID = "test-client.apps.example.com";

	private static final String PERSON = "gmailuser";

	private HttpServer _google;

	private McpServerRegistry _registry;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_google = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_google.setExecutor(Executors.newCachedThreadPool());
		_google.createContext("/", this::handle);
		_google.start();
		ThreadContext.inSystemContext(DemoMcpGmailTest.class, () -> {
			if (Person.byName(PERSON) == null) {
				KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
				try (Transaction tx = kb.beginTransaction()) {
					Person.create(kb, PERSON, null);
					tx.commit();
				}
			}
		});
	}

	@Override
	protected void tearDown() throws Exception {
		if (_registry != null) {
			((Registry) _registry).stop();
		}
		_google.stop(0);
		super.tearDown();
	}

	/** Without the variables, the application starts without the server, and nobody can sign in. */
	public void testWithoutVariables() throws Exception {
		assertEquals("Without the variable, the client ID is empty.", "${env:tl_gmail_client_id:}",
			alias(CLIENT_ID_ALIAS));

		start("");

		assertFalse(_registry.isSetUp(SERVER));
		assertFalse("No agent can use the server.", _registry.getServerNames().contains(SERVER));
		assertTrue("The access rights may name the server.",
			_registry.getConfiguredServerNames().contains(SERVER));
		assertNull("Nobody can sign in.", ServiceSignInService.getInstance().getService(SERVER));
	}

	/** With the variables, the sign-in leads to the page of Google with all it needs. */
	public void testWithVariables() throws Exception {
		start(CLIENT_ID);

		assertTrue(_registry.isSetUp(SERVER));
		assertTrue(_registry.getServerNames().contains(SERVER));
		assertEquals(SignInMethod.OAUTH, ServiceSignInService.getSignInMethod(_registry.getService(SERVER)));

		Person person = Person.byName(PERSON);
		URI page = ServiceSignInService.getInstance().startOAuthSignIn(person, SERVER, SignInAccount.NONE, outcome -> {
			// The test does not return from the page.
		});

		Map<String, String> query = new HashMap<>();
		for (String parameter : page.getRawQuery().split("&")) {
			String[] parts = parameter.split("=", 2);
			query.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
		}
		assertEquals(CLIENT_ID, query.get("client_id"));
		assertEquals(List.of("https://www.googleapis.com/auth/gmail.readonly",
			"https://www.googleapis.com/auth/gmail.compose", "https://www.googleapis.com/auth/gmail.modify"),
			List.of(query.get("scope").split(" ")));
		assertEquals("offline", query.get("access_type"));
		assertEquals("consent", query.get("prompt"));
		assertTrue(query.get("redirect_uri"), query.get("redirect_uri").endsWith("/service-sign-in/callback"));
		assertFalse("The secret never goes to the browser.", page.toString().contains("secret"));
	}

	private void start(String clientId) throws Exception {
		String scope = alias(SCOPE_ALIAS);
		String defaultScope = scope.substring("${env:tl_gmail_scope:".length(), scope.length() - 1);
		McpServerRegistry.Config<?> config = (McpServerRegistry.Config<?>) DemoMcpWriteTest.serviceConfig(CONFIG,
			McpServerRegistry.class, element -> element.replace(CLIENT_ID_ALIAS, clientId)
				.replace(SCOPE_ALIAS, defaultScope).replace(GOOGLE, url()).replace(GMAIL, url()));
		Registry registry = new Registry(config);
		_registry = registry;
		registry.start();
	}

	private String url() {
		return "http://127.0.0.1:" + _google.getAddress().getPort();
	}

	private void handle(HttpExchange exchange) throws IOException {
		boolean metadata = exchange.getRequestURI().getPath().startsWith("/.well-known/oauth-authorization-server");
		byte[] body = !metadata ? new byte[0] : ("{\"issuer\":\"" + url() + "\",\"authorization_endpoint\":\"" + url()
			+ "/auth\",\"token_endpoint\":\"" + url() + "/token\",\"response_types_supported\":[\"code\"],"
			+ "\"subject_types_supported\":[\"public\"],\"code_challenge_methods_supported\":[\"S256\"]}")
				.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(metadata ? 200 : 401, body.length == 0 ? -1 : body.length);
		exchange.getResponseBody().write(body);
		exchange.close();
	}

	/** The value of the given alias, as the file declares it. */
	private static String alias(String name) throws Exception {
		Document document;
		try (InputStream in = FileManager.getInstance().getData(ALIASES).getStream()) {
			document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
		}
		NodeList entries = document.getElementsByTagName("entry");
		for (int n = 0; n < entries.getLength(); n++) {
			Element entry = (Element) entries.item(n);
			if (name.equals(entry.getAttribute("name"))) {
				return entry.getAttribute("value");
			}
		}
		throw new AssertionError("No alias " + name);
	}

	/** The sign-in needs the store of the credentials of the persons. */
	public static Test suite() {
		return suite(DemoMcpGmailTest.class, SecretStoreService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE);
	}

	/** A registry the test starts and stops itself. */
	private static final class Registry extends McpServerRegistry {

		Registry(Config<?> config) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		}

		void start() {
			startUp();
		}

		void stop() {
			shutDown();
		}
	}

}
