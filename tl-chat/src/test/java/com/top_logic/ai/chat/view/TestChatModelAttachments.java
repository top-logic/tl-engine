/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ChatCapabilities;
import com.top_logic.ai.chat.api.ChatTranscripts;
import com.top_logic.ai.chat.api.SendRefusal;
import com.top_logic.ai.chat.api.messages.AttachmentDto;
import com.top_logic.ai.chat.api.messages.AttachmentUploadReply;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.ModelOptionDto;
import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.BackendTurn;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor.ChatRunOptions;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.catalog.AttachmentStatement;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCapabilities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelModalities;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.tools.perception.ModelPerception;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * The chat of the framework's own agent refuses a file for a model that is known not to read it,
 * when the message is sent: {@link ModelAttachments}, {@link SendRefusal#forFiles} and the send of
 * {@link ChatControl}.
 *
 * <p>
 * The model of the test agents is one the catalog does not know. Own model data of the running
 * {@link LLMProviderService} states per test whether it takes attachments.
 * </p>
 */
public class TestChatModelAttachments extends BasicTestCase {

	/** The model the agents of the tests are assigned, see the test configuration of the agent service. */
	private static final String ASSIGNED_MODEL = "test-assigned-model";

	/** A model of the test configuration no agent is assigned. */
	private static final String OTHER_MODEL = "test-other-model";

	private static final String PNG = "image/png";

	private static final String PDF = "application/pdf";

	private static final long TIMEOUT_MILLIS = 60_000;

	private static final byte[] CONTENT = { 1, 2, 3, 4 };

	private static Person anna;

	private ChatCommandDriver _driver;

	private ChatCommandDriver.Conversation _conversation;

	private TaskProgressTracker _window;

	private TLObject _subject;

	private TLObject _chat;

	private final List<BackendTurn> _turns = new CopyOnWriteArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-with-files");
		}
		_subject = ChatHistoryService.createSession("Subject " + getName(), anna);
		_chat = ChatHistoryService.createSession("Files " + getName(), anna, ApprovalMode.MANUAL, _subject);
		HistoryUtils.updateSessionRevision();
		_driver = new ChatCommandDriver("filesWindow", "files-" + getName());
		_conversation = _driver.conversation(anna);
		_window = ChatCommandDriver.tracker(_conversation);
	}

	@Override
	protected void tearDown() throws Exception {
		awaitIdle();
		ScriptedBackend.reset();
		LLMProviderService service = LLMProviderService.getInstance();
		service.useModelOverrides(service.getConfig().getModelCatalog().getModelOverrides());
		_conversation.cleanupTree();
		_driver.close();
		super.tearDown();
	}

	/**
	 * A message with a file to a model whose own data says that it takes no attachments is refused,
	 * naming the model, and keeps its file. The upload itself names no model and is accepted.
	 */
	public void testSendToAModelThatTakesNoFilesIsRefused() {
		ownData(ASSIGNED_MODEL, AttachmentStatement.NO);

		assertAccepted(upload("bild.png", PNG));
		Map<String, Object> reply = send();

		assertEquals(reply.toString(), ChatControl.STATUS_FORBIDDEN, reply.get(ChatSendReply.STATUS__PROP));
		assertEquals(text(I18NConstants.ERROR_MODEL_TAKES_NO_ATTACHMENTS__MODEL.fill(ASSIGNED_MODEL)),
			reply.get(ChatSendReply.REASON__PROP));
		assertEquals("A refused send leaves the file with the message.", 1, attached().size());
	}

	/** A model nothing is known about takes the files: its provider answers. */
	public void testUnknownModelTakesFiles() {
		assertAccepted(upload("bild.png", PNG));
		assertAccepted(upload("bericht.pdf", PDF));

		assertNull(SendRefusal.forFiles(anna, ChatRunOptions.DEFAULT, attached()));
	}

	/** A model whose own data says that it takes attachments takes the files. */
	public void testModelWithAttachmentsTakesFiles() {
		ownData(ASSIGNED_MODEL, AttachmentStatement.YES);
		assertAccepted(upload("bild.png", PNG));
		assertAccepted(upload("bericht.pdf", PDF));

		assertNull(SendRefusal.forFiles(anna, ChatRunOptions.DEFAULT, attached()));
	}

	/**
	 * The model the message names decides, not the one of the agent; without one, the model of the
	 * agent decides.
	 */
	public void testTheModelOfTheRunDecides() {
		ownData(OTHER_MODEL, AttachmentStatement.NO);
		assertAccepted(upload("bild.png", PNG));

		SendRefusal chosen = SendRefusal.forFiles(anna, options(OTHER_MODEL), attached());

		assertNotNull(chosen);
		assertEquals(text(I18NConstants.ERROR_MODEL_TAKES_NO_ATTACHMENTS__MODEL.fill(OTHER_MODEL)), chosen.reason());
		assertNull(SendRefusal.forFiles(anna, ChatRunOptions.DEFAULT, attached()));

		ownData(ASSIGNED_MODEL, AttachmentStatement.NO);

		assertNotNull(SendRefusal.forFiles(anna, ChatRunOptions.DEFAULT, attached()));
		assertNull(SendRefusal.forFiles(anna, options(OTHER_MODEL), attached()));
	}

	/** A message without files is never refused for its model. */
	public void testMessageWithoutFiles() {
		ownData(ASSIGNED_MODEL, AttachmentStatement.NO);

		assertNull(SendRefusal.forFiles(anna, ChatRunOptions.DEFAULT, List.of()));
	}

	/**
	 * A model that reads images but no PDF documents is refused the PDF alone, and the other way
	 * round. A file the model is only told about in text is not refused for any model.
	 */
	public void testOnlyTheKindTheModelDoesNotReadIsRefused() {
		ModelPerception imagesOnly = model("images-only", Boolean.FALSE, List.of("text", "image"));
		ModelPerception pdfOnly = model("pdf-only", Boolean.FALSE, List.of("text", "pdf"));
		ModelPerception nothing = model("text-only", Boolean.FALSE, null);
		List<ChatAttachments.Entry> image = files("bild.png", PNG);
		List<ChatAttachments.Entry> document = files("bericht.pdf", PDF);
		List<ChatAttachments.Entry> table = files("daten.csv", "text/csv");

		assertNull(ModelAttachments.refusal(imagesOnly, image));
		assertEquals(I18NConstants.ERROR_MODEL_TAKES_NO_PDF__MODEL.fill("images-only"),
			ModelAttachments.refusal(imagesOnly, document));
		assertNull(ModelAttachments.refusal(imagesOnly));

		assertNull(ModelAttachments.refusal(pdfOnly, document));
		assertEquals(I18NConstants.ERROR_MODEL_TAKES_NO_IMAGES__MODEL.fill("pdf-only"),
			ModelAttachments.refusal(pdfOnly, image));

		assertEquals(I18NConstants.ERROR_MODEL_TAKES_NO_ATTACHMENTS__MODEL.fill("text-only"),
			ModelAttachments.refusal(nothing, image));
		assertNull(ModelAttachments.refusal(nothing, table));
	}

	/**
	 * A conversation a backend answers keeps the policy of the backend: the model data of this
	 * application says nothing about it.
	 */
	public void testBackendKeepsItsOwnPolicy() throws Exception {
		ownData(ASSIGNED_MODEL, AttachmentStatement.NO);
		BackendFeatures features = BackendFeatures.NONE.withAttachments(AttachmentPolicy.MODEL_READABLE);
		ConversationBackend backend = backend(features);
		TLObject claimed = _subject;
		ScriptedBackend.install(subject -> subject.equals(claimed) ? backend : null);

		assertAccepted(upload("bild.png", PNG));
		Map<String, Object> reply = send();

		assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
		awaitIdle();
		assertEquals(1, _turns.size());
		assertEquals(List.of("bild.png"),
			_turns.get(0).attachments().stream().map(AttachmentDto::getFileName).toList());
	}

	/**
	 * The browser is told which model takes no file, and that this counts only where the
	 * framework's own agent answers.
	 */
	public void testBrowserLearnsWhichModelTakesNoFile() {
		assertEquals("", modelOption(ASSIGNED_MODEL).getAttachmentRefusal());

		ownData(ASSIGNED_MODEL, AttachmentStatement.NO);

		assertEquals(text(I18NConstants.ERROR_MODEL_TAKES_NO_ATTACHMENTS__MODEL.fill(ASSIGNED_MODEL)),
			modelOption(ASSIGNED_MODEL).getAttachmentRefusal());
		assertTrue(ChatTranscripts.featuresDto((ConversationBackend) null).isModelLimitsAttachments());
		assertFalse(ChatTranscripts.featuresDto(backend(BackendFeatures.NONE)).isModelLimitsAttachments());
	}

	/** Adds own model data with the given statement about attachments to the data in use. */
	private static void ownData(String model, AttachmentStatement attachment) {
		LLMProviderService service = LLMProviderService.getInstance();
		Map<String, OverrideConfig> overrides =
			new LinkedHashMap<>(service.getConfig().getModelCatalog().getModelOverrides());
		OverrideConfig own = TypedConfiguration.newConfigItem(OverrideConfig.class);
		own.update(own.descriptor().getProperty(OverrideConfig.NAME_ATTRIBUTE), model);
		own.update(own.descriptor().getProperty(OverrideConfig.ATTACHMENT), attachment);
		overrides.put(model, own);
		service.useModelOverrides(overrides);
	}

	private static ModelPerception model(String name, Boolean attachment, List<String> input) {
		ModelModalities modalities = input == null ? null : new ModelModalities(input, List.of("text"));
		return new ModelPerception(name, new ModelInfo(name, null, new ModelInfo.ModelLimits(200_000, 64_000, 0),
			new ModelCapabilities(false, true, true, attachment, false, modalities, null), null, null, false, null));
	}

	private static List<ChatAttachments.Entry> files(String name, String mediaType) {
		ChatAttachments attachments = new ChatAttachments();
		assertNull(attachments.add(name, mediaType, CONTENT, new AttachmentPolicy("*/*", 5, 0, 0)));
		return attachments.entries();
	}

	private static ChatRunOptions options(String model) {
		return new ChatRunOptions(null, model, false, List.of(), null, null);
	}

	private static ModelOptionDto modelOption(String model) {
		for (ModelOptionDto option : ChatCapabilities.build(anna, null).getModels()) {
			if (option.getId().equals(model)) {
				return option;
			}
		}
		throw new AssertionError("The model " + model + " is not offered.");
	}

	private ConversationBackend backend(BackendFeatures features) {
		return new ConversationBackend() {
			@Override
			public String agentName() {
				return "test-backend";
			}

			@Override
			public BackendFeatures features() {
				return features;
			}

			@Override
			public String send(BackendTurn turn, AgentEventListener sink, CancellationToken cancel) {
				_turns.add(turn);
				String runId = "backend-" + System.nanoTime();
				TokenUsage usage = new TokenUsage(10, 5, 0, 0, 0);
				sink.onEvent(new AgentEvent.RunStarted(runId, 0, Instant.now(), null));
				sink.onEvent(new AgentEvent.RunCompleted(runId, 1, Instant.now(), StopReason.COMPLETE, usage,
					new Money(0.001, Money.USD)));
				return "Answered from outside.";
			}
		};
	}

	private Map<String, Object> upload(String fileName, String mediaType) {
		return _driver.upload(_conversation, id(), fileName, mediaType, CONTENT);
	}

	private Map<String, Object> send() {
		return _driver.command(_conversation, ChatControl.CMD_SEND,
			Map.of(ChatControl.ARG_TEXT, "Sieh dir das an", ChatControl.ARG_SESSION_ID, id()));
	}

	private List<ChatAttachments.Entry> attached() {
		return ChatCommandDriver.attachments(_conversation, id()).entries();
	}

	private static void assertAccepted(Map<String, Object> reply) {
		assertEquals(Map.of(AttachmentUploadReply.REASON__PROP, List.of()), reply);
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/** Waits until no run of the test's chat is in flight, so that none outlives its test. */
	private void awaitIdle() throws InterruptedException {
		long deadline = System.currentTimeMillis() + TIMEOUT_MILLIS;
		while (_window.hasActiveProcessingStateFor(id())) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	private String id() {
		return _chat.tHandle().getObjectName().toExternalForm();
	}

	/** The suite, on the services a chat request and a backend's run pass through. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatModelAttachments.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ChatService.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
