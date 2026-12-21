/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.messages.AttachmentUploadReply;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.ConversationSnapshot;
import com.top_logic.ai.chat.api.messages.DraftAttachmentDto;
import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.history.ChatScriptFunctions;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.InitializedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.ai.core.agent.environment.EnvironmentFact;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.util.Resources;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;
import com.top_logic.model.listen.ModelScope;

/**
 * What the chat controls hold for the message being written, before it is sent: its text
 * ({@link ChatControl#CMD_SET_DRAFT}), the files attached to it ({@link ChatControl#handleUpload},
 * {@link ChatControl#CMD_REMOVE_ATTACHMENT}) and what the page states about the situation
 * ({@link ChatWindowOffers#facts()}).
 *
 * <p>
 * Text and files belong to the conversation and the account ({@link ConversationRuntime#draft(Person)},
 * {@link ConversationRuntime#attachments(Person)}), not to the control that shows them: a control
 * built again on the same conversation shows them, another account sees its own.
 * </p>
 */
public class TestChatDraftCommands extends BasicTestCase {

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G' };

	private static final String RELOAD_INPUT = "reloadInput";

	private static Person anna;

	private ChatCommandDriver _driver;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-writing-a-message");
		}
		_driver = new ChatCommandDriver("draftWindow");
	}

	@Override
	protected void tearDown() throws Exception {
		_driver.close();
		super.tearDown();
	}

	/** An uploaded file is attached, and the composer is told about it through the state. */
	public void testAnUploadedFileIsAttached() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			Map<String, Object> reply = _driver.upload(conversation, "bild.png", "image/png", PNG);

			assertEquals("Nothing was refused: " + reply, List.of(), reply.get(AttachmentUploadReply.REASON__PROP));
			List<?> shown = shown(conversation);
			assertEquals(1, shown.size());
			DraftAttachmentDto file = (DraftAttachmentDto) shown.get(0);
			assertEquals("bild.png", file.getFileName());
			assertEquals("image/png", file.getMimeType());
			assertEquals(PNG.length, file.getSize());
			assertFalse(file.getId().isEmpty());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** A file of a type a message cannot carry is not attached, and the answer says why. */
	public void testAFileOfAnotherTypeIsRefused() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			Map<String, Object> reply = _driver.upload(conversation, "notiz.txt", "text/plain", PNG);

			assertEquals(List.of(Resources.getInstance().getString(
				I18NConstants.ERROR_ATTACHMENT_TYPE__FILE_TYPES.fill("notiz.txt", AttachmentPolicy.MODEL_READABLE.typesLabel()))),
				reply.get(AttachmentUploadReply.REASON__PROP));
			assertEquals(List.of(), ChatCommandDriver.attachments(conversation, null).entries());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * Without a backend the framework's own agent answers, which takes the files the language model
	 * reads: a PDF, but no CSV.
	 */
	public void testTheOwnAgentTakesWhatTheModelReads() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			assertEquals(List.of(), _driver.upload(conversation, "bericht.pdf", "application/pdf", PNG)
				.get(AttachmentUploadReply.REASON__PROP));
			assertEquals(List.of(Resources.getInstance().getString(
				I18NConstants.ERROR_ATTACHMENT_TYPE__FILE_TYPES.fill("daten.csv",
					AttachmentPolicy.MODEL_READABLE.typesLabel()))),
				_driver.upload(conversation, "daten.csv", "text/csv", PNG).get(AttachmentUploadReply.REASON__PROP));
			assertEquals(1, ChatCommandDriver.attachments(conversation, null).entries().size());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** A message carries at most five files; the sixth is refused with a sentence of its own. */
	public void testTheSixthFileIsRefused() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			for (int n = 1; n <= AttachmentPolicy.MODEL_READABLE_MAX_FILES; n++) {
				assertEquals(List.of(),
					_driver.upload(conversation, "bild" + n + ".png", "image/png", PNG).get(AttachmentUploadReply.REASON__PROP));
			}
			Map<String, Object> reply = _driver.upload(conversation, "zuviel.png", "image/png", PNG);

			assertEquals(List.of(Resources.getInstance().getString(
				I18NConstants.ERROR_TOO_MANY_ATTACHMENTS__FILE_MAX.fill("zuviel.png",
					Integer.valueOf(AttachmentPolicy.MODEL_READABLE_MAX_FILES)))),
				reply.get(AttachmentUploadReply.REASON__PROP));
			assertEquals(AttachmentPolicy.MODEL_READABLE_MAX_FILES, ChatCommandDriver.attachments(conversation, null).entries().size());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * The upload's limit before it is read is the application's: it is asked before the upload
	 * names its chat, whose attachment policy then checks the size of each file.
	 */
	public void testTheUploadLimitIsTheApplicationsLimit() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			assertEquals(UploadSupport.maxUploadSize(), conversation.maxUploadSize());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** The command takes the file it names off the message, and the state follows. */
	public void testAFileIsTakenOffAgain() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			_driver.upload(conversation, "eins.png", "image/png", PNG);
			_driver.upload(conversation, "zwei.png", "image/png", PNG);
			String first = ChatCommandDriver.attachments(conversation, null).entries().get(0).id();

			_driver.command(conversation, ChatControl.CMD_REMOVE_ATTACHMENT,
				Map.of(ChatControl.ARG_ATTACHMENT_ID, first));

			List<?> shown = shown(conversation);
			assertEquals(1, shown.size());
			assertEquals("zwei.png", ((DraftAttachmentDto) shown.get(0)).getFileName());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** A send without text and without files sends nothing, and creates no chat. */
	public void testAnEmptySendSendsNothing() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			Map<String, Object> reply = _driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "   "));

			assertEquals(ChatControl.STATUS_ERROR, reply.get(ChatSendReply.STATUS__PROP));
			assertNull(reply.get(ChatSendReply.SESSION_ID__PROP));
			assertNull(ChatCommandDriver.shownSessionId(conversation));
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * What the page states is evaluated by the server when a message is sent, for as long as the
	 * conversation is displayed; the browser carries none of it.
	 */
	public void testTheFactsAreThePagesWhileItIsDisplayed() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna,
			"<context><fact name='Application' stable='true'><value>\"Demo\"</value></fact></context>");
		ChatWindowOffers binding = conversation.offers();
		try {
			assertEquals(List.of(new EnvironmentFact("Application", "Demo", true)), binding.facts());
			assertNull("The browser is not handed the facts to carry back.", conversation.state("contextFacts"));
		} finally {
			conversation.cleanupTree();
		}
		assertEquals(List.of(), binding.facts());
	}

	/**
	 * A fact of the page that fails or whose value is empty is no fact of the run: an empty line
	 * tells the model nothing.
	 */
	public void testAPageFactThatFailsOrIsEmptyIsLeftOut() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna, "<context>"
			+ "<fact name='Broken' stable='true'><value>throw(\"boom\")</value></fact>"
			+ "<fact name='Empty' stable='false'><value>\"\"</value></fact>"
			+ "<fact name='Application' stable='true'><value>\"Demo\"</value></fact>"
			+ "</context>");
		try {
			assertEquals(List.of(new EnvironmentFact("Application", "Demo", true)), conversation.offers().facts());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A selection that cannot be stated is no fact of the run either: the rule "no value, no line" of
	 * the facts holds for it too.
	 */
	public void testASelectionThatFailsIsLeftOut() throws Exception {
		AtomicBoolean broken = new AtomicBoolean();
		ViewChannel picked = new DefaultViewChannel("picked") {
			@Override
			public Object get() {
				if (broken.get()) {
					throw new IllegalStateException("The selection cannot be read.");
				}
				return super.get();
			}
		};
		_driver.registerChannel("picked", picked);
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna,
			"<selection channel='picked' name='Picked'/>"
				+ "<context><fact name='Application' stable='true'><value>\"Demo\"</value></fact></context>");
		try {
			assertEquals("Precondition: the selection is a fact while it can be read.", 2,
				conversation.offers().facts().size());

			broken.set(true);

			assertEquals(List.of(new EnvironmentFact("Application", "Demo", true)), conversation.offers().facts());
		} finally {
			conversation.cleanupTree();
		}
	}

	/** The text the {@code setDraft} command reports is the account's unsent text of the conversation. */
	public void testTheCommandStoresTheText() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			_driver.command(conversation, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Halb geschrieben"));

			assertEquals("Halb geschrieben", ChatCommandDriver.runtime(conversation).draft(anna));
			assertEquals("Halb geschrieben", conversation.snapshot().getDraft());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A text reported for another conversation than the one the control shows now - a report that
	 * crossed a switch of the conversation - is ignored; one naming the conversation shown is stored.
	 */
	public void testATextForAnotherConversationIsIgnored() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.conversation(anna);
		try {
			ConversationRuntime runtime = ChatCommandDriver.runtime(conversation);
			_driver.command(conversation, ChatControl.CMD_SET_DRAFT,
				Map.of(ChatControl.ARG_TEXT, "Für den Chat davor", ChatControl.ARG_KEY, "transient:another"));
			assertEquals("", runtime.draft(anna));

			_driver.command(conversation, ChatControl.CMD_SET_DRAFT,
				Map.of(ChatControl.ARG_TEXT, "Für diesen Chat", ChatControl.ARG_KEY, runtime.key()));
			assertEquals("Für diesen Chat", runtime.draft(anna));
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A control built again on the same conversation - a view switch, a login, a page that builds
	 * its tree anew - shows the unsent text and the attached files of the account.
	 */
	public void testARebuiltControlGetsTextAndFilesBack() throws Exception {
		ChatCommandDriver.Conversation first = _driver.window(anna);
		_driver.command(first, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Bitte prüfen"));
		_driver.upload(first, "bild.png", "image/png", PNG);
		first.cleanupTree();

		ChatCommandDriver.Conversation again = _driver.window(anna);
		try {
			assertNotSame(first, again);
			ConversationSnapshot snapshot = again.snapshot();
			assertEquals("Bitte prüfen", snapshot.getDraft());
			assertEquals(1, snapshot.getDraftAttachments().size());
			assertEquals("bild.png", snapshot.getDraftAttachments().get(0).getFileName());
		} finally {
			again.cleanupTree();
		}
	}

	/** The same conversation keeps the unsent text of each account apart. */
	public void testEveryAccountHasItsOwnText() throws Exception {
		Person ben = TestPerson.createPerson("ben-writing-another-message");
		ChatCommandDriver.Conversation annas = _driver.window(anna);
		_driver.command(annas, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Annas Entwurf"));
		annas.cleanupTree();

		ChatCommandDriver.Conversation bens = _driver.window(ben);
		try {
			assertSame("Both show one conversation.", ChatCommandDriver.runtime(annas),
				ChatCommandDriver.runtime(bens));
			assertEquals("", bens.snapshot().getDraft());

			_driver.command(bens, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Bens Entwurf"));

			assertEquals("Bens Entwurf", bens.snapshot().getDraft());
			assertEquals("Annas Entwurf", ChatCommandDriver.runtime(bens).draft(anna));
		} finally {
			bens.cleanupTree();
		}
	}

	/**
	 * A control that is taken off the screen and displayed again - a tab switched away from and
	 * back - shows the unsent text and the files it had, and writes its conversation state anew,
	 * because what the browser kept of it may be older.
	 */
	public void testARemountedControlGetsTextAndFilesBack() throws Exception {
		ChatCommandDriver.Conversation conversation = _driver.window(anna);
		try {
			_driver.command(conversation, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Noch offen"));
			_driver.upload(conversation, "bericht.pdf", "application/pdf", PNG);
			conversation.clearWritten();

			_driver.inWindow(() -> {
				conversation.detach();
				conversation.attach();
				return null;
			});

			assertEquals("The remount writes the conversation state.", 1,
				conversation.written(ChatControl.STATE_CONVERSATION).size());
			ConversationSnapshot snapshot = conversation.snapshot();
			assertEquals("Noch offen", snapshot.getDraft());
			assertEquals(1, snapshot.getDraftAttachments().size());
			assertEquals("bericht.pdf", snapshot.getDraftAttachments().get(0).getFileName());
		} finally {
			conversation.cleanupTree();
		}
	}

	/**
	 * A reload of the page detaches the window's tree and attaches it again: the channel the shell
	 * declares with {@code init="chatNew()"} keeps the new conversation it holds, so the conversation
	 * comes back with the unsent text of the account instead of being replaced by another new one.
	 */
	public void testAReloadKeepsTheNewConversationAndItsText() throws Exception {
		InitializedViewChannel input = new InitializedViewChannel(RELOAD_INPUT);
		_driver.inWindow(() -> {
			input.bind(List.of(), args -> ChatScriptFunctions.newChat(null, null), Set.of());
			return null;
		});
		_driver.registerChannel(RELOAD_INPUT, input);
		ModelScope scope = _driver.modelScope();
		ChatCommandDriver.Conversation conversation =
			_driver.conversation(anna, "input='" + RELOAD_INPUT + "'", "");
		try {
			_driver.inWindow(() -> {
				input.attach(scope);
				return null;
			});
			Object shown = input.get();
			String key = conversation.snapshot().getKey();
			_driver.command(conversation, ChatControl.CMD_SET_DRAFT, Map.of(ChatControl.ARG_TEXT, "Noch offen"));

			_driver.inWindow(() -> {
				conversation.detach();
				input.detach();
				input.attach(scope);
				conversation.attach();
				return null;
			});

			assertSame("The reload keeps the new conversation.", shown, input.get());
			ConversationSnapshot snapshot = conversation.snapshot();
			assertEquals(key, snapshot.getKey());
			assertEquals("Noch offen", snapshot.getDraft());
		} finally {
			conversation.cleanupTree();
			input.release();
		}
	}

	/** The files the full state of the given control shows for the conversation it shows. */
	static List<?> shown(ChatCommandDriver.Conversation conversation) {
		return conversation.snapshot().getDraftAttachments();
	}

	/** The model, a login and the services a chat control reads. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatDraftCommands.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE));
	}
}
