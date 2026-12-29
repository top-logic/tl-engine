/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.ai.core.junit.TestResources;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.pdf.FixturePdf;
import com.top_logic.ai.core.pdf.PdfPageText;
import com.top_logic.ai.core.pdf.PdfPages;
import com.top_logic.ai.core.provider.anthropic.AnthropicMessagesProvider;
import com.top_logic.ai.core.provider.bedrock.BedrockConverseProvider;
import com.top_logic.ai.core.provider.chatcompletions.ChatCompletionsProvider;
import com.top_logic.ai.core.provider.openai.OpenAIResponsesProvider;
import com.top_logic.ai.core.provider.vertex.VertexAnthropicProvider;

import de.haumacher.msgbuf.json.JsonUtil;

/**
 * Tests the line with the file name that precedes an attachment in the request of a provider.
 *
 * <p>
 * The requests are built and not sent: each provider under test stops in
 * {@link AbstractStreamingProvider#validateRequest(String)}.
 * </p>
 */
public class TestAttachmentNameLine extends TestCase {

	private static final Instant T0 = Instant.parse("2026-12-17T10:00:00Z");

	private static final String URL = "http://127.0.0.1:1";

	private static final String MODEL = "test-model";

	private static final String SYSTEM = "You read documents.";

	private static final String ANTHROPIC = "anthropic";

	private static final String IMAGE_DATA = "iVBORw0KGgoAAAANSUhEUg==";

	private static final String PDF_DATA = pdfData();

	private static final String PDF_LINE = "Attachment \"offer.pdf\":";

	private static final String IMAGE_LINE = "Attachment \"chart.png\":";

	private static final TextContent QUESTION = new TextContent("Compare them.");

	/** Ends a request that is built. */
	private static final class NotSent extends ProviderException {
		NotSent() {
			super(ProviderException.Kind.INVALID_REQUEST, 0, "Not sent.");
		}
	}

	/** Records the request in the form {@link #buildRequestJson(ProviderRequest)} gets it. */
	private static final class RecordingProvider extends AbstractStreamingProvider {

		private ProviderRequest _sent;

		RecordingProvider() {
			super(FixedCredentials.NONE, URL, defaultHttpClient());
		}

		@Override
		protected String endpointPath(ProviderRequest request) {
			return "/";
		}

		@Override
		protected String buildRequestJson(ProviderRequest request) {
			_sent = request;
			return "{}";
		}

		@Override
		protected void validateRequest(String body) throws ProviderException {
			throw new NotSent();
		}

		@Override
		protected void processStream(InputStream input, StreamHandler handler) {
			throw new AssertionError("Nothing is sent.");
		}

		@Override
		protected void handleErrorResponse(HttpResponse<InputStream> response) {
			throw new AssertionError("Nothing is sent.");
		}

		/** The messages sent for the given conversation. */
		List<Message> sent(List<Message> messages) throws ProviderException {
			build(this, messages);
			return _sent.messages();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		TestResources.closeAll();
		super.tearDown();
	}

	/** With {@link PdfInput#FILE}, the line stands in front of each named PDF and image. */
	public void testLineWithFile() throws Exception {
		PdfContent pdf = pdf("offer.pdf");
		ImageContent image = image("chart.png");

		assertEquals(List.of(QUESTION, new TextContent(PDF_LINE), pdf, new TextContent(IMAGE_LINE), image),
			sentParts(recording(PdfInput.FILE), QUESTION, pdf, image));
	}

	/**
	 * With {@link PdfInput#CONVERT}, the line stands once in front of the pages of the PDF, not in
	 * front of each page image.
	 */
	public void testLineWithConvert() throws Exception {
		ImageContent image = image("chart.png");
		List<ContentPart> parts = sentParts(recording(PdfInput.CONVERT), QUESTION, pdf("offer.pdf"), image);

		assertEquals(8, parts.size());
		assertEquals(QUESTION, parts.get(0));
		assertEquals(new TextContent(PDF_LINE), parts.get(1));
		assertTrue(((TextContent) parts.get(2)).text().startsWith(PdfPageText.pageMarker(1, 2)));
		assertTrue(parts.get(3) instanceof ImageContent);
		assertTrue(((TextContent) parts.get(4)).text().startsWith(PdfPageText.pageMarker(2, 2)));
		assertTrue(parts.get(5) instanceof ImageContent);
		assertEquals(new TextContent(IMAGE_LINE), parts.get(6));
		assertEquals(image, parts.get(7));
	}

