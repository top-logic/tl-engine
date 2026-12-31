/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.servlet.DispatcherType;

import junit.framework.Test;

import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;

import com.top_logic.ai.core.access.AgentEndpointPermissions;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.PolicyItems;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolPermissions;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.MCPTransportServlet;
import com.top_logic.ai.mcp.server.authentication.McpAuthenticationFilter;
import com.top_logic.ai.mcp.server.upload.FileUploadServlet;
import com.top_logic.ai.mcp.server.upload.FileUploadTool;
import com.top_logic.ai.mcp.server.upload.FileUploads;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.Settings;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.upload.UploadConfig;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.oauth.server.OAuthAuthorizationServer;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpClient;
import io.modelcontextprotocol.modern.client.McpSyncClient;
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport;
import io.modelcontextprotocol.modern.client.transport.McpHttpRequestCustomizer;

/**
 * Handing a file to a tool over the MCP endpoint, over HTTP and without a configured host: the tool
 * {@link FileUploadTool#PREPARE_UPLOAD} answers an address, the {@link FileUploadServlet} takes the
 * file there, and another tool takes the id of the file.
 *
 * <p>
 * Every test runs with a log capture: the secret of an address must not get into a log entry.
 * </p>
 */
public class SecDemoMcpFileUploadTest extends SecDemoPersonaTest {

	private static final String CONTEXT_PATH = "/tl-ai-demo";

	private static final String AUTHORIZATION_HEADER = "Authorization";

	private static final String BEARER_PREFIX = "Bearer ";

	/** The name the demo publishes {@link FileUploadTool#PREPARE_UPLOAD} under. */
	private static final String PREPARE_UPLOAD = "prepare_upload";

	/** The name the demo publishes the tool changing one object under. */
	private static final String UPDATE_OBJECT = "update_object";

	private static final String FILE_NAME_ARGUMENT = "fileName";

	/** An account that manages the invoices. */
	private static final String UPLOADER = "uploader";

	/** A role of {@link #ANNA}. */
	private static final String PARTNER_ROLE = "projectPartner";

	private static final String ACCOUNTING_GROUP = "accounting";

	/** The limit of the tests in bytes. */
	private static final int LIMIT = 100_000;

	private static final int OK = 200;

	private static final int NOT_FOUND = 404;

	private static final int TOO_LARGE = 413;

	private static final Pattern COMMAND = Pattern.compile("^curl -g -T '(.*)' '(.*)'$", Pattern.MULTILINE);

	private static final Pattern ID = Pattern.compile("AgentFile:[^\\s,]+");

	private Server _server;

	private int _port;

	private String _base;

	private boolean _startedServletContext;

	private Person _previousPerson;

	private TestedService _service;

	private AutoCloseable _regularPolicy;

	private long _previousLimit;

	private CollectingLogListener _log;

	private final List<String> _secrets = new ArrayList<>();

	private Set<String> _temporaryFiles;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_previousPerson = TLContextManager.getSubSession().getPerson();
		_regularPolicy = DemoMcpWriteTest.useRegularPolicy();
		_previousLimit = limit(LIMIT);

		_server = new Server();
		ServerConnector connector = new ServerConnector(_server);
		connector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
		connector.setPort(0);
		_server.addConnector(connector);

		// With sessions, to see that no request opens one.
		ServletContextHandler context = new ServletContextHandler(CONTEXT_PATH, ServletContextHandler.SESSIONS);
		context.setBaseResourceAsPath(Path.of(".").toAbsolutePath().normalize());
		// As the web fragment of tl-ai-mcp-server registers them.
		String mcpMapping = MCPServerService.MCP_ENDPOINT + "/*";
		FilterHolder authentication = new FilterHolder(McpAuthenticationFilter.class);
		authentication.setAsyncSupported(true);
		context.addFilter(authentication, mcpMapping, EnumSet.of(DispatcherType.REQUEST));
		context.addServlet(MCPTransportServlet.class, mcpMapping).setAsyncSupported(true);
		context.addServlet(FileUploadServlet.class, FileUploads.ENDPOINT + "/*");
		_server.setHandler(context);
		_server.start();
		_port = connector.getLocalPort();
		_base = "http://" + connector.getHost() + ":" + _port;

		_startedServletContext = !ServletContextService.Module.INSTANCE.isActive();
		ServletContextService.startUpServletContextService(context.getServletContext());
		_service = new TestedService(demoConfig());
		_service.start();

