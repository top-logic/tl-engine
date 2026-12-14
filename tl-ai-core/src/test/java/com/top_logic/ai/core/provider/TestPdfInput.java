/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.pdf.FixturePdf;
import com.top_logic.ai.core.pdf.PdfPageText;
import com.top_logic.ai.core.pdf.PdfPages;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.anthropic.AnthropicProviderConfig;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsRequestBuilder;
import com.top_logic.ai.core.provider.openai.OpenAICompatibleProviderConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;

import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests the {@link LLMProviderConfig.Config#getPdfInput() PDF input} of the providers: what a
 * request with a PDF looks like when it reaches the server.
 */
public class TestPdfInput extends TestCase {

	private static final String MODEL = "test-model";

	private static final String TEXT_ONLY_MODEL = "text-only-model";

	private static final String CHAT_COMPLETIONS_STREAM = ""
		+ "data: {\"id\":\"chatcmpl-01\",\"model\":\"test-model\","
		+ "\"choices\":[{\"index\":0,\"delta\":{\"content\":\"Read.\"},\"finish_reason\":null}]}\n\n"
		+ "data: {\"id\":\"chatcmpl-01\",\"model\":\"test-model\","
		+ "\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}],"
		+ "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5}}\n\n"
		+ "data: [DONE]\n\n";

	private static final String ANTHROPIC_STREAM = ""
		+ "event: message_start\n"
		+ "data: {\"type\":\"message_start\",\"message\":{\"id\":\"msg_1\",\"type\":\"message\","
		+ "\"role\":\"assistant\",\"model\":\"test-model\","
		+ "\"usage\":{\"input_tokens\":10,\"output_tokens\":0}}}\n\n"
		+ "event: content_block_start\n"
		+ "data: {\"type\":\"content_block_start\",\"index\":0,\"content_block\":{\"type\":\"text\"}}\n\n"
		+ "event: content_block_delta\n"
		+ "data: {\"type\":\"content_block_delta\",\"index\":0,"
		+ "\"delta\":{\"type\":\"text_delta\",\"text\":\"Read.\"}}\n\n"
		+ "event: content_block_stop\n"
		+ "data: {\"type\":\"content_block_stop\",\"index\":0}\n\n"
		+ "event: message_delta\n"
		+ "data: {\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"},"
		+ "\"usage\":{\"output_tokens\":5}}\n\n"
		+ "event: message_stop\n"
		+ "data: {\"type\":\"message_stop\"}\n\n";

	private static final String RESULT_TEXT = "PDF content of \"report.pdf\".";

	private HttpServer _server;

	private final List<Map<String, Object>> _bodies = new ArrayList<>();

	private LLMProviderService _service;

	/**
	 * Parsing provider configurations resolves their nested configuration types through the
	 * <code>TypeIndex</code>, which needs the module system running.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestPdfInput.class)));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		_server.stop(0);
		if (_service != null) {
			LLMProviderServiceFixture.stop(_service);
			_service = null;
		}
		super.tearDown();
	}

	private void handle(HttpExchange exchange) throws IOException {
		String json = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		synchronized (_bodies) {
			_bodies.add(map(JsonUtil.parseJsonValue(json)));
		}
		String stream = exchange.getRequestURI().getPath().endsWith("/chat/completions")
			? CHAT_COMPLETIONS_STREAM
			: ANTHROPIC_STREAM;
		byte[] body = stream.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
		exchange.sendResponseHeaders(200, body.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(body);
		}
	}

	/**
	 * Without setting, the properties are unset, and the API of the provider decides.
	 */
	public void testDefaults() throws Exception {
		LLMProviderConfig.Config chatCompletions = chatCompletionsConfig("");
		assertNull(chatCompletions.getPdfInput());
		assertEquals(PdfPages.Options.DEFAULT_MAX_PAGES, chatCompletions.getPdfMaxPages());
		assertEquals(PdfInput.CONVERT, streaming(instantiate(chatCompletions)).pdfInput());

		LLMProviderConfig.Config anthropic = anthropicConfig("");
		assertNull(anthropic.getPdfInput());
		assertEquals(PdfInput.FILE, streaming(instantiate(anthropic)).pdfInput());
	}

	/**
	 * The setting is parsed by its external name and overrides the default of the API.
	 */
	public void testSetting() throws Exception {
		LLMProviderConfig.Config chatCompletions = chatCompletionsConfig("pdf-input='file' pdf-max-pages='5'");
		assertEquals(PdfInput.FILE, chatCompletions.getPdfInput());
		assertEquals(5, chatCompletions.getPdfMaxPages());
		assertEquals(PdfInput.FILE, streaming(instantiate(chatCompletions)).pdfInput());

		LLMProviderConfig.Config anthropic = anthropicConfig("pdf-input='convert'");
		assertEquals(PdfInput.CONVERT, anthropic.getPdfInput());
		assertEquals(PdfInput.CONVERT, streaming(instantiate(anthropic)).pdfInput());
	}

	/**
	 * A value that names no way is refused.
	 */
	public void testUnknownSetting() {
		try {
			chatCompletionsConfig("pdf-input='pages'");
			fail("An unknown PDF input must be refused.");
		} catch (ConfigurationException | RuntimeException ex) {
			// Expected.
		}
	}

	/**
	 * Chat Completions converts a PDF of a user message by default: page text and page image in
	 * place of the PDF, no file part and no note.
	 */
	public void testChatCompletionsConvertsUserMessage() throws Exception {
		stream(chatCompletionsConfig(""), List.of(user(new TextContent("Read this."), pdf(2))));

		List<Object> parts = contentOfLast("user");
		assertEquals(List.of("text", "text", "image_url", "text", "image_url"), types(parts));
		assertEquals("Read this.", text(parts.get(0)));
		assertTrue(text(parts.get(1)).startsWith(PdfPageText.pageMarker(1, 2)));
		assertTrue(text(parts.get(1)).contains("Page one"));
		assertTrue(text(parts.get(3)).startsWith(PdfPageText.pageMarker(2, 2)));
		assertTrue(url(parts.get(2)).startsWith("data:image/png;base64,"));
		assertNoNote();
	}

	/**
	 * Chat Completions converts a PDF a tool returned by default: the tool message keeps the result
	 * text, the pages follow in a user message.
	 */
	public void testChatCompletionsConvertsToolResult() throws Exception {
		stream(chatCompletionsConfig(""), toolConversation(pdf(2)));

		List<Object> messages = list(last().get("messages"));
		int toolIndex = indexOfRole(messages, "tool");
		Map<String, Object> tool = map(messages.get(toolIndex));
		assertEquals(RESULT_TEXT, tool.get("content"));

		Map<String, Object> followUp = map(messages.get(toolIndex + 1));
		assertEquals("user", followUp.get("role"));
		List<Object> parts = list(followUp.get("content"));
		assertEquals(List.of("text", "text", "image_url", "text", "image_url"), types(parts));
		assertTrue(text(parts.get(0)).contains("readFile"));
		assertTrue(text(parts.get(1)).startsWith(PdfPageText.pageMarker(1, 2)));
		assertNoNote();
	}

	/**
	 * With {@link PdfInput#FILE}, Chat Completions sends a PDF of a user message as file part.
	 */
	public void testChatCompletionsFileInUserMessage() throws Exception {
		PdfContent pdf = pdf(1);
		stream(chatCompletionsConfig("pdf-input='file'"), List.of(user(new TextContent("Read this."), pdf)));

		List<Object> parts = contentOfLast("user");
		assertEquals(List.of("text", ChatCompletionsRequestBuilder.TYPE_FILE), types(parts));
		assertFilePart(pdf, parts.get(1));
	}

	/**
	 * With {@link PdfInput#FILE}, Chat Completions sends a PDF a tool returned as file part of the
	 * user message following the tool message.
	 */
	public void testChatCompletionsFileInToolResult() throws Exception {
		PdfContent pdf = pdf(1);
		stream(chatCompletionsConfig("pdf-input='file'"), toolConversation(pdf));

		List<Object> messages = list(last().get("messages"));
		int toolIndex = indexOfRole(messages, "tool");
		assertEquals(RESULT_TEXT, map(messages.get(toolIndex)).get("content"));
		List<Object> parts = list(map(messages.get(toolIndex + 1)).get("content"));
		assertEquals(List.of("text", ChatCompletionsRequestBuilder.TYPE_FILE), types(parts));
		assertFilePart(pdf, parts.get(1));
	}

	/**
	 * Anthropic sends the PDF as document by default.
	 */
	public void testAnthropicSendsDocument() throws Exception {
		PdfContent pdf = pdf(1);
		stream(anthropicConfig(""), List.of(user(new TextContent("Read this."), pdf)));

		List<Object> blocks = contentOfLast("user");
		assertEquals(List.of("text", "document"), types(blocks));
		assertEquals(pdf.data(), map(map(blocks.get(1)).get("source")).get("data"));
	}

	/**
	 * With {@link PdfInput#CONVERT}, Anthropic gets text and image blocks instead of the document,
	 * also nested in a tool result.
	 */
	public void testAnthropicConverts() throws Exception {
		List<Message> conversation = new ArrayList<>(toolConversation(pdf(2)));
		conversation.set(0, user(new TextContent("Read this."), pdf(1)));
		stream(anthropicConfig("pdf-input='convert'"), conversation);

		List<Object> messages = list(last().get("messages"));
		List<Object> userBlocks = list(map(messages.get(0)).get("content"));
		assertEquals(List.of("text", "text", "image"), types(userBlocks));
		assertTrue(text(userBlocks.get(1)).startsWith(PdfPageText.pageMarker(1, 1)));

		Map<String, Object> toolResult = null;
		for (Object message : messages) {
			Object content = map(message).get("content");
			if (content instanceof List<?> blocks) {
				for (Object block : blocks) {
					if ("tool_result".equals(map(block).get("type"))) {
						toolResult = map(block);
					}
				}
			}
		}
		assertNotNull("The tool result is sent.", toolResult);
		List<Object> nested = list(toolResult.get("content"));
		assertEquals(List.of("text", "text", "image", "text", "image"), types(nested));
		assertEquals(RESULT_TEXT, text(nested.get(0)));
		assertTrue(text(nested.get(3)).startsWith(PdfPageText.pageMarker(2, 2)));
	}

	/**
	 * The configured page limit reaches the conversion: a PDF with more pages is cut with a closing
	 * note.
	 */
	public void testMaxPages() throws Exception {
		stream(chatCompletionsConfig("pdf-max-pages='2'"), List.of(user(new TextContent("Read this."), pdf(3))));

		List<Object> parts = contentOfLast("user");
		assertEquals(List.of("text", "text", "image_url", "text", "image_url", "text"), types(parts));
		assertTrue(text(parts.get(1)).startsWith(PdfPageText.pageMarker(1, 3)));
		assertTrue(text(parts.get(3)).startsWith(PdfPageText.pageMarker(2, 3)));
		assertEquals("[This PDF has 3 pages. Only pages 1 to 2 are shown.]", text(parts.get(5)));
	}

	/**
	 * A model the catalog knows to read no images gets the text of the pages only.
	 */
	public void testModelWithoutImages() throws Exception {
		LLMProviderConfig.Config provider = chatCompletionsConfig("", TEXT_ONLY_MODEL);
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestPdfInput.class),
			serviceConfig(provider, TEXT_ONLY_MODEL));

		LLMProvider llm = TestResources.closeAfterTest(
			_service.buildProvider(ModelRef.of(provider.getName(), TEXT_ONLY_MODEL)));
		llm.stream(request(TEXT_ONLY_MODEL, List.of(user(new TextContent("Read this."), pdf(2)))), event -> {
			// Not observed.
		});

		// Text only: this API takes the content of such a user message as one string.
		List<Object> messages = list(last().get("messages"));
		String content = (String) map(messages.get(indexOfRole(messages, "user"))).get("content");
		assertTrue(content, content.startsWith("Read this."));
		assertTrue(content, content.contains(PdfPageText.pageMarker(1, 2)));
		assertTrue(content, content.contains(PdfPageText.pageMarker(2, 2)));
		assertFalse("No image is sent: " + last(), last().toString().contains("image_url"));
	}

	/**
	 * The service keeps a conversion for the providers it hands out: the second provider finds the
	 * PDF the first one converted.
	 */
	public void testTheServiceKeepsConversions() throws Exception {
		LLMProviderConfig.Config provider = chatCompletionsConfig("", TEXT_ONLY_MODEL);
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestPdfInput.class),
			serviceConfig(provider, TEXT_ONLY_MODEL));

		PdfContent pdf = pdf(2);
		streamThroughService(provider, pdf);
		assertEquals(1, _service.pdfPages().cacheSize());
		long chars = _service.pdfPages().cacheChars();
		assertTrue(chars > 0);

		streamThroughService(provider, pdf);
		assertEquals(1, _service.pdfPages().cacheSize());
		assertEquals(chars, _service.pdfPages().cacheChars());
	}

	/**
	 * With a cache size of 0, the service keeps no conversion; the PDF is converted all the same.
	 */
	public void testACacheSizeOfZeroKeepsNothing() throws Exception {
		LLMProviderConfig.Config provider = chatCompletionsConfig("", TEXT_ONLY_MODEL);
		LLMProviderService.Config<?> config = serviceConfig(provider, TEXT_ONLY_MODEL);
		set(config, LLMProviderService.Config.PDF_CACHE_SIZE, Integer.valueOf(0));
		_service = LLMProviderServiceFixture.start(new DefaultInstantiationContext(TestPdfInput.class), config);

		streamThroughService(provider, pdf(2));

		assertEquals(0, _service.pdfPages().cacheSize());
		assertTrue(last().toString(), last().toString().contains(PdfPageText.pageMarker(1, 2)));
	}

	/** Sends the given PDF through a provider the service built for the text-only model. */
	private void streamThroughService(LLMProviderConfig.Config provider, PdfContent pdf) throws Exception {
		LLMProvider llm = TestResources.closeAfterTest(
			_service.buildProvider(ModelRef.of(provider.getName(), TEXT_ONLY_MODEL)));
		llm.stream(request(TEXT_ONLY_MODEL, List.of(user(new TextContent("Read this."), pdf))), event -> {
			// Not observed.
		});
	}

	/**
	 * The stored conversation is not changed by the conversion.
	 */
	public void testConversationUnchanged() throws Exception {
		PdfContent pdf = pdf(1);
		UserMessage user = user(new TextContent("Read this."), pdf);
		ProviderRequest request = request(MODEL, List.of(user));

		streaming(instantiate(chatCompletionsConfig(""))).stream(request, event -> {
			// Not observed.
		});

		assertSame(user, request.messages().get(0));
		assertEquals(List.of(new TextContent("Read this."), pdf), user.content());
	}

	private void assertFilePart(PdfContent pdf, Object part) {
		Map<String, Object> file = map(map(part).get(ChatCompletionsRequestBuilder.PROPERTY_FILE));
		assertEquals(ChatCompletionsRequestBuilder.PDF_FILENAME, file.get(ChatCompletionsRequestBuilder.PROPERTY_FILENAME));
		assertEquals("data:application/pdf;base64," + pdf.data(),
			file.get(ChatCompletionsRequestBuilder.PROPERTY_FILE_DATA));
	}

	private void assertNoNote() {
		String body = last().toString();
		assertFalse("No note replaces the PDF: " + body, body.contains("cannot be shown"));
		assertFalse("No file part is sent: " + body, body.contains("file_data"));
	}

	private void stream(LLMProviderConfig.Config config, List<Message> messages) throws Exception {
		LLMProvider provider = TestResources.closeAfterTest(instantiate(config));
		provider.stream(request(MODEL, messages), event -> {
			// Not observed.
		});
	}

	private static ProviderRequest request(String model, List<Message> messages) {
		return new ProviderRequest(model, "You read documents.", messages, List.of(), 1024);
	}

	private static List<Message> toolConversation(PdfContent pdf) {
		UserMessage user = user(new TextContent("Read the report."));
		AssistantMessage assistant = new AssistantMessage("a1", Instant.now(),
			List.of(new ToolCall("call_1", "readFile", "{}")), TokenUsage.EMPTY, "tool_use");
		ToolResultMessage result = new ToolResultMessage("r1", Instant.now(), "call_1", "readFile",
			new ToolState.Completed(RESULT_TEXT, Instant.now(), Instant.now(), false, null, -1,
				List.of(new TextContent(RESULT_TEXT), pdf)));
		return List.of(user, assistant, result);
	}

	private static UserMessage user(ContentPart... parts) {
		return new UserMessage("u-" + parts.length, Instant.now(), List.of(parts));
	}

	private static PdfContent pdf(int pages) throws IOException {
		String[] names = { "one", "two", "three" };
		byte[] data = FixturePdf.of(pages,
			page -> "Page " + names[page - 1] + " of the report with enough text to count as text.");
		return new PdfContent(Base64.getEncoder().encodeToString(data), null);
	}

	private Map<String, Object> last() {
		synchronized (_bodies) {
			assertFalse("A request reached the server.", _bodies.isEmpty());
			return _bodies.get(_bodies.size() - 1);
		}
	}

	/** The content of the last message of the given role in the last request. */
	private List<Object> contentOfLast(String role) {
		List<Object> messages = list(last().get("messages"));
		for (int index = messages.size() - 1; index >= 0; index--) {
			Map<String, Object> message = map(messages.get(index));
			if (role.equals(message.get("role"))) {
				return list(message.get("content"));
			}
		}
		fail("No message of role " + role + ".");
		return null;
	}

	private static int indexOfRole(List<Object> messages, String role) {
		for (int index = 0; index < messages.size(); index++) {
			if (role.equals(map(messages.get(index)).get("role"))) {
				return index;
			}
		}
		fail("No message of role " + role + ".");
		return -1;
	}

	private static List<String> types(List<Object> parts) {
		List<String> result = new ArrayList<>();
		for (Object part : parts) {
			result.add((String) map(part).get("type"));
		}
		return result;
	}

	private static String text(Object part) {
		return (String) map(part).get("text");
	}

	private static String url(Object part) {
		return (String) map(map(part).get(ChatCompletionsRequestBuilder.PROPERTY_IMAGE_URL))
			.get(ChatCompletionsRequestBuilder.PROPERTY_URL);
	}

	private static AbstractStreamingProvider streaming(LLMProvider provider) {
		return (AbstractStreamingProvider) TestResources.closeAfterTest(provider);
	}

	private static LLMProvider instantiate(LLMProviderConfig.Config config) throws ConfigurationException {
		return ((LLMProviderConfig) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config))
			.createProvider();
	}

	private LLMProviderConfig.Config chatCompletionsConfig(String attributes) throws ConfigurationException {
		return chatCompletionsConfig(attributes, MODEL);
	}

	private LLMProviderConfig.Config chatCompletionsConfig(String attributes, String model)
			throws ConfigurationException {
		return parse(OpenAICompatibleProviderConfig.Config.class, OpenAICompatibleProviderConfig.class,
			"chat", attributes + " models='" + model + "'",
			FixedSecretSource.element(OpenAICompatibleProviderConfig.Config.API_KEY, "key"));
	}

	private LLMProviderConfig.Config anthropicConfig(String attributes) throws ConfigurationException {
		return parse(AnthropicProviderConfig.Config.class, AnthropicProviderConfig.class, "anthropic",
			attributes + " models='" + MODEL + "'",
			FixedSecretSource.element(AnthropicProviderConfig.Config.API_KEY, "key"));
	}

	private LLMProviderConfig.Config parse(Class<?> configInterface, Class<?> implementation, String name,
			String attributes, String content) throws ConfigurationException {
		String xml = "<provider xmlns:config='http://www.top-logic.com/ns/config/6.0'"
			+ " config:interface='" + configInterface.getName() + "'"
			+ " class='" + implementation.getName() + "' name='" + name + "'"
			+ " base-url='http://127.0.0.1:" + _server.getAddress().getPort() + "' "
			+ attributes + ">" + content + "</provider>";
		return (LLMProviderConfig.Config) TypedConfiguration.parse(CharacterContents.newContent(xml));
	}

	/** A service with the given provider, whose catalog knows the given model to read text only. */
	private static LLMProviderService.Config<?> serviceConfig(LLMProviderConfig.Config provider, String textOnly) {
		@SuppressWarnings("unchecked")
		LLMProviderService.Config<LLMProviderService> result =
			(LLMProviderService.Config<LLMProviderService>) TypedConfiguration.newConfigItem(
				LLMProviderService.Config.class);
		result.getProviders().put(provider.getName(), provider);
		ModelCatalogConfig catalog = TypedConfiguration.newConfigItem(ModelCatalogConfig.class);
		set(catalog, ModelCatalogConfig.FETCH_REMOTE_CATALOG, Boolean.FALSE);
		ModelCatalogEntry.OverrideConfig override =
			TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
		set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, textOnly);
		catalog.getModelOverrides().put(textOnly, override);
		set(result, LLMProviderService.Config.MODEL_CATALOG, catalog);
		return result;
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> map(Object value) {
		assertTrue("Expected a JSON object, got: " + value, value instanceof Map);
		return (Map<String, Object>) value;
	}

	@SuppressWarnings("unchecked")
	private static List<Object> list(Object value) {
		assertTrue("Expected a JSON array, got: " + value, value instanceof List);
		return (List<Object>) value;
	}
}