	/** Without a name there is no line, neither with a file nor with a conversion. */
	public void testNoLineWithoutName() throws Exception {
		List<ContentPart> content = List.of(QUESTION, pdf(null), image(null));

		assertEquals(content, sentParts(recording(PdfInput.FILE), content.toArray(new ContentPart[0])));

		List<ContentPart> converted =
			sentParts(recording(PdfInput.CONVERT), content.toArray(new ContentPart[0]));
		assertEquals("The question, two pages with text and image, the image.", 6, converted.size());
		assertFalse(converted.toString(), converted.toString().contains("Attachment"));
	}

	/** The attachments of a tool result have no name, so no line appears there. */
	public void testNoLineInToolResult() throws Exception {
		List<Message> messages = List.of(user(QUESTION),
			new AssistantMessage("a", T0, List.of(new ToolCall("c", "read", "{}")), TokenUsage.EMPTY, "tool_use"),
			new ToolResultMessage("r", T0, "c", "read", new ToolState.Completed("Read.", T0, T0, false, null, -1,
				List.of(new TextContent("Content of \"offer.pdf\"."), pdf(null), image(null)))));

		assertEquals(messages, recording(PdfInput.FILE).sent(messages));
	}

	/** The line stays one line, whatever the name contains. */
	public void testNameIsCleaned() throws Exception {
		assertEquals(new TextContent("Attachment \"a 'b'.pdf\":"),
			sentParts(recording(PdfInput.FILE), pdf("a\n\"b\".pdf")).get(0));
	}

	/** The line of a stored file names its identifier, with a conversion once in front of the pages. */
	public void testLineWithIdentifier() throws Exception {
		PdfContent pdf = new PdfContent(PDF_DATA, "application/pdf", "offer.pdf", "AgentFile:1");
		ImageContent image =
			new ImageContent("data:image/png;base64," + IMAGE_DATA, "image/png", null, "AgentFile:2");
		TextContent pdfLine = new TextContent("Attachment \"offer.pdf\" (AgentFile:1):");
		TextContent imageLine = new TextContent("Attachment AgentFile:2:");

		assertEquals(List.of(QUESTION, pdfLine, pdf, imageLine, image),
			sentParts(recording(PdfInput.FILE), QUESTION, pdf, image));

		List<ContentPart> converted = sentParts(recording(PdfInput.CONVERT), QUESTION, pdf, image);
		assertEquals(8, converted.size());
		assertEquals(pdfLine, converted.get(1));
		assertEquals(1, converted.stream().filter(pdfLine::equals).count());
		assertEquals(imageLine, converted.get(6));
	}

	/** Every provider sends the text about a file no model reads, in place of the file. */
	public void testUnreadableFileIsDescribed() throws Exception {
		FileContent file = new FileContent("AgentFile:3", "data.csv", "text/csv", 17);
		for (PdfInput pdfInput : PdfInput.values()) {
			assertEquals(List.of(QUESTION, new TextContent(file.text())),
				sentParts(recording(pdfInput), QUESTION, file));
		}

		List<String> bodies = new ArrayList<>();
		for (AbstractStreamingProvider provider : providers(bodies)) {
			bodies.clear();
			build(provider, List.of(user(QUESTION, file)));

			List<String> texts = new ArrayList<>();
			collectStrings(JsonUtil.parseJsonValue(bodies.get(0)), texts);
			assertTrue(provider.getClass().getSuperclass().getSimpleName() + ": " + texts,
				texts.stream().anyMatch(text -> text.contains(file.text())));
		}
	}

	/** The messages passed in are not changed. */
	public void testMessagesStayUnchanged() throws Exception {
		for (PdfInput pdfInput : PdfInput.values()) {
			List<ContentPart> content = List.of(QUESTION, pdf("offer.pdf"), image("chart.png"));
			UserMessage user = new UserMessage("u", T0, new ArrayList<>(content));
			List<Message> messages = new ArrayList<>(List.of(user));

			assertFalse(messages.equals(recording(pdfInput).sent(messages)));

			assertEquals(1, messages.size());
			assertSame(user, messages.get(0));
			assertEquals(content, user.content());
		}
	}

