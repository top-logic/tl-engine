/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.chat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.chat.api.ChatCapabilities;
import com.top_logic.ai.chat.api.ChatTranscripts;
import com.top_logic.ai.chat.api.DtoMapper;
import com.top_logic.ai.chat.api.messages.AgentOptionDto;
import com.top_logic.ai.chat.api.messages.ChatCapabilitiesResponse;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.ChatSessionDto;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.ScriptedModel;
import com.top_logic.ai.chat.view.ChatCommandDriver;
import com.top_logic.ai.chat.view.ChatControl;
import com.top_logic.ai.chat.view.ChatConversationControl;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.basic.json.JSON;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ReasoningEffort;
import com.top_logic.ai.core.provider.ReasoningSetting;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.util.TLContextManager;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * That a chat request may only name an agent, a model and an MCP server the acting account may use.
 *
 * <p>
 * The policy of {@code #392} decides in {@code AgentFactory}, where every entry point passes; these
 * are the two halves tl-chat adds on top - the menu, which must not offer what a run would refuse,
 * and the refusal itself, which must reach the user as a sentence rather than as a turn that failed.
 * </p>
 *
 * <p>
 * Asserted against the <em>shipped defaults</em> rather than against a policy written for the test:
 * the test application configures two models and grants nobody anything, so "a request may not choose
 * a model other than its agent's" is the behaviour of an application that configured no policy at all
 * - which is the claim most worth pinning. The role-keyed half is unit-tested in
 * {@code TestAgentAccess}, {@code TestModelAccess} and {@code TestMcpAccess}, and driven end to end
 * against the {@code secdemo} fixture.
 * </p>
 *
 * <p>
 * The commands of the chat controls are run as the browser sends them ({@link ChatCommandDriver}).
 * </p>
 */
public class TestChatRunAccess extends BasicTestCase {

	/** How long a test waits for the end of a run it started. */
	private static final long RUN_END_TIMEOUT_MILLIS = 30_000;

	/** The model the test application assigns to every agent. */
	private static final String ASSIGNED_MODEL = "test-assigned-model";

	/** The agent the test application assigns {@link #GATED_MODEL}. */
	private static final String GATED_AGENT = "TestGatedAgent";

	/** The model of a provider whose key is the secret {@link #GATED_KEY}. */
	private static final String GATED_MODEL = "test-gated-model";

	/** An agent on the scripted model without a reasoning effort of its own. */
	private static final String SCRIPTED_AGENT = "TestChatPlanner";

	/** An agent on the scripted model that is assigned the reasoning effort {@code max}. */
	private static final String AGENT_WITH_EFFORT = "TestTurnLimitedAgent";

	/** Part of the system prompt of {@link #SCRIPTED_AGENT} and {@link #AGENT_WITH_EFFORT}. */
	private static final String TEST_AGENT_PROMPT = "You are a test agent.";

	/** The secret holding the key of the provider of {@link #GATED_MODEL}, set only by a test. */
	private static final String GATED_KEY = "test_chat_gated_api_key";

	/** A second configured model, which is therefore a choice rather than the agent's own. */
	private static final String OTHER_MODEL = "test-other-model";

	/** An agent of the test application that carries no user-facing line. */
	private static final String AGENT_WITHOUT_SUMMARY = "TestAgentWithoutSummary";

	/** An agent this product ships, which carries both a display name and a summary. */
	private static final String FRAMEWORK_AGENT = "TL_ModelExplorer";

	/**
	 * An agent this product ships as {@code infrastructure}: the chat runs it <em>for</em> the user.
	 */
	private static final String INFRASTRUCTURE_AGENT = "TL_PromptImprover";

	/** What the test application's configuration overlay renames {@link #FRAMEWORK_AGENT} to. */
	private static final String OVERRIDDEN_NAME_EN = "Model Scout";

	/** The same, in German. */
	private static final String OVERRIDDEN_NAME_DE = "Modell-Späher";

	/** The summary the overlay leaves alone, as this product ships it. */
	private static final String SHIPPED_SUMMARY_EN = "Explores model and data, changes nothing.";

	/** The same, in German. */
	private static final String SHIPPED_SUMMARY_DE = "Erkundet Modell und Daten, ändert nichts.";

	private static Person anna;

	private static TLObject annasChat;


	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (anna == null) {
			anna = TestPerson.createPerson("anna-who-runs-agents");
			annasChat = ChatHistoryService.createSession("Annas Chat", anna);
		}


	}

	/** Precondition: the fixture this test reasons about actually reached the application. */
	public void testFixture() {
		assertTrue("The security service decides here; without it nothing is checked.",
			AiToolAccessService.Module.INSTANCE.isActive());
		assertTrue("Two models must be configured for 'the other one' to mean anything: "
			+ LLMProviderService.getInstance().getConfiguredModelNames(),
			LLMProviderService.getInstance().getConfiguredModelNames().containsAll(
				java.util.List.of(ASSIGNED_MODEL, OTHER_MODEL)));
	}

	/**
	 * The menu offers the model the agent is assigned, and not the second one.
	 *
	 * <p>
	 * The shipped default of the model section: a request runs on what its agent is assigned until an
	 * administrator hands the choice out. A client that was offered the other model would be offered a
	 * turn that comes back refused.
	 * </p>
	 */
	public void testCapabilitiesOffersOnlyTheAgentsOwnModel() throws Exception {
		String body = capabilities();

		assertTrue(body, body.contains(ASSIGNED_MODEL));
		assertFalse("The model no role grants must not be offered: " + body, body.contains(OTHER_MODEL));
	}

	/**
	 * A model whose provider has no key is not offered, and is offered as soon as the key is
	 * provided - without a restart, because the list is computed for each request.
	 *
	 * <p>
	 * {@link #GATED_MODEL} is the own model of {@link #GATED_AGENT}, so nothing but its provider's
	 * missing key keeps it out of the menu.
	 * </p>
	 */
	public void testCapabilitiesOffersNoModelWhoseProviderHasNoKey() throws Exception {
		assertNull(System.getProperty(GATED_KEY));
		assertNull(System.getenv(GATED_KEY));
		assertTrue("The model is configured, and only its key is missing.",
			LLMProviderService.getInstance().getConfiguredModelNames().contains(GATED_MODEL));

		String without = capabilities();
		assertTrue("The agent itself is still offered: " + without,
			without.contains("\"name\":\"" + GATED_AGENT + "\""));
		assertFalse("A model whose provider has no key must not be offered: " + without,
			without.contains("\"id\":\"" + GATED_MODEL + "\""));

		System.setProperty(GATED_KEY, "sk-test-gated");
		try {
			String with = capabilities();
			assertTrue("Once its provider has its key, the model is offered: " + with,
				with.contains("\"id\":\"" + GATED_MODEL + "\""));
		} finally {
			System.clearProperty(GATED_KEY);
		}
	}

	/** An agent that carries a display name is offered under it, with its identifier beside it. */
	public void testCapabilitiesCarriesTheDisplayNameAndTheSummary() throws Exception {
		String agent = agentEntry(capabilities(), FRAMEWORK_AGENT);

		assertTrue("The identifier stays what a request names: " + agent,
			agent.contains("\"name\":\"" + FRAMEWORK_AGENT + "\""));
		assertFalse("A framework agent has a display name: " + agent, agent.contains("\"label\":\"\""));
		assertFalse("A framework agent has a summary: " + agent, agent.contains("\"summary\":\"\""));
	}

	/**
	 * What the menu shows is what the installation configured, not what the product ships (#403).
	 *
	 * <p>
	 * The test application overrides the display name of {@link #FRAMEWORK_AGENT} and says nothing
	 * about its summary - the shape of an administrator renaming one agent in the service editor of
	 * <em>TopLogic-Agents and Skills</em>. Both halves are asserted here, because they are what makes
	 * the setting worth having: the renamed text reaches the client, and the text beside it is still
	 * the shipped one rather than empty.
	 * </p>
	 */
	public void testCapabilitiesCarriesTheInstallationsOwnDisplayName() throws Exception {
		String agent = agentEntry(capabilities(Locale.ENGLISH), FRAMEWORK_AGENT);

		assertEquals("The name the installation configured is the name the menu shows: " + agent,
			OVERRIDDEN_NAME_EN, valueOf(agent, "label"));
		assertEquals("The summary nobody overrode is still the shipped one: " + agent,
			SHIPPED_SUMMARY_EN, valueOf(agent, "summary"));
		assertTrue("The identifier a request names is not what was renamed: " + agent,
			agent.contains("\"name\":\"" + FRAMEWORK_AGENT + "\""));
	}

	/**
	 * Both texts are answered in the reader's language - the overridden one and the shipped one.
	 *
	 * <p>
	 * They are localized separately, so a German reader gets the installation's German name and the
	 * product's German summary in the same payload.
	 * </p>
	 */
	public void testCapabilitiesAnswersInTheReadersLanguage() throws Exception {
		String agent = agentEntry(capabilities(Locale.GERMAN), FRAMEWORK_AGENT);

		assertEquals("The installation's German name: " + agent,
			OVERRIDDEN_NAME_DE, valueOf(agent, "label"));
		assertEquals("The shipped German summary: " + agent,
			SHIPPED_SUMMARY_DE, valueOf(agent, "summary"));
	}

	/**
	 * An agent with no user-facing line is offered by its name alone.
	 *
	 * <p>
	 * Empty rather than filled with the agent's {@code description}: that one is a delegation
	 * instruction addressed to a model, and showing it to a person is what once filled the picker with
	 * English model instructions.
	 * </p>
	 */
	public void testAgentWithoutASummaryIsOfferedByNameAlone() throws Exception {
		String agent = agentEntry(capabilities(), AGENT_WITHOUT_SUMMARY);

		assertTrue("An agent without a summary says nothing: " + agent,
			agent.contains("\"summary\":\"\"") || !agent.contains("\"summary\""));
		assertFalse("The model-facing description must not reach the client: " + agent,
			agent.contains("Delegate here"));
	}

	/** Choosing a model the account may not choose is refused, with the reason it is refused for. */
	public void testSendWithAForeignModelIsRefused() throws Exception {
		Reply response = send(anna, "{\"text\":\"hallo\",\"agent\":\"" + FRAMEWORK_AGENT
			+ "\",\"model\":\"" + OTHER_MODEL + "\"}");

		assertEquals(ChatControl.STATUS_FORBIDDEN, response.status());
		String body = response.body();
		assertTrue(body, body.contains("status=forbidden"));
		assertTrue("The client shows this to the user, so it cannot be empty: " + body,
			body.contains(OTHER_MODEL));
	}

	/** Attaching an MCP server the agent does not declare is refused too. */
	public void testSendAttachingAForeignServerIsRefused() throws Exception {
		Reply response = send(anna, "{\"text\":\"hallo\",\"agent\":\"" + FRAMEWORK_AGENT
			+ "\",\"mcpOverride\":true,\"mcpServers\":[\"some-server\"]}");

		assertEquals(ChatControl.STATUS_FORBIDDEN, response.status());
		assertTrue(response.body(), response.body().contains("some-server"));
	}

	/**
	 * Naming the model the agent is already assigned is not choosing one.
	 *
	 * <p>
	 * The load-bearing case: the browser client sends the model it is showing on every turn, which is
	 * the agent's own until the user picks another. A rule that called that a choice would refuse every
	 * request.
	 * </p>
	 */
	public void testRegenerateWithTheAgentsOwnModelIsNotRefused() throws Exception {
		Reply response = regenerate(anna, "{\"sessionId\":\"" + id() + "\",\"agent\":\""
			+ FRAMEWORK_AGENT + "\",\"model\":\"" + ASSIGNED_MODEL + "\"}");

		// The chat has no turn to answer again, which is how this request gets that far and starts
		// nothing: what is asserted is that it was not refused.
		assertEquals("The gate must say no to the wrong request, not to every request: " + response.body(),
			ChatControl.STATUS_ERROR, response.status());
	}

	/**
	 * A regenerate that is refused leaves the answer it was going to replace where it is.
	 *
	 * <p>
	 * The check has to run before the turn is removed. It used to be written after it, which would
	 * have deleted the last answer and then refused to produce a new one.
	 * </p>
	 */
	public void testRefusedRegenerateRemovesNothing() throws Exception {
		Reply response = regenerate(anna, "{\"sessionId\":\"" + id() + "\",\"agent\":\""
			+ FRAMEWORK_AGENT + "\",\"model\":\"" + OTHER_MODEL + "\"}");

		assertEquals(ChatControl.STATUS_FORBIDDEN, response.status());
		assertTrue(response.body(), response.body().contains("status=forbidden"));
		assertNotNull("The chat must still be there.", ChatHistoryService.findAnySessionById(id()));
	}

	/**
	 * A first send creates the chat it goes to, titled after its message, and answers with it:
	 * the conversation then shows that chat.
	 */
	public void testAFirstSendCreatesItsChat() throws Exception {
		ChatCommandDriver driver = new ChatCommandDriver("runAccessWindow");
		ChatConversationControl conversation = driver.conversation(anna);
		try {
			Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "Ein neuer\nChat " + getName()));

			assertEquals(reply.toString(), ChatControl.STATUS_PROCESSING, reply.get(ChatSendReply.STATUS__PROP));
			String created = (String) reply.get(ChatSendReply.SESSION_ID__PROP);
			assertNotNull(reply.toString(), created);
			assertEquals(created, ChatCommandDriver.shownSessionId(conversation));
			assertEquals("Ein neuer Chat " + getName(), reply.get(ChatSendReply.TITLE__PROP));
			assertEquals(List.of("Ein neuer Chat " + getName()), titled("Ein neuer Chat " + getName()));
		} finally {
			awaitRunEnd(conversation);
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A conversation that has no chat yet keeps the auto-approve switch in the browser, which names it
	 * with the send that creates the chat: the chat stores it at once.
	 */
	public void testAChatIsCreatedWithTheModeItsSendNames() throws Exception {
		ChatCommandDriver driver = new ChatCommandDriver("runAccessWindow");
		ChatConversationControl conversation = driver.conversation(anna);
		try {
			Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND, Map.of(
				ChatControl.ARG_TEXT, "hallo", ChatControl.ARG_APPROVAL_MODE, ApprovalMode.AUTO_APPROVE.name()));
			String created = (String) reply.get(ChatSendReply.SESSION_ID__PROP);
			assertNotNull(reply.toString(), created);
			HistoryUtils.updateSessionRevision();

			assertEquals(ApprovalMode.AUTO_APPROVE,
				AgentExecutionStore.approvalModeOf((AgentSession) ChatHistoryService.findAnySessionById(created)));
		} finally {
			awaitRunEnd(conversation);
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * A new chat starts with the person's last choice, its first message leaves the mode alone, and
	 * switching it off afterwards holds for the chat that goes on.
	 */
	public void testANewChatKeepsThePersonsChoiceThroughItsFirstMessage() throws Exception {
		ChatCommandDriver driver = new ChatCommandDriver("lastChoiceWindow");
		TLObject begun = ChatHistoryService.newDraft(anna, null);
		ConversationRuntimes.of(begun).chatState(anna);
		ViewChannel input = new DefaultViewChannel("lastChoice");
		input.set(begun);
		// The mode of the stored chat at the moment the window shows it, which the switch then displays.
		List<ApprovalMode> opened = new ArrayList<>();
		input.addListener((channel, before, now) -> opened
			.add(ConversationRuntimes.of((TLObject) now).chatState(anna).approvalMode()));
		driver.registerChannel("lastChoice", input);
		ChatConversationControl conversation = driver.conversation(anna, "input='lastChoice'", "");
		try {
			driver.command(conversation, ChatControl.CMD_SET_APPROVAL_MODE,
				Map.of(ChatControl.ARG_MODE, ApprovalMode.AUTO_APPROVE.name()));
			Map<String, Object> page = new HashMap<>();
			driver.inWindow(() -> {
				ChatControl.writeRenderState(page::put);
				return null;
			});
			Object shown = page.get(ChatControl.STATE_APPROVAL_MODE);
			assertEquals("What the switch of a new chat shows.", ApprovalMode.AUTO_APPROVE.name(), shown);

			Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND,
				Map.of(ChatControl.ARG_TEXT, "hallo", ChatControl.ARG_APPROVAL_MODE, shown));
			String created = (String) reply.get(ChatSendReply.SESSION_ID__PROP);
			assertNotNull(reply.toString(), created);
			assertEquals("The created chat is shown with the choice.", List.of(ApprovalMode.AUTO_APPROVE), opened);
			assertMode("The first message keeps the choice.", ApprovalMode.AUTO_APPROVE, created);

			driver.command(conversation, ChatControl.CMD_SET_APPROVAL_MODE,
				Map.of(ChatControl.ARG_MODE, ApprovalMode.MANUAL.name(), ChatControl.ARG_SESSION_ID, created));
			assertMode("The chat asks again.", ApprovalMode.MANUAL, created);
			awaitRunEnd(conversation);
			assertMode("The end of the run leaves the switch alone.", ApprovalMode.MANUAL, created);
		} finally {
			awaitRunEnd(conversation);
			conversation.cleanupTree();
			driver.close();
		}
	}

	/** Checks the mode the runs of the chat ask for, and the one stored with it. */
	private static void assertMode(String message, ApprovalMode expected, String sessionId) {
		HistoryUtils.updateSessionRevision();
		assertEquals(message, expected, ConversationRuntimes.of(sessionId).chatState(anna).approvalMode());
		assertEquals(message, expected,
			AgentExecutionStore.approvalModeOf((AgentSession) ChatHistoryService.findAnySessionById(sessionId)));
	}

	/**
	 * A first send that is refused keeps no chat: the chat it created is taken back, so the list holds
	 * no empty row the user has to tidy away.
	 */
	public void testARefusedFirstSendKeepsNoChat() throws Exception {
		Reply response = send(anna, "{\"text\":\"Abgelehnt " + getName() + "\",\"agent\":\"" + INFRASTRUCTURE_AGENT
			+ "\"}");

		assertEquals(ChatControl.STATUS_FORBIDDEN, response.status());
		assertFalse(response.body(), response.body().contains(ChatSendReply.SESSION_ID__PROP));
		HistoryUtils.updateSessionRevision();
		assertEquals(List.of(), titled("Abgelehnt " + getName()));
	}

	/**
	 * A first send the agent policy refuses is refused before its chat is created: nothing is
	 * written, not even a chat that is taken back afterwards.
	 */
	public void testARefusedFirstSendCreatesNoChat() throws Exception {
		ChatCommandDriver driver = new ChatCommandDriver("runAccessWindow");
		ChatConversationControl conversation = driver.conversation(anna);
		try {
			long before = PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
			Map<String, Object> reply = driver.command(conversation, ChatControl.CMD_SEND, Map.of(
				ChatControl.ARG_TEXT, "Verbessere dich selbst.",
				ChatControl.ARG_AGENT, INFRASTRUCTURE_AGENT));

			assertEquals(reply.toString(), ChatControl.STATUS_FORBIDDEN, reply.get(ChatSendReply.STATUS__PROP));
			assertEquals("A refused first send must not write anything: " + reply, before,
				PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision());
			assertNull(ChatCommandDriver.shownSessionId(conversation));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/** The titles of Anna's chats that are the given title. */
	private static List<String> titled(String title) {
		return ChatTranscripts.sessionList(anna).stream()
			.map(ChatSessionDto::getTitle)
			.filter(title::equals)
			.toList();
	}

	/**
	 * The entry point the payload reports is one this account may run.
	 *
	 * <p>
	 * The configured one is infrastructure: a client that names no agent is not asking for it, and a
	 * payload that reported it unfiltered would name an agent a restricted account may not have - and
	 * every client that sends no agent would then be refused by that name. The shipped legacy chat
	 * control is exactly such a client.
	 * </p>
	 */
	public void testEntryPointIsAnAgentThisAccountMayRun() throws Exception {
		String body = capabilities();
		String entryPoint = valueOf(body, "entryPointAgent");

		assertFalse("An account with agents to run must be told one: " + body, entryPoint.isEmpty());
		assertTrue("The entry point has to be one of the agents offered: " + body,
			body.contains("\"name\":\"" + entryPoint + "\""));
	}

	/**
	 * A send that names no agent is not refused for an agent nobody named.
	 *
	 * <p>
	 * The regression of the review's B1: the fallback used to be the configured entry point, so the
	 * legacy control - which never sends an agent - was answered 403 and showed nothing at all.
	 * </p>
	 */
	public void testSendWithoutAnAgentIsNotRefused() throws Exception {
		Reply response = send(anna, "{\"text\":\"hallo\"}");

		assertFalse("A send that names no agent must not be refused: " + response.body(),
			ChatControl.STATUS_FORBIDDEN.equals(response.status()));
	}

	/**
	 * A send that names no model at all is not refused for the model it is silently given.
	 *
	 * <p>
	 * Since the second round of #392 the run asks about its agent's <em>own</em> model as well, so
	 * that a {@code <deny>} on it cannot be escaped by saying nothing. This is the other side of that
	 * question: under the shipped default the assigned model is permitted, and a request that chooses
	 * nothing has to go through - which is every request of the legacy chat control.
	 * </p>
	 */
	public void testSendWithoutAModelIsNotRefused() throws Exception {
		Reply response = send(anna, "{\"text\":\"hallo\",\"agent\":\"" + FRAMEWORK_AGENT + "\"}");

		assertFalse("A send that chooses nothing must not be refused: " + response.body(),
			ChatControl.STATUS_FORBIDDEN.equals(response.status()));
	}

	/**
	 * A send that names an agent this application does not have is answered, not accepted.
	 *
	 * <p>
	 * It used to be answered 200 and to die in the background thread with an ERROR and a stack trace,
	 * leaving the user with a turn that stopped. Not a refusal: nothing forbids it, the name is simply
	 * wrong, which is why it is 404 and says so rather than quoting the policy.
	 * </p>
	 */
	public void testSendWithAnUnknownAgentIsNotFound() throws Exception {
		Reply response = send(anna, "{\"text\":\"hallo\",\"agent\":\"NoSuchAgent\"}");

		assertEquals(ChatControl.STATUS_NOT_FOUND, response.status());
		assertTrue("The client shows this to the user: " + response.body(),
			response.body().contains("NoSuchAgent"));
	}

	/**
	 * A model no provider offers is refused before anything runs, also for an account that may choose
	 * every model.
	 */
	public void testSendWithAnUnknownModelIsNotFound() throws Exception {
		Reply response = send(PersonManager.getManager().getRoot(),
			"{\"text\":\"Unbekannt " + getName() + "\",\"agent\":\"" + FRAMEWORK_AGENT
				+ "\",\"model\":\"no-such-model\"}");

		assertEquals(response.body(), ChatControl.STATUS_NOT_FOUND, response.status());
		assertTrue("The client shows this to the user: " + response.body(),
			response.body().contains("no-such-model"));
	}

	/** An account that may not choose a model is told so for one that does not exist, too. */
	public void testSendWithAnUnknownModelIsRefusedByThePolicy() throws Exception {
		Reply response = send(anna, "{\"text\":\"hallo\",\"agent\":\"" + FRAMEWORK_AGENT
			+ "\",\"model\":\"no-such-model\"}");

		assertEquals(response.body(), ChatControl.STATUS_FORBIDDEN, response.status());
		assertTrue(response.body(), response.body().contains("no-such-model"));
	}

	/** Answering again with an agent or a model that does not exist is refused with the same words. */
	public void testRegenerateWithUnknownSettingsIsNotFound() throws Exception {
		Reply unknownAgent = regenerate(anna, "{\"sessionId\":\"" + id() + "\",\"agent\":\"NoSuchAgent\"}");
		assertEquals(unknownAgent.body(), ChatControl.STATUS_NOT_FOUND, unknownAgent.status());
		assertTrue(unknownAgent.body(), unknownAgent.body().contains("NoSuchAgent"));

		Reply unknownModel = regenerate(PersonManager.getManager().getRoot(), "{\"sessionId\":\"" + id()
			+ "\",\"agent\":\"" + FRAMEWORK_AGENT + "\",\"model\":\"no-such-model\"}");
		assertEquals(unknownModel.body(), ChatControl.STATUS_NOT_FOUND, unknownModel.status());
		assertTrue(unknownModel.body(), unknownModel.body().contains("no-such-model"));
	}

	/**
	 * A composer that shows an agent the account may not be given - an opened chat last ran with it -
	 * states it on the channel; writing the agent that stood there before is a write the composer
	 * follows.
	 */
	public void testAWriteAfterAnAgentThatIsNotOfferedIsFollowed() throws Exception {
		ChatCommandDriver driver = new ChatCommandDriver("runAccessWindow");
		ViewChannel agent = new DefaultViewChannel("agent");
		agent.set(FRAMEWORK_AGENT);
		driver.registerChannel("agent", agent);
		ChatCommandDriver.Conversation conversation = driver.conversation(anna, "agent='agent'", "");
		try {
			assertEquals(FRAMEWORK_AGENT, conversation.state(ChatConversationControl.STATE_AGENT_SELECTED));

			driver.command(conversation, "publishTurnSettings",
				Map.of("agent", "NoSuchAgent", "model", ASSIGNED_MODEL, "effort", "", "mcpServers", List.of()));
			assertEquals("The channel says what the composer shows.", "NoSuchAgent", agent.get());
			assertNull("There is nothing to follow.", conversation.state(ChatConversationControl.STATE_AGENT_SELECTED));

			agent.set(FRAMEWORK_AGENT);
			assertEquals(FRAMEWORK_AGENT, conversation.state(ChatConversationControl.STATE_AGENT_SELECTED));
		} finally {
			conversation.cleanupTree();
			driver.close();
		}
	}

	/**
	 * An agent the application runs for the user is offered to nobody as a conversation partner.
	 *
	 * <p>
	 * It was dropped from the menu by name before (#392), by the chat that happened to configure it
	 * as its prompt improver. It is dropped by what it <em>is</em> now, so a second chat that does not
	 * configure it does not offer it either.
	 * </p>
	 */
	public void testCapabilitiesDoesNotOfferAnInfrastructureAgent() throws Exception {
		String body = capabilities();

		assertTrue("The fixture needs the shipped framework agents: " + body,
			body.contains("\"name\":\"" + FRAMEWORK_AGENT + "\""));
		assertFalse("An agent the application runs for the user is no conversation partner: " + body,
			body.contains("\"name\":\"" + INFRASTRUCTURE_AGENT + "\""));
	}

	/**
	 * Naming an infrastructure agent in a send is refused, although no role forbids it (#397).
	 *
	 * <p>
	 * The reproduction: this application grants every agent to everybody - it configures no
	 * {@code <agent-access>} at all, which is what {@code default="all"} amounts to - and the request
	 * was accepted, so the improver answered as a chat persona. The refusal is therefore not the
	 * policy's: it is what the agent is.
	 * </p>
	 */
	public void testSendNamingAnInfrastructureAgentIsRefused() throws Exception {
		Reply response = send(anna, "{\"text\":\"Verbessere dich selbst.\",\"agent\":\""
			+ INFRASTRUCTURE_AGENT + "\"}");

		assertEquals(ChatControl.STATUS_FORBIDDEN, response.status());
		String body = response.body();
		assertTrue(body, body.contains("status=forbidden"));
		assertTrue("The client shows this to the user, so it names the agent: " + body,
			body.contains(INFRASTRUCTURE_AGENT));
	}

	/** The other endpoint that starts a run of a named agent is refused the same way. */
	public void testRegenerateNamingAnInfrastructureAgentIsRefused() throws Exception {
		Reply response = regenerate(anna, "{\"sessionId\":\"" + id()
			+ "\",\"agent\":\"" + INFRASTRUCTURE_AGENT + "\"}");

		assertEquals(ChatControl.STATUS_FORBIDDEN, response.status());
		assertTrue(response.body(),
			response.body().contains("status=forbidden"));
	}

	/**
	 * The improve-prompt button is still offered: the rule is about who may <em>talk</em> to it.
	 *
	 * <p>
	 * The feature runs the very same agent, on the product's own call path, which says so by building
	 * its run with {@code SecurityContext.withoutAgentChoice()}. That the gate lets such a run through
	 * is pinned in {@code TestAgentGate}; this is the half the client sees.
	 * </p>
	 */
	public void testTheImprovePromptButtonStaysOffered() throws Exception {
		String body = capabilities();

		assertTrue("The button must not go away with the persona: " + body,
			body.contains("\"promptImproverAvailable\":true"));
	}

	/** The reasoning levels of a model are offered as the catalog states them, in the order of the scale. */
	public void testCapabilitiesOffersTheEffortsOfAModel() {
		System.setProperty(GATED_KEY, "sk-test-gated");
		try {
			ChatCapabilitiesResponse offered = ChatCapabilities.build(anna, null);

			assertEquals(List.of("none", "low", "medium", "high"), efforts(offered, ASSIGNED_MODEL));
			assertEquals("Nothing is known about the reasoning of this model.",
				List.of(), efforts(offered, GATED_MODEL));
		} finally {
			System.clearProperty(GATED_KEY);
		}
	}

	/** The effort an agent is assigned is named with the agent; without one, nothing is made up. */
	public void testCapabilitiesNamesTheEffortOfAnAgent() {
		Map<String, String> efforts = ChatCapabilities.build(anna, null).getAgents().stream()
			.collect(Collectors.toMap(AgentOptionDto::getName, AgentOptionDto::getReasoningEffort));

		assertEquals("max", efforts.get(AGENT_WITH_EFFORT));
		assertEquals("", efforts.get(SCRIPTED_AGENT));
	}

	private static List<String> efforts(ChatCapabilitiesResponse offered, String model) {
		return offered.getModels().stream().filter(option -> option.getId().equals(model)).findFirst()
			.orElseThrow().getEffortLevels();
	}

	/**
	 * A turn runs with the effort chosen for it, else with the one of its agent. Without either, the
	 * request says nothing about the reasoning. A value outside the scale counts as no choice.
	 */
	public void testTheEffortOfATurn() throws Exception {
		assertNull(reasoningOfTurn(SCRIPTED_AGENT, ""));
		assertNull(reasoningOfTurn(SCRIPTED_AGENT, "enormous"));
		assertEquals(level(ReasoningEffort.LOW, ReasoningEffort.LOW), reasoningOfTurn(SCRIPTED_AGENT, "low"));

		assertEquals(level(ReasoningEffort.MAX, ReasoningEffort.HIGH), reasoningOfTurn(AGENT_WITH_EFFORT, ""));
		assertEquals(level(ReasoningEffort.NONE, ReasoningEffort.NONE), reasoningOfTurn(AGENT_WITH_EFFORT, "none"));
	}

	private static ReasoningSetting level(ReasoningEffort wish, ReasoningEffort effort) {
		return new ReasoningSetting.Level(wish, effort, effort.getExternalName());
	}

	/** The reasoning setting of the request a sent message results in. */
	private ReasoningSetting reasoningOfTurn(String agent, String effort) throws Exception {
		String question = "Question " + agent + " " + effort;
		List<ProviderRequest> requests = new CopyOnWriteArrayList<>();
		ScriptedModel.install((request, turn) -> {
			// The titler of a chat runs on the same model with a prompt of its own.
			if (request.systemPrompt().contains(TEST_AGENT_PROMPT)) {
				requests.add(request);
			}
			return List.of(new TextContent("Done."));
		});
		Reply reply = send(anna, JSON.toString(Map.of(ChatControl.ARG_TEXT, question, ChatControl.ARG_AGENT, agent,
			ChatControl.ARG_EFFORT, effort)));
		assertEquals(reply.body(), ChatControl.STATUS_PROCESSING, reply.status());
		assertEquals("Exactly one request of the agent", 1, requests.size());
		return ReasoningSetting.of(requests.get(0).modelOptions());
	}

	/** The capabilities payload of the acting account, as JSON, in the account's own language. */
	private String capabilities() throws Exception {
		return capabilities(null);
	}

	/**
	 * The capabilities payload of the acting account, as JSON, read in the given language - what a
	 * {@code <chat-conversation>} writes into its state on a render in that language (#578).
	 *
	 * <p>
	 * Through {@code withLocale} rather than by setting the locale, so the test leaves the sub-session
	 * as it found it. Named explicitly in both directions, because the account's own language is
	 * neither obvious nor the point.
	 * </p>
	 *
	 * @param locale
	 *        The reader's language, or {@code null} for the account's own.
	 */
	private String capabilities(Locale locale) throws Exception {
		String improver = null;
		if (locale == null) {
			return DtoMapper.toJson(ChatCapabilities.build(anna, improver));
		}
		return TLContextManager.getSubSession().withLocale(locale,
			() -> DtoMapper.toJson(ChatCapabilities.build(anna, improver)));
	}

	/** The value of a top-level string field of a JSON object. */
	private static String valueOf(String json, String field) {
		String key = "\"" + field + "\":\"";
		int start = json.indexOf(key);
		if (start < 0) {
			return "";
		}
		int from = start + key.length();
		return json.substring(from, json.indexOf('"', from));
	}

	/** The JSON object of one agent in a capabilities payload. */
	private static String agentEntry(String capabilities, String agentName) {
		int start = capabilities.indexOf("\"name\":\"" + agentName + "\"");
		assertTrue("No agent '" + agentName + "' in " + capabilities, start >= 0);
		int open = capabilities.lastIndexOf('{', start);
		int close = capabilities.indexOf('}', start);
		return capabilities.substring(open, close + 1);
	}

	/** What a command answered: its status, and the whole reply for the messages. */
	/**
	 * Waits until the run a command of the test started in the given conversation has ended.
	 *
	 * <p>
	 * A run records its end on its own worker after the command has answered; a test that went on
	 * without waiting would find that write in the revisions it counts.
	 * </p>
	 */
	private static void awaitRunEnd(ChatConversationControl conversation) throws InterruptedException {
		long deadline = System.currentTimeMillis() + RUN_END_TIMEOUT_MILLIS;
		while (ChatCommandDriver.runtime(conversation) != null && ChatCommandDriver.runtime(conversation).isBusy()) {
			assertTrue("The run did not end.", System.currentTimeMillis() < deadline);
			Thread.sleep(20);
		}
	}

	private record Reply(String status, String body) {
		// Pure data.
	}

	private Reply send(Person caller, String body) throws Exception {
		return command(caller, ChatControl.CMD_SEND, body);
	}

	private Reply regenerate(Person caller, String body) throws Exception {
		return command(caller, ChatControl.CMD_REGENERATE, body);
	}

	/** Runs a command with the given JSON arguments in a conversation of the caller. */
	private Reply command(Person caller, String name, String body) throws Exception {
		@SuppressWarnings("unchecked")
		Map<String, Object> arguments = (Map<String, Object>) JSON.fromString(body);
		ChatCommandDriver driver = new ChatCommandDriver("runAccessWindow");
		ChatConversationControl conversation = driver.conversation(caller);
		try {
			Map<String, Object> reply = driver.command(conversation, name, arguments);
			return new Reply((String) reply.get(ChatSendReply.STATUS__PROP), reply.toString());
		} finally {
			awaitRunEnd(conversation);
			conversation.cleanupTree();
			driver.close();
		}
	}

	private static String id() {
		return annasChat.tHandle().getObjectName().toExternalForm();
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatRunAccess.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ConversationRuntimes.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE,
				SessionService.Module.INSTANCE,
				Login.Module.INSTANCE,
				ChatThreads.Module.INSTANCE));
	}
}
