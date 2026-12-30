/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProvider;
import com.top_logic.ai.core.provider.ProviderException;
import com.top_logic.ai.core.provider.StreamEvent;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The object tools of Albert ({@code object-edit.*}, Gitea #625) against the test bed's real accounts
 * and real model rights.
 *
 * <p>
 * Every test runs a real {@link AgentLoop} turn whose one tool call is the tool under test, with the
 * persona's own security context - so the invocation gate, the tool's checks, the turn's transaction
 * and the commit are the ones a chat run goes through. What the fixture grants
 * (see {@code secdemo.config.xml}): {@code projectPartner} may read, write and create projects and
 * tickets - per object, on the projects the account partners on - and delete nothing, and nobody but
 * an administrator writes {@code pm:Project#partners}. Anna partners on Alpha, Ben only reads tickets.
 * </p>
 */
public class SecDemoObjectEditTest extends SecDemoPersonaTest {

	private static final String UPDATE = "object-edit.updateObject";

	private static final String CREATE = "object-edit.createObject";

	private static final String DELETE = "object-edit.deleteObject";

	private static final Instant T0 = Instant.parse("2026-10-02T12:00:00Z");

	private static final TokenUsage USAGE = new TokenUsage(10, 5, 0, 0, 0);

	/**
	 * A partner changes a ticket of her own project in one call, and the database records her - not
	 * the system, not an administrator - as the author of the change.
	 */
	public void testAPartnerChangesHerOwnTicketAndIsRecordedAsTheAuthor() {
		TLObject ticket = ticketOf(ALPHA);
		TLStructuredTypePart title = part("pm:Ticket#title");
		Object before = ticket.tValue(title);
		try {
			Turn turn = runAs(ANNA, UPDATE,
				"{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"title\": \"Changed by Anna\"}}");

			assertFalse("The call must succeed: " + turn.answer(), turn.failed());
			assertTrue("The turn must commit.", turn.committed());
			assertEquals("Changed by Anna", ticket.tValue(title));
			assertEquals("The revision must name the account the agent acted for.",
				contextIdOf(ANNA), turn.author());
		} finally {
			setAsAdministrator(ticket, title, before);
		}
	}

	/** The refusal to clear the title of a ticket names the ticket by the title it keeps. */
	public void testATicketIsNamedByItsTitleWhenItsRemovalIsRefused() {
		TLObject ticket = ticketOf(ALPHA);
		Object title = ticket.tValue(part("pm:Ticket#title"));

		Turn turn = runAs(ANNA, UPDATE, "{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"title\": null}}");

		assertTrue(turn.answer(), turn.failed());
		String reasons = turn.answer().substring(turn.answer().indexOf("\"reasons\":"));
		assertTrue(turn.answer(), reasons.contains("\"_display\":\"" + title + "\""));
		assertTrue(turn.answer(), reasons.substring(reasons.indexOf("\"text\":")).contains(String.valueOf(title)));
		assertEquals(title, ticket.tValue(part("pm:Ticket#title")));
	}

	/** The same partner is refused the ticket of a project she does not partner on, and it stays. */
	public void testAPartnerIsRefusedAnotherProjectsTicket() {
		TLObject ticket = ticketOf(BETA);
		TLStructuredTypePart title = part("pm:Ticket#title");
		Object before = ticket.tValue(title);

		Turn turn = runAs(ANNA, UPDATE,
			"{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"title\": \"Foreign\"}}");

		assertTrue("The call must be refused: " + turn.answer(), turn.failed());
		assertEquals(before, ticket.tValue(title));
		assertFalse("The refusal is not a rollback: nothing was written that would need one.",
			turn.rolledBack());
	}

	/**
	 * Holding the object is not holding each of its attributes: the partner writes her project, but
	 * not who partners on it - and the refusal names that attribute.
	 */
	public void testARestrictedAttributeIsRefusedByName() {
		TLObject project = project(ALPHA);
		TLStructuredTypePart partners = part("pm:Project#partners");
		Collection<?> before = List.copyOf((Collection<?>) project.tValue(partners));

		Turn turn = runAs(ANNA, UPDATE, "{\"id\": \"" + ReadFilter.idOf(project)
			+ "\", \"values\": {\"partners\": [\"" + ReadFilter.idOf(account(DORA)) + "\"]}}");

		assertTrue("The call must be refused: " + turn.answer(), turn.failed());
		assertTrue("The refusal must name the attribute: " + turn.answer(), turn.answer().contains("'partners'"));
		assertEquals(before, List.copyOf((Collection<?>) project.tValue(partners)));
	}

	/**
	 * A ticket of Alpha relates to a ticket of Beta, which the partner of Alpha may not discover. She
	 * relates it to the other ticket of Alpha with the list that she reads plus that ticket: the Beta
	 * ticket stays, and no answer names it. The list that she reads, sent again, is no change.
	 */
	public void testARelatedTicketThatThePartnerMayNotSeeStays() {
		List<TLObject> alpha = ticketsOf(ALPHA);
		TLObject ticket = alpha.get(0);
		TLObject other = alpha.get(1);
		TLObject foreign = ticketOf(BETA);
		TLStructuredTypePart related = part("pm:Ticket#related");
		setAsAdministrator(ticket, related, Set.of(foreign));
		try {
			String call = "{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"related\": [\""
				+ ReadFilter.idOf(other) + "\"]}}";

			Turn added = runAs(ANNA, UPDATE, call);

			assertFalse("The call must succeed: " + added.answer(), added.failed());
			assertTrue("The turn must commit.", added.committed());
			assertEquals(Set.of(foreign, other), Set.copyOf((Collection<?>) ticket.tValue(related)));
			assertNoSignOf(foreign, added);

			Turn again = runAs(ANNA, UPDATE, call);

			assertTrue("The value that she reads is no change: " + again.answer(),
				again.answer().startsWith("No change"));
			assertEquals(Set.of(foreign, other), Set.copyOf((Collection<?>) ticket.tValue(related)));
			assertNoSignOf(foreign, again);
		} finally {
			setAsAdministrator(ticket, related, Set.of());
		}
	}

	/**
	 * A run that may see less than its person keeps what it does not see: a run of the partner that
	 * may not discover the other ticket of Alpha, which she herself may read, sees it as a placeholder
	 * only. The empty list is no change for it, and the link stays.
	 */
	public void testARunThatReadsLessThanItsPersonKeepsWhatItDoesNotRead() {
		List<TLObject> alpha = ticketsOf(ALPHA);
		TLObject ticket = alpha.get(0);
		TLObject other = alpha.get(1);
		TLStructuredTypePart related = part("pm:Ticket#related");
		setAsAdministrator(ticket, related, Set.of(other));
		try {
			Turn turn = runAs(ANNA, notSeeing(ANNA, other), UPDATE,
				"{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"related\": []}}");

			assertTrue("The empty list is the value that the run reads: " + turn.answer(),
				turn.answer().startsWith("No change"));
			assertEquals(Set.of(other), Set.copyOf((Collection<?>) ticket.tValue(related)));
			assertNoSignOf(other, turn);
		} finally {
			setAsAdministrator(ticket, related, Set.of());
		}
	}

	/**
	 * An account that only reads is not offered the tools at all (it lacks {@code data.write}), and is
	 * refused by the model rights as well when a tool is handed to it anyway.
	 */
	public void testAReaderIsRefusedTwice() {
		assertDenied(BEN, UPDATE, "data.write");
		assertDenied(BEN, CREATE, "data.write");
		assertDenied(BEN, DELETE, "data.write");

		TLObject ticket = ticketOf(ALPHA);
		TLStructuredTypePart title = part("pm:Ticket#title");
		Object before = ticket.tValue(title);
		Turn turn = runAs(BEN, toolPermitting(BEN), UPDATE,
			"{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"title\": \"Reader\"}}");

		assertTrue("The model rights must refuse the write: " + turn.answer(), turn.failed());
		assertEquals(before, ticket.tValue(title));
	}

	/** A partner creates a ticket inside her project; inside another project nothing is created. */
	public void testCreateInsideAProject() {
		List<TLObject> before = new ArrayList<>(tickets());
		try {
			Turn own = runAs(ANNA, CREATE, "{\"type\": \"pm:Ticket\", \"values\": {\"title\": \"New in Alpha\"},"
				+ " \"container\": \"" + ReadFilter.idOf(project(ALPHA)) + "\"}");
			assertFalse("Creating in her own project must succeed: " + own.answer(), own.failed());
			assertTrue(own.committed());
			assertEquals(before.size() + 1, tickets().size());
			assertEquals(contextIdOf(ANNA), own.author());

			Turn foreign = runAs(ANNA, CREATE, "{\"type\": \"pm:Ticket\", \"values\": {\"title\": \"New in Beta\"},"
				+ " \"container\": \"" + ReadFilter.idOf(project(BETA)) + "\"}");
			assertTrue("Creating in a foreign project must be refused: " + foreign.answer(), foreign.failed());
			assertEquals(before.size() + 1, tickets().size());
		} finally {
			deleteTicketsBeyond(before);
		}
	}

	/**
	 * The commit checks a new ticket after the rules of the model: the mandatory day of opening, which
	 * nobody gives and no role may write, is set by a rule, and the answer names it.
	 */
	public void testARuleSetsAMandatoryValueOfANewTicket() {
		List<TLObject> before = new ArrayList<>(tickets());
		try {
			Turn refused = runAs(ANNA, CREATE, "{\"type\": \"pm:Ticket\", \"values\": {\"body\": \"No title\"},"
				+ " \"container\": \"" + ReadFilter.idOf(project(ALPHA)) + "\"}");
			assertTrue(refused.answer(), refused.failed());
			assertTrue("Only what the caller has to give is listed: " + refused.answer(),
				refused.answer().contains("\"attributes\":[\"title\"]"));

			Turn created = runAs(ANNA, CREATE, "{\"type\": \"pm:Ticket\", \"values\": {\"title\": \"Opened by a rule\"},"
				+ " \"container\": \"" + ReadFilter.idOf(project(ALPHA)) + "\"}");

			assertFalse(created.answer(), created.failed());
			assertTrue(created.answer(), created.answer().contains("openedOn"));
			List<TLObject> added = new ArrayList<>(tickets());
			added.removeAll(before);
			assertNotNull(added.get(0).tValue(part("pm:Ticket#openedOn")));
		} finally {
			deleteTicketsBeyond(before);
		}
	}

	/**
	 * The form of a new ticket needs the title only. The day of opening is mandatory, too, but it is
	 * displayed read-only and set by a rule when the ticket is saved.
	 */
	public void testTheFormOfANewTicketNeedsTheTitleOnly() {
		TLClass type = (TLClass) TLModelUtil.findType("pm:Ticket");
		TLStructuredTypePart title = part("pm:Ticket#title");
		TLStructuredTypePart openedOn = part("pm:Ticket#openedOn");
		TLObject draft = TransientObjectFactory.INSTANCE.createObject(type);
		FormValidationModel form = new FormValidationModel();
		form.addOverlay(draft, null);
		assertFalse(form.isValid());
		assertFalse(form.getValidation(draft, title).isValid());
		assertTrue(form.getValidation(draft, openedOn).isValid());

		draft.tUpdate(title, "Entered in the form");
		form.onValueChanged(draft, title);
		assertTrue(form.isValid());

		List<TLObject> before = new ArrayList<>(tickets());
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject ticket = ModelService.getInstance().getFactory().createObject(type, null);
			ticket.tUpdate(title, draft.tValue(title));
			tx.commit();
			assertNotNull(ticket.tValue(openedOn));
		} finally {
			deleteTicketsBeyond(before);
		}
	}

	/**
	 * If no rule sets a mandatory attribute that the form displays read-only, the commit is refused with a
	 * message naming the attribute.
	 */
	public void testAMandatoryValueNobodySetsIsRefusedAtCommit() {
		TLObject ticket = ticketOf(ALPHA);
		TLStructuredTypePart openedOn = part("pm:Ticket#openedOn");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			ticket.tUpdate(openedOn, null);
			tx.commit();
			fail("The day of opening is mandatory.");
		} catch (TopLogicException ex) {
			String message = Resources.getInstance().getString(ExceptionUtil.reasonsKey(ex));
			String label = Resources.getInstance().getString(TLModelI18N.getI18NKey(openedOn));
			assertTrue(message, message.contains(label));
			assertFalse("A refusal is no internal error.", ErrorReporting.isInternalError(ex));
		}
		assertNotNull(ticket.tValue(openedOn));
	}

	/**
	 * The types and attributes of the model have a label in the bundle of each language: a lookup would
	 * fall back to another language.
	 */
	public void testTheModelIsLabelled() throws IOException {
		TLModule module = ModelService.getApplicationModel().getModule("pm");
		for (Locale locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
			Properties labels = new Properties();
			try (InputStream in = FileManager.getInstance().getStream(
				"/WEB-INF/conf/resources/model.pm.messages_" + locale.getLanguage() + ".properties")) {
				labels.load(new InputStreamReader(in, StandardCharsets.UTF_8));
			}
			for (TLClass type : module.getClasses()) {
				String key = "model.pm." + type.getName();
				assertLabel(locale, labels, key);
				for (TLStructuredTypePart part : type.getLocalParts()) {
					assertLabel(locale, labels, key + "." + part.getName());
				}
			}
		}
	}

	private static void assertLabel(Locale locale, Properties labels, String key) {
		assertNotNull("No label in language '" + locale + "' for " + key, labels.getProperty(key));
	}

	/** An object of each type of the model is named by its title or name, also in the answer of a tool. */
	public void testObjectsAreNamed() {
		for (String[] naming : new String[][] {
			{ "Project", "name" }, { "Ticket", "title" }, { "ProjectAgent", "name" }, { "ProjectSkill", "name" } }) {
			TLObject object =
				TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType("pm:" + naming[0]));
			object.tUpdateByName(naming[1], "Given name");
			assertEquals(naming[0], "Given name", MetaLabelProvider.INSTANCE.getLabel(object));
		}

		TLObject ticket = ticketOf(ALPHA);
		Turn turn = runAs(ANNA, "model-query.query",
			"{\"expression\": \"\\\"" + ReadFilter.idOf(ticket) + "\\\".objectResolveKey()\"}");
		String title = (String) ticket.tValue(part("pm:Ticket#title"));
		assertTrue(turn.answer(), turn.answer().contains("\"_display\":\"" + title + "\""));
	}

	/** Closing a ticket sets the day of closing by a rule, and the answer names this change. */
	public void testTheAnswerNamesTheChangeOfARule() {
		TLObject ticket = ticketOf(ALPHA);
		TLStructuredTypePart closedOn = part("pm:Ticket#closedOn");
		try {
			Turn closed =
				runAs(ANNA, UPDATE, "{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"closed\": true}}");

			assertFalse(closed.answer(), closed.failed());
			assertTrue(closed.answer(), closed.answer().contains("closedOn"));
			Date day = (Date) ticket.tValue(closedOn);
			assertNotNull(day);
			assertTrue("A day is reported without a time: " + closed.answer(),
				closed.answer().contains("closedOn (empty) -> \"" + ReadFilter.isoDate(day) + "\""));
			assertEquals(LocalDate.now(), LocalDate.parse(ReadFilter.isoDate(day)));

			Turn direct = runAs(ANNA, UPDATE,
				"{\"id\": \"" + ReadFilter.idOf(ticket) + "\", \"values\": {\"closedOn\": null}}");
			assertTrue("Only the rule writes the day: " + direct.answer(), direct.failed());
		} finally {
			setAsAdministrator(ticket, part("pm:Ticket#closed"), null);
		}
		assertNull(ticket.tValue(closedOn));
	}

	/** A ticket from the time before the model had the day of opening gets it when the test bed is set up. */
	public void testTheSetupCompletesOldTickets() {
		TLObject ticket = ticketOf(ALPHA);
		TLStructuredTypePart openedOn = part("pm:Ticket#openedOn");
		ThreadContext.inSystemContext(SecDemoObjectEditTest.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				ticket.tUpdate(openedOn, null);
				secDemoSetup().perform();
				assertNotNull(ticket.tValue(openedOn));
			}
		});
	}

	/** Deleting is a right of its own, and the fixture grants it to nobody: the ticket stays. */
	public void testDeleteIsRefusedWithoutTheDeleteRight() {
		TLObject ticket = ticketOf(ALPHA);

		Turn turn = runAs(ANNA, DELETE, "{\"id\": \"" + ReadFilter.idOf(ticket) + "\"}");

		assertTrue("The call must be refused: " + turn.answer(), turn.failed());
		assertTrue(turn.answer().contains("may not delete"));
		assertTrue("The ticket must still be there.", ticket.tValid());
	}

	/**
	 * A run nobody watches acts as its account and is bounded by the background allowlist, which this
	 * fixture writes without {@code data.write}: no write tool there, for a partner either.
	 */
	public void testAnUnattendedRunGetsNoWriteTool() {
		SecurityContext unattended = securityFor(ANNA, true);
		for (String name : List.of(UPDATE, CREATE, DELETE)) {
			assertFalse(name + " must not reach an unattended run.", unattended.hasToolPermission(tool(name)));
		}
	}

	// -- running a turn --

	/** The outcome of one turn: what the tool answered and what became of the transaction. */
	private record Turn(String answer, boolean failed, boolean committed, boolean rolledBack, String author) {
		// Intentionally empty.
	}

	private Turn runAs(String login, String toolName, String arguments) {
		return runAs(login, securityFor(login), toolName, arguments);
	}

	/**
	 * Runs one agent turn as the given persona whose single tool call is the given tool.
	 */
	private Turn runAs(String login, SecurityContext security, String toolName, String arguments) {
		actAs(login);
		Tool tool = tool(toolName);
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(tool);
		catalog.freeze();

		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", T0, List.of(new TextContent("Do it."))));
		List<String> events = new ArrayList<>();
		AgentEventListener listener = event -> {
			if (event instanceof AgentEvent.TransactionCommitted) {
				events.add("commit");
			} else if (event instanceof AgentEvent.TransactionRolledBack) {
				events.add("rollback");
			}
		};

		Revision revision;
		try (TransactionScope scope = new TransactionScope()) {
			ToolContext context = new ToolContext(security, ApprovalCallback.AUTO_APPROVE, scope);
			new AgentLoop(params(), provider(tool.name(), arguments), catalog).run(conversation, context, listener);
			revision = scope.commitRevision();
		}

		String answer = null;
		boolean failed = false;
		for (Message message : conversation.messages()) {
			if (message instanceof ToolResultMessage result) {
				if (result.state() instanceof ToolState.Completed completed) {
					answer = completed.result();
				} else if (result.state() instanceof ToolState.Failed failure) {
					answer = failure.error();
					failed = true;
				}
			}
		}
		assertNotNull("The tool must have been called.", answer);
		return new Turn(answer, failed, events.contains("commit"), events.contains("rollback"),
			revision == null ? null : revision.getAuthor());
	}

	/**
	 * The persona's real model rights with every tool granted - for the account the tool layer
	 * already refuses, so that the model rights are what is asked.
	 */
	private SecurityContext toolPermitting(String login) {
		SecurityContext real = securityFor(login);
		return new SecurityContext() {

			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ModelSecurity modelSecurity() {
				return real.modelSecurity();
			}

			@Override
			public ExecutionMode executionMode() {
				return real.executionMode();
			}
		};
	}

	/**
	 * The persona's real rights, except that the run may neither discover nor read the given object: a
	 * model security that is narrower than the rights of its person.
	 */
	private SecurityContext notSeeing(String login, TLObject unseen) {
		SecurityContext real = securityFor(login);
		ModelSecurity narrower = new ModelAccessRightsSecurity(account(login)) {
			@Override
			public boolean canDiscover(TLObject obj) {
				return !obj.equals(unseen) && super.canDiscover(obj);
			}

			@Override
			public boolean canRead(TLObject obj) {
				return !obj.equals(unseen) && super.canRead(obj);
			}
		};
		return new SecurityContext() {

			@Override
			public boolean hasToolPermission(Tool tool) {
				return real.hasToolPermission(tool);
			}

			@Override
			public ModelSecurity modelSecurity() {
				return narrower;
			}

			@Override
			public ExecutionMode executionMode() {
				return real.executionMode();
			}
		};
	}

	/** Neither the identifier nor the title of the given ticket is in the answer of the turn. */
	private static void assertNoSignOf(TLObject ticket, Turn turn) {
		assertFalse("The answer must not name a ticket that the run may not see: " + turn.answer(),
			turn.answer().contains(ReadFilter.idOf(ticket))
				|| turn.answer().contains((String) ticket.tValue(part("pm:Ticket#title"))));
	}

	/** The tickets of the given project, at least two. */
	@SuppressWarnings("unchecked")
	private static List<TLObject> ticketsOf(String projectName) {
		List<TLObject> tickets = List.copyOf((Collection<TLObject>) project(projectName).tValueByName("tickets"));
		assertTrue("Project '" + projectName + "' must contain two tickets.", tickets.size() >= 2);
		return tickets;
	}

	/** The id the database records as the author of a commit made by the given persona. */
	private String contextIdOf(String login) {
		actAs(login);
		return TLContext.getContext().getContextId();
	}

	/** Puts a value back with the rights of an administrator, so a test leaves the fixture as it was. */
	private void setAsAdministrator(TLObject object, TLStructuredTypePart part, Object value) {
		actAs(anyAdministrator());
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			object.tUpdate(part, value);
			tx.commit();
		}
	}

	private static AgentParams params() {
		return new AgentParams("test-model", "You change things.", 5, AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	/** A provider that makes the one given tool call and then finishes. */
	private static LLMProvider provider(String toolName, String arguments) {
		AtomicInteger call = new AtomicInteger();
		return (request, handler) -> {
			int index = call.getAndIncrement();
			if (index == 0) {
				ToolCall toolCall = new ToolCall("tc1", toolName, arguments);
				handler.onEvent(new StreamEvent.ToolCallStart(0, toolCall.id(), toolCall.name()));
				handler.onEvent(new StreamEvent.ToolCallDelta(0, toolCall.arguments()));
				handler.onEvent(new StreamEvent.MessageComplete("msg-0", "test-model", "tool_use",
					USAGE, List.of(toolCall)));
				return;
			}
			if (index == 1) {
				TextContent text = new TextContent("Done.");
				handler.onEvent(new StreamEvent.TextDelta(0, text.text()));
				handler.onEvent(new StreamEvent.MessageComplete("msg-1", "test-model", "end_turn",
					USAGE, List.of(text)));
				return;
			}
			throw new ProviderException(ProviderException.Kind.INVALID_REQUEST, 400,
				"The turn must be over after one tool call.");
		};
	}

	private static TLStructuredTypePart part(String qualifiedName) {
		return (TLStructuredTypePart) TLModelUtil.findPart(qualifiedName);
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(SecDemoObjectEditTest.class);
	}
}