	/** The conversion does not depend on the name: one PDF under two names is converted once. */
	public void testNameDoesNotMissTheConversionCache() throws Exception {
		PdfPages pdfPages = new PdfPages();
		RecordingProvider provider = recording(PdfInput.CONVERT);
		provider.convertingWith(pdfPages);

		List<ContentPart> first = sentParts(provider, pdf("offer.pdf"));
		List<ContentPart> second = sentParts(provider, pdf("copy.pdf"));

		assertEquals(1, pdfPages.cacheSize());
		assertEquals(5, first.size());
		for (int index = 1; index < first.size(); index++) {
			assertSame("The part is taken from the cache.", first.get(index), second.get(index));
		}
	}

	/** Every provider sends the line in front of the attachment. */
	public void testEveryProviderSendsTheLine() throws Exception {
		PdfContent pdf = pdf("offer.pdf");
		List<Message> messages = List.of(user(QUESTION, pdf, image("chart.png")));

		List<String> bodies = new ArrayList<>();
		for (AbstractStreamingProvider provider : providers(bodies)) {
			bodies.clear();
			build(provider, messages);

			String name = provider.getClass().getSuperclass().getSimpleName();
			List<String> texts = new ArrayList<>();
			collectStrings(JsonUtil.parseJsonValue(bodies.get(0)), texts);
			int pdfLine = texts.indexOf(PDF_LINE);
			int imageLine = texts.indexOf(IMAGE_LINE);
			int pdfData = indexOfData(texts, pdf.data());
			int imageData = indexOfData(texts, IMAGE_DATA);
			assertTrue(name + ": " + pdfLine + ", " + pdfData + ", " + imageLine + ", " + imageData,
				0 <= pdfLine && pdfLine < pdfData && pdfData < imageLine && imageLine < imageData);
			assertEquals(name, pdfLine, texts.lastIndexOf(PDF_LINE));
			assertEquals(name, imageLine, texts.lastIndexOf(IMAGE_LINE));
		}
	}

	/**
	 * What is sent of a round is sent unchanged in the next one, so the prompt cache applies: the line,
	 * the pages and the document names of Amazon Bedrock.
	 */
	public void testRoundsShareTheirPrefix() throws Exception {
		List<Message> firstRound = List.of(user(QUESTION, pdf("offer.pdf"), pdf("invoice.pdf")));
		List<Message> secondRound = new ArrayList<>(firstRound);
		secondRound.add(new AssistantMessage("a", T0, List.of(new TextContent("Equal.")), TokenUsage.EMPTY, "stop"));
		secondRound.add(user(new TextContent("And this one?"), pdf("offer.pdf")));

		for (PdfInput pdfInput : PdfInput.values()) {
			List<Message> first = recording(pdfInput).sent(firstRound);
			List<Message> second = recording(pdfInput).sent(secondRound);
			assertEquals(first, second.subList(0, first.size()));
		}

		List<String> bodies = new ArrayList<>();
		AbstractStreamingProvider bedrock = bedrock(bodies);
		build(bedrock, firstRound);
		build(bedrock, secondRound);
		assertEquals(List.of("attachment 1", "attachment 2"), documentNames(bodies.get(0)));
		assertEquals(List.of("attachment 1", "attachment 2", "attachment 3"), documentNames(bodies.get(1)));
	}

	/**
	 * The thinking of an answer to a message with named attachments is given back in the next round:
	 * its fingerprint covers the conversation before the line is added, with the name the line is made
	 * of.
	 */
	public void testThinkingSurvivesTheNextRound() throws Exception {
		List<Message> conversation = new ArrayList<>(List.of(
			user(QUESTION, pdf("offer.pdf"), image("chart.png"))));

		MessageHistorySanitizer.Sanitized first = sanitize(conversation);
		recording(PdfInput.FILE).sent(first.messages());
		ThinkingContent thinking = new ThinkingContent("Both.", "sig", ANTHROPIC);
		conversation.add(first.stamp(new AssistantMessage("a", T0,
			List.of(thinking, new TextContent("Equal.")), TokenUsage.EMPTY, "stop")));
		conversation.add(user(new TextContent("Are you sure?")));

		MessageHistorySanitizer.Sanitized second = sanitize(conversation);
		assertEquals(List.of(), second.changedPrefixes());
		AssistantMessage sent = (AssistantMessage) recording(PdfInput.FILE).sent(second.messages()).get(1);
		assertEquals(thinking.withPrefixFingerprint(first.fingerprint()), sent.content().get(0));

		// Another name makes another line, so the thinking does not fit any more.
		conversation.set(0, user(QUESTION, pdf("other.pdf"), image("chart.png")));
		assertEquals(List.of(Integer.valueOf(1)), sanitize(conversation).changedPrefixes());
	}