		ensureUploader();
		_temporaryFiles = temporaryFiles();
		_log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
	}

	/**
	 * The tools of the demo, as its configuration publishes them.
	 */
	private static MCPServerService.Config<?> demoConfig() throws ConfigurationException {
		return (MCPServerService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(MCPServerService.class);
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			if (_server != null) {
				// Waits for nothing: all answers have been read.
				_server.stop();
			}
			if (_service != null) {
				_service.stop();
			}
			if (_startedServletContext) {
				ModuleUtil.INSTANCE.shutDown(ServletContextService.Module.INSTANCE);
			}
			if (_log != null) {
				_log.deactivate();
				for (LogEntry entry : _log.getLogEntries()) {
					assertNoSecret(entry.getMessage());
					if (entry.getException().hasValue()) {
						StringWriter trace = new StringWriter();
						entry.getException().get().printStackTrace(new PrintWriter(trace));
						assertNoSecret(trace.toString());
					}
				}
				assertEquals("No temporary file is left.", _temporaryFiles, temporaryFiles());
			}
		} finally {
			_server = null;
			_service = null;
			limit(_previousLimit);
			_regularPolicy.close();
			TLContextManager.getSubSession().setPerson(_previousPerson);
			super.tearDown();
		}
	}

	private void assertNoSecret(String text) {
		for (String secret : _secrets) {
			assertFalse("A log entry contains the secret of an address.", text != null && text.contains(secret));
		}
	}

	/** From the tool over the file to the attribute, with the address taken from the request. */
	public void testFileReachesAttribute() throws Exception {
		String host = AliasManager.getInstance().getAlias(AliasManager.HOST);
		assertTrue("Precondition: no host is configured: " + host, host == null || host.isEmpty());
		TLObject invoice = newInvoice();
		byte[] content = content(LIMIT);

		Upload upload = prepare("C:\\scans\\It's an invoice.pdf");
		assertTrue(upload.answer(), upload.answer().contains("It'\\''s an invoice.pdf"));
		assertTrue("An absolute address: " + upload.answer().replace(upload.secret(), "..."),
			upload.address().startsWith(_base + CONTEXT_PATH + FileUploads.ENDPOINT + "/" + FileUploads.SECRET_PREFIX));
		assertTrue(upload.answer(), upload.answer().contains("(" + LIMIT + " bytes)"));
		assertTrue(upload.answer(), upload.answer().contains("15min"));
		assertTrue(upload.answer(), upload.answer().contains("1h"));

		HttpResponse<String> response = put(upload, content);
		assertEquals(response.body(), OK, response.statusCode());
		assertEquals("{\"id\":\"" + upload.id() + "\",\"name\":\"It's an invoice.pdf\",\"size\":" + LIMIT + "}",
			response.body().strip());
		assertPlainAnswer(response);

		AgentFile file = file(upload);
		assertEquals(Person.byName(UPLOADER), file.getOwner());
		assertNull("The address is used.", file.getUploadSecretHash());
		assertNull(file.getUploadExpiresAt());
		assertContent(content, file.getFile());
		assertEquals("The type follows the name, not the request.", "application/pdf", file.getFile().getContentType());

		for (int n = 0; n < 2; n++) {
			String answer = call(token(ToolGroups.DATA_READ, ToolGroups.DATA_WRITE), UPDATE_OBJECT,
				Map.of("id", id(invoice), "values", Map.of("scan", upload.id())), false);
			assertNotNull(answer);
		}
		HistoryUtils.updateSessionRevision();
		BinaryData scan = (BinaryData) invoice.tValueByName("scan");
		assertContent(content, scan);
		assertEquals("It's an invoice.pdf", scan.getName());
	}

	/** An address takes one file; the second one is refused and changes nothing. */
	public void testSecondUseIsRefused() throws Exception {
		Upload upload = prepare("first.txt");
		byte[] first = content(10);
		assertEquals(OK, post(upload, first).statusCode());

		assertUnknown(put(upload, content(20)));

		assertContent(first, file(upload).getFile());
	}

	/** Two uploads to one address, both accepted before either is stored: one wins. */
	public void testParallelUploads() throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			for (int round = 0; round < 10; round++) {
				Upload upload = prepare("parallel.txt");
				byte[][] contents = { content(1000 + round), content(2000 + round) };
				CyclicBarrier barrier = new CyclicBarrier(2);
				List<Future<RawResponse>> responses = new ArrayList<>();
				for (byte[] content : contents) {
					responses.add(executor.submit(() -> {
						try (RawRequest request = new RawRequest(upload, content.length)) {
							request.awaitContinue();
							barrier.await(30, TimeUnit.SECONDS);
							request.send(content);
							return request.response();
						}
					}));
				}
				RawResponse one = responses.get(0).get(60, TimeUnit.SECONDS);
				RawResponse other = responses.get(1).get(60, TimeUnit.SECONDS);

				assertEquals("One is stored, the other refused.", Set.of(OK, NOT_FOUND),
					Set.of(one.status(), other.status()));
				int winner = one.status() == OK ? 0 : 1;
				assertEquals("Refused like a used address.", put(upload, contents[0]).body(),
					(winner == 0 ? other : one).body());
				assertContent(contents[winner], file(upload).getFile());
			}
		} finally {
			executor.shutdownNow();
		}
	}

	/** Unknown, expired, used, and of an account that may not log in: one and the same answer. */
	public void testInvalidAddresses() throws Exception {
		Upload used = prepare("used.txt");
		assertEquals(OK, put(used, content(1)).statusCode());

		Upload addressExpired = prepare("address.txt");
		change(addressExpired, file -> file.setUploadExpiresAt(new Date(System.currentTimeMillis() - 1)));

		Upload fileExpired = prepare("file.txt");
		change(fileExpired, file -> file.setExpiresAt(new Date(System.currentTimeMillis() - 1)));

		Upload locked = prepare("locked.txt");
		String unknown = used.address().substring(0, used.address().length() - 3) + "abc";
		_secrets.add(secret(unknown));

		setLocked(true);
		try {
			String expected = refusedBeforeBody(used.address());
			for (String address : List.of(addressExpired.address(), fileExpired.address(), locked.address(), unknown,
				_base + CONTEXT_PATH + FileUploads.ENDPOINT,
				_base + CONTEXT_PATH + FileUploads.ENDPOINT + "/",
				_base + CONTEXT_PATH + FileUploads.ENDPOINT + "/x",
				used.address() + "/more")) {
				assertEquals(expected, refusedBeforeBody(address));
			}
		} finally {
			setLocked(false);
		}
		assertNull(file(addressExpired).getFile());
		assertNull(file(locked).getFile());

		assertEquals("The address of the account that may log in again.", OK,
			put(locked, content(1)).statusCode());
	}

	/** The address of an account that does not exist any more. */
	public void testDeletedOwner() throws Exception {
		String login = "leaver";
		inTransaction(() -> Person.create(kb(), login, null));
		Upload upload = prepare(login, "leaver.txt");
		inTransaction(() -> Person.byName(login).tDelete());

		assertUnknown(put(upload, content(1)));
	}

	/** A file of exactly the limit is stored, a larger one is not, and the address stays usable. */
	public void testTooLarge() throws Exception {
		Upload upload = prepare("large.bin");

		try (RawRequest announced = new RawRequest(upload, LIMIT + 1)) {
			RawResponse refusal = announced.response();
			assertEquals("Refused by the header, without asking for the body.", TOO_LARGE, refusal.status());
			assertTooLarge(refusal.body());
		}
		assertNull(file(upload).getFile());

		HttpResponse<String> unannounced = send(request(upload.address())
			.PUT(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(content(LIMIT + 1)))));
		assertEquals(TOO_LARGE, unannounced.statusCode());
		assertTooLarge(unannounced.body());
		assertNull(file(upload).getFile());

		byte[] content = content(LIMIT);
		HttpResponse<String> stored = send(request(upload.address())
			.PUT(BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(content))));
		assertEquals(stored.body(), OK, stored.statusCode());
		assertContent(content, file(upload).getFile());
	}

	private static void assertTooLarge(String message) {
		assertTrue("Names the limit: " + message, message.contains("(" + LIMIT + " bytes)"));
		assertTrue("Says that the address can be used: " + message, message.contains("can still be used"));
	}

	/** A body that ends early is not stored, and the address stays usable. */
	public void testIncompleteFile() throws Exception {
		Upload upload = prepare("short.bin");
		try (RawRequest request = new RawRequest(upload, 1000)) {
			request.awaitContinue();
			request.send(content(10));
			request.endOutput();
			RawResponse refusal = request.response();
			assertEquals(400, refusal.status());
			assertTrue(refusal.body(), refusal.body().contains("can still be used"));
		}
		try (RawRequest request = new RawRequest(upload, 1000)) {
			request.awaitContinue();
			request.send(content(10));
			// The connection breaks.
		}
		assertNull(file(upload).getFile());

		byte[] content = content(1000);
		assertEquals(OK, put(upload, content).statusCode());
		assertContent(content, file(upload).getFile());
	}

	/** The address may expire during the upload, the file may not. */
	public void testExpiryDuringUpload() throws Exception {
		Upload slow = prepare("slow.txt");
		try (RawRequest request = new RawRequest(slow, 10)) {
			request.awaitContinue();
			change(slow, file -> file.setUploadExpiresAt(new Date(System.currentTimeMillis() - 1)));
			request.send(content(10));
			assertEquals(OK, request.response().status());
		}

		Upload tooSlow = prepare("too-slow.txt");
		try (RawRequest request = new RawRequest(tooSlow, 10)) {
			request.awaitContinue();
			change(tooSlow, file -> file.setExpiresAt(new Date(System.currentTimeMillis() - 1)));
			request.send(content(10));
			assertEquals(NOT_FOUND, request.response().status());
		}
	}

	/** Expired files are deleted with the next call, all others stay. */
	public void testExpiredFilesAreDeleted() throws Exception {
		Upload expired = prepare("expired.txt");
		assertEquals(OK, put(expired, content(1)).statusCode());
		Upload waiting = prepare("waiting.txt");
		Upload stored = prepare("stored.txt");
		assertEquals(OK, put(stored, content(1)).statusCode());
		AgentFile expiredFile = file(expired);
		change(expired, file -> file.setExpiresAt(new Date(System.currentTimeMillis() - 1)));

		prepare("next.txt");

		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (isAlive(expiredFile) && System.nanoTime() < deadline) {
			Thread.sleep(50);
		}
		assertFalse("The expired file is deleted.", isAlive(expiredFile));
		assertTrue(isAlive(file(waiting)));
		assertTrue(isAlive(file(stored)));
	}

	private static boolean isAlive(AgentFile file) {
		HistoryUtils.updateSessionRevision();
		return file.tValid();
	}

	/** A file is sent with PUT or POST only, and not in a form. */
	public void testOtherRequests() throws Exception {
		Upload upload = prepare("methods.txt");
		for (String method : List.of("GET", "HEAD", "DELETE", "OPTIONS", "PATCH", "TRACE", "FOO")) {
			HttpResponse<String> response =
				send(request(upload.address()).header("Origin", "https://evil.example.org")
					.method(method, BodyPublishers.noBody()));
			assertEquals(method, 405, response.statusCode());
			assertEquals(FileUploadServlet.ALLOWED_METHODS,
				response.headers().firstValue(FileUploadServlet.ALLOW_HEADER).orElse(null));
			assertPlainAnswer(response);
		}
		HttpResponse<String> form = send(request(upload.address())
			.setHeader("Content-Type", "multipart/form-data; boundary=x").POST(BodyPublishers.ofString("--x--")));
		assertEquals(415, form.statusCode());

		assertEquals(OK, put(upload, content(1)).statusCode());
	}

	/** Without the group of changing data, the tool is neither listed nor callable. */
	public void testToolNeedsDataWrite() {
		assertTrue(tools(token(ToolGroups.DATA_WRITE)).contains(PREPARE_UPLOAD));

		String reader = token(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.SCRIPT);
		assertFalse(tools(reader).contains(PREPARE_UPLOAD));
		assertToolRefused(reader);
	}

	/** A role that is granted the tool by its name, and not its group, has it and no other tool of the group. */
	public void testGrantByName() throws Exception {
		// Issued while the group is granted.
		String token = tokenOf(ANNA, ToolGroups.DATA_READ, ToolGroups.DATA_WRITE);
		String other = tokenOf(BEN, ToolGroups.DATA_READ, ToolGroups.DATA_WRITE);
		RoleAccess role = newRole();
		ToolAccessPolicy policy = AiToolAccessService.savedPolicy();
		policy.getAllUsers().getGroups().removeIf(entry -> ToolGroups.DATA_WRITE.equals(entry.getName()));
		applyPolicy(policy, role);
		assertFalse("Precondition: the group is not granted.", tools(token).contains(PREPARE_UPLOAD));
		assertToolRefused(token);

		PolicyItems.add(role.getGrants(), uploadTool());
		applyPolicy(policy, role);

		Set<String> tools = tools(token);
		assertTrue(tools.toString(), tools.contains(PREPARE_UPLOAD));
		assertFalse(tools.toString(), tools.contains(UPDATE_OBJECT));
		prepareWith(token, "granted.txt");
		assertFalse("Another account is not granted it.", tools(other).contains(PREPARE_UPLOAD));
	}

	/** A role that is denied the tool by its name does not have it, although its group is granted. */
	public void testDenyByName() throws Exception {
		RoleAccess role = newRole();
		ToolAccessPolicy policy = AiToolAccessService.savedPolicy();
		applyPolicy(policy, role);
		String token = tokenOf(ANNA, ToolGroups.DATA_READ, ToolGroups.DATA_WRITE);
		assertTrue("Precondition: the group is granted.", tools(token).contains(PREPARE_UPLOAD));
		prepare(ANNA, "before.txt");

		PolicyItems.add(role.getDenies(), uploadTool());
		applyPolicy(policy, role);

		Set<String> tools = tools(token);
		assertFalse(tools.toString(), tools.contains(PREPARE_UPLOAD));
		assertTrue(tools.toString(), tools.contains(UPDATE_OBJECT));
		assertToolRefused(token);
		prepare(BEN, "other.txt");
	}

	/** Permissions naming the tool of the endpoint. */
	private static ToolPermissions uploadTool() {
		return PolicyItems.tools(FileUploadTool.PREPARE_UPLOAD);
	}

	/** The access of the role {@link #ANNA} has and {@link #BEN} has not. */
	private static RoleAccess newRole() {
		RoleAccess result = TypedConfiguration.newConfigItem(RoleAccess.class);
		result.setName(PARTNER_ROLE);
		return result;
	}

	/** Puts the given role into the policy in effect, which {@link #tearDown()} replaces. */
	private static void applyPolicy(ToolAccessPolicy policy, RoleAccess role) throws Exception {
		policy.getToolAccess().put(role.getName(), role);
		ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);
	}

	/** Calls the tool with a client that does not care whether it is listed. */
	private void assertToolRefused(String token) {
		int before = files().size();
		McpSchema.Tool unlisted = McpSchema.Tool.builder(PREPARE_UPLOAD, Map.of()).build();
		McpSchema.CallToolResult refusal =
			client(token).tool(unlisted).arguments(Map.of(FILE_NAME_ARGUMENT, "refused.txt")).call();
		assertEquals(refusal.toString(), Boolean.TRUE, refusal.isError());
		assertEquals(before, files().size());
	}

	/** The agents of the application do not have the tool. */
	public void testToolIsNoToolOfTheApplication() {
		assertNull(ToolRegistryService.getInstance().getTool(FileUploadTool.PREPARE_UPLOAD));
		for (Tool tool : ToolRegistryService.getInstance().getTools()) {
			assertFalse(FileUploadTool.PREPARE_UPLOAD.equals(tool.name()));
		}
	}

	/** A name that names no file creates none. */
	public void testInvalidFileName() {
		int before = files().size();
		call(token(ToolGroups.DATA_WRITE), PREPARE_UPLOAD, Map.of(FILE_NAME_ARGUMENT, "dir/"), true);
		assertEquals(before, files().size());
	}

	/** What the model gets of {@link #PREPARE_UPLOAD}. */
	private record Upload(String answer, String id, String address) {

		String secret() {
			return SecDemoMcpFileUploadTest.secret(address);
		}
	}

	private static String secret(String address) {
		return address.substring(address.lastIndexOf('/') + 1);
	}

	private Upload prepare(String fileName) {
		return prepare(UPLOADER, fileName);
	}

	private Upload prepare(String login, String fileName) {
		return prepareWith(tokenOf(login, ToolGroups.DATA_WRITE), fileName);
	}

	private Upload prepareWith(String token, String fileName) {
		String answer = call(token, PREPARE_UPLOAD, Map.of(FILE_NAME_ARGUMENT, fileName), false);
		Matcher command = COMMAND.matcher(answer);
		assertTrue("The answer has a command.", command.find());
		Matcher id = ID.matcher(answer);
		assertTrue("The answer has an id.", id.find());
		Upload result = new Upload(answer, id.group(), command.group(2));
		_secrets.add(result.secret());
		return result;
	}

	private static String token(String... groups) {
		return tokenOf(UPLOADER, groups);
	}

	private static String tokenOf(String login, String... groups) {
		return AccessTokens.create(Person.byName(login), "File upload", null,
			Arrays.stream(groups).map(AgentEndpointPermissions::permissionName).toList(), null).plain();
	}

	private McpSyncClient client(String token) {
		return McpClient.sync(HttpClientMcpTransport.builder(_base + CONTEXT_PATH + MCPServerService.MCP_ENDPOINT)
			.requestCustomizer(McpHttpRequestCustomizer
				.fromSync((request, headers, context) -> headers.set(AUTHORIZATION_HEADER, BEARER_PREFIX + token)))
			.build()).build();
	}

	private Set<String> tools(String token) {
		return client(token).tools().list().tools().stream().map(tool -> tool.name())
			.collect(Collectors.toSet());
	}

	/** Calls a tool and returns the text of its answer. */
	private String call(String token, String tool, Map<String, Object> arguments, boolean refused) {
		var result = client(token).tool(tool).arguments(arguments).call();
		StringBuilder text = new StringBuilder();
		result.content().forEach(content -> {
			if (content instanceof McpSchema.TextContent part) {
				text.append(part.text());
			}
		});
		assertEquals(refused ? "Refusal expected." : text.toString(), refused, Boolean.TRUE.equals(result.isError()));
		return text.toString();
	}

	private static HttpRequest.Builder request(String address) {
		return HttpRequest.newBuilder(URI.create(address)).header("Content-Type", "text/html");
	}

	private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
		return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
	}

	private static HttpResponse<String> put(Upload upload, byte[] content) throws Exception {
		return send(request(upload.address()).PUT(BodyPublishers.ofByteArray(content)));
	}

	private static HttpResponse<String> post(Upload upload, byte[] content) throws Exception {
		return send(request(upload.address()).POST(BodyPublishers.ofByteArray(content)));
	}

	private static void assertUnknown(HttpResponse<String> response) {
		assertEquals(NOT_FOUND, response.statusCode());
		assertPlainAnswer(response);
	}

	/** Neither stored by a cache, nor opening a session, nor readable for a foreign page. */
	private static void assertPlainAnswer(HttpResponse<String> response) {
		assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(null));
		assertFalse(response.headers().firstValue("Set-Cookie").isPresent());
		assertFalse(response.headers().firstValue("Access-Control-Allow-Origin").isPresent());
	}

	/**
	 * The refusal of an upload to the given address, which must come without asking for the body.
	 */
	private String refusedBeforeBody(String address) throws Exception {
		try (RawRequest request = new RawRequest(address, 10)) {
			RawResponse response = request.response();
			assertEquals(NOT_FOUND, response.status());
			return response.body();
		}
	}

	private record RawResponse(int status, String body) {
		// Pure data.
	}

	/**
	 * An upload that sends its body when told to. With <code>Expect: 100-continue</code>, the server
	 * asks for the body when the servlet starts reading it, i.e. after it accepted the address.
	 */
	private final class RawRequest implements AutoCloseable {

		private final Socket _socket;

		RawRequest(Upload upload, int length) throws IOException {
			this(upload.address(), length);
		}

		RawRequest(String address, int length) throws IOException {
			_socket = new Socket(InetAddress.getLoopbackAddress(), _port);
			_socket.setSoTimeout(30_000);
			send(("PUT " + URI.create(address).getPath() + " HTTP/1.1\r\n"
				+ "Host: localhost\r\n"
				+ "Content-Length: " + length + "\r\n"
				+ "Expect: 100-continue\r\n"
				+ "Connection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
		}

		void awaitContinue() throws IOException {
			String head = head();
			assertTrue("The address is accepted: " + head, head.startsWith("HTTP/1.1 100 "));
		}

		void send(byte[] data) throws IOException {
			OutputStream out = _socket.getOutputStream();
			out.write(data);
			out.flush();
		}

		void endOutput() throws IOException {
			_socket.shutdownOutput();
		}

		RawResponse response() throws IOException {
			String head = head();
			Matcher length =
				Pattern.compile("^Content-Length: (\\d+)", Pattern.CASE_INSENSITIVE | Pattern.MULTILINE).matcher(head);
			assertTrue(head, length.find());
			byte[] body = _socket.getInputStream().readNBytes(Integer.parseInt(length.group(1)));
			return new RawResponse(Integer.parseInt(head.split(" ")[1]), new String(body, StandardCharsets.UTF_8));
		}

		private String head() throws IOException {
			InputStream in = _socket.getInputStream();
			StringBuilder result = new StringBuilder();
			while (result.length() < 4 || !"\r\n\r\n".contentEquals(result.subSequence(result.length() - 4, result.length()))) {
				int next = in.read();
				assertTrue("The connection was closed after: " + result, next >= 0);
				result.append((char) next);
			}
			return result.toString();
		}

		@Override
		public void close() throws IOException {
			_socket.close();
		}
	}

	private static byte[] content(int size) {
		byte[] result = new byte[size];
		new Random(size).nextBytes(result);
		return result;
	}

	private static void assertContent(byte[] expected, BinaryDataSource source) throws IOException {
		assertNotNull("There is a file.", source);
		BinaryData actual = source.toData();
		assertEquals(expected.length, actual.getSize());
		assertTrue(Arrays.equals(expected, StreamUtilities.readStreamContents(actual)));
	}

	private static Set<String> temporaryFiles() {
		return Set.of(Settings.getInstance().getTempDir().list((dir, name) -> name.startsWith("FileBasedBinaryData")));
	}

	private static Collection<?> files() {
		HistoryUtils.updateSessionRevision();
		return kb().getAllKnowledgeObjects(AgentFile.TABLE_NAME);
	}

	private static AgentFile file(Upload upload) {
		HistoryUtils.updateSessionRevision();
		for (var item : kb().getAllKnowledgeObjects(AgentFile.TABLE_NAME)) {
			AgentFile file = item.getWrapper();
			if (id(file).equals(upload.id())) {
				return file;
			}
		}
		throw new AssertionError("No file " + upload.id());
	}

	private static String id(TLObject object) {
		return ReadFilter.idOf(object);
	}

	private static void change(Upload upload, Consumer<AgentFile> change) {
		AgentFile file = file(upload);
		inTransaction(() -> change.accept(file));
	}

	private static void setLocked(boolean locked) {
		inTransaction(() -> Person.byName(UPLOADER).setLocked(locked));
	}

	private static void ensureUploader() {
		if (Person.byName(UPLOADER) == null) {
			inTransaction(() -> Person.create(kb(), UPLOADER, null));
			inTransaction(() -> Group.getGroupByName(ACCOUNTING_GROUP).addMember(Person.byName(UPLOADER)));
		}
	}

	private static TLObject newInvoice() {
		TLObject[] result = new TLObject[1];
		inTransaction(() -> {
			TLObject line = create("demo.events:InvoiceLine");
			line.tUpdateByName("description", "Catering");
			TLObject invoice = create("demo.events:Invoice");
			invoice.tUpdateByName("invoiceNumber", "Upload 1");
			invoice.tUpdateByName("invoiceDate", new Date());
			invoice.tUpdateByName("direction", TLModelUtil.findPart("demo.events:InvoiceDirection#INCOMING"));
			invoice.tUpdateByName("lines", List.of(line));
			result[0] = invoice;
		});
		return result[0];
	}

	private static TLObject create(String type) {
		return ModelService.getInstance().getFactory()
			.createObject((TLClass) TLModelUtil.findType(type));
	}

	private static void inTransaction(Runnable change) {
		HistoryUtils.updateSessionRevision();
		try (Transaction tx = kb().beginTransaction()) {
			change.run();
			tx.commit();
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/** Sets the limit of an upload and returns the one before. */
	private static long limit(long limit) {
		UploadConfig config = ApplicationConfig.getInstance().getConfig(UploadConfig.class);
		long before = config.getMaxUploadSize();
		config.update(config.descriptor().getProperty(UploadConfig.MAX_UPLOAD_SIZE), Long.valueOf(limit));
		return before;
	}

	/** Gives access to the life cycle of the service. */
	private static final class TestedService extends MCPServerService {

		TestedService(Config<?> config) {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		}

		void start() {
			startUp();
		}

		void stop() {
			shutDown();
		}
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoMcpFileUploadTest.class, AccessTokenPermissions.Module.INSTANCE,
			OAuthAuthorizationServer.Module.INSTANCE, SchedulerService.Module.INSTANCE,
			MimeTypesModule.Module.INSTANCE);
	}

}