	private static MessageHistorySanitizer.Sanitized sanitize(List<Message> messages) {
		return MessageHistorySanitizer.sanitize(messages, ANTHROPIC, ApiFamilies.ANTHROPIC, SYSTEM, List.of());
	}

	/** One provider of each kind, adding the bodies they build to the given list. */
	private static List<AbstractStreamingProvider> providers(List<String> bodies) {
		return List.of(
			TestResources.closeAfterTest(new AnthropicMessagesProvider(FixedCredentials.NONE) {
				@Override
				protected void validateRequest(String body) throws ProviderException {
					record(bodies, body);
				}
			}),
			TestResources.closeAfterTest(new VertexAnthropicProvider("vertex", FixedCredentials.NONE, null, URL,
				"/models", "vertex-2023-10-16", Set.of(), 1, 1, Map.of(), ANTHROPIC) {
				@Override
				protected void validateRequest(String body) throws ProviderException {
					record(bodies, body);
				}
			}),
			TestResources.closeAfterTest(new OpenAIResponsesProvider(FixedCredentials.NONE, URL) {
				@Override
				protected void validateRequest(String body) throws ProviderException {
					record(bodies, body);
				}
			}),
			TestResources.closeAfterTest(new ChatCompletionsProvider(FixedCredentials.NONE, URL) {
				@Override
				protected void validateRequest(String body) throws ProviderException {
					record(bodies, body);
				}
			}),
			bedrock(bodies));
	}

	private static AbstractStreamingProvider bedrock(List<String> bodies) {
		return TestResources.closeAfterTest(new BedrockConverseProvider(FixedCredentials.NONE, URL) {
			@Override
			protected void validateRequest(String body) throws ProviderException {
				record(bodies, body);
			}
		});
	}

	private static void record(List<String> bodies, String body) throws ProviderException {
		bodies.add(body);
		throw new NotSent();
	}

	private static RecordingProvider recording(PdfInput pdfInput) {
		RecordingProvider result = TestResources.closeAfterTest(new RecordingProvider());
		result.withPdfInput(pdfInput, PdfPages.Options.DEFAULT_MAX_PAGES);
		return result;
	}

	/** The parts sent for a user message with the given parts. */
	private static List<ContentPart> sentParts(RecordingProvider provider, ContentPart... parts)
			throws ProviderException {
		return ((UserMessage) provider.sent(List.of(user(parts))).get(0)).content();
	}

	private static void build(AbstractStreamingProvider provider, List<Message> messages) throws ProviderException {
		try {
			provider.stream(new ProviderRequest(MODEL, SYSTEM, messages, List.of(), 1024), event -> {
				// Not observed.
			});
			fail("The request must not be sent.");
		} catch (NotSent ex) {
			// Expected.
		}
	}

	private static UserMessage user(ContentPart... parts) {
		return new UserMessage("u", T0, List.of(parts));
	}

	private static ImageContent image(String name) {
		return new ImageContent("data:image/png;base64," + IMAGE_DATA, "image/png", name);
	}

	/** A PDF with two pages. */
	private static PdfContent pdf(String name) {
		return new PdfContent(PDF_DATA, null, name);
	}

	private static String pdfData() {
		try {
			return Base64.getEncoder().encodeToString(FixturePdf.of(2,
				page -> "Page " + page + " of the offer with enough text to count as text of the page."));
		} catch (IOException ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	private static int indexOfData(List<String> texts, String data) {
		for (int index = 0; index < texts.size(); index++) {
			if (texts.get(index).endsWith(data)) {
				return index;
			}
		}
		return -1;
	}

	private static void collectStrings(Object json, List<String> result) {
		if (json instanceof String text) {
			result.add(text);
		} else if (json instanceof Map<?, ?> map) {
			map.values().forEach(value -> collectStrings(value, result));
		} else if (json instanceof List<?> list) {
			list.forEach(value -> collectStrings(value, result));
		}
	}

	/** The names of the PDFs in the body of a request to Amazon Bedrock. */
	private static List<String> documentNames(String body) throws IOException {
		List<String> strings = new ArrayList<>();
		collectStrings(JsonUtil.parseJsonValue(body), strings);
		return strings.stream().filter(text -> text.matches("attachment \\d+")).toList();
	}
}
