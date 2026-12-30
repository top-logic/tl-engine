/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import static com.top_logic.ai.core.tools.I18NConstants.OBJECT_CREATED__TYPE;
import static com.top_logic.ai.core.tools.I18NConstants.OBJECT_CREATED__TYPE_NAME;
import static com.top_logic.ai.core.tools.I18NConstants.OBJECT_DELETED__OBJECT;
import static com.top_logic.ai.core.tools.I18NConstants.OBJECT_UPDATED__OBJECT;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.ai.core.tools.model.I18NConstants;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.base.locking.LockService;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.document.GeneratedDocuments;
import com.top_logic.ai.core.document.TestAgentFileCleanup;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.DocumentKind;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.refusal.messages.ApplicationRefusal;
import com.top_logic.ai.core.tools.refusal.messages.Reason;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

/**
 * Tests {@link ObjectEditTool} against real objects in a real knowledge base.
 *
 * <p>
 * The rights here are stand-ins that answer one question each, because what is under test is that the
 * tool <em>asks</em> and honours the answer; what the engine answers for a real role model is pinned
 * against real accounts by {@code SecDemoObjectEditTest} in tl-ai-demo. Most refusals end on the
 * stored value, not on the answer: a tool that reported a refusal and wrote anyway would pass every
 * test that only read what it said.
 * </p>
 */
public class TestObjectEditTool extends BasicTestCase {

	private static final String AGENT_TYPE = "tl.ai.core:Agent";

	private static final String MEMORY_TYPE = "tl.ai.execution:UserMemory";

	private static final String ORDER = "test.objectedit:Order";

	private static final String ORDER_LINE = "test.objectedit:OrderLine";

	private static final String FOLDER = "test.objectedit:Folder";

	private static final String LETTER = "test.objectedit:Letter";

	private static final String DOCUMENT = "tl.ai.execution:GeneratedDocument";

	private static final String MEMO = "test.objectedit:Memo";

	private static final String ARCHIVE = "test.objectedit:Archive";

	private static final String TEAM = "test.objectedit:Team";

	private static final String MEMBER = "test.objectedit:Member";

	private static final String DOSSIER = "test.objectedit:Dossier";

	private static final String CERTIFICATE = "test.objectedit:Certificate";

	private static Person _owner;

	private ObjectEditTool _tool;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_tool = new ObjectEditTool();
		if (_owner == null) {
			_owner = TestPerson.createPerson("object-edit-owner");
		}
	}

	// -- update --

	/** Every value is converted to its attribute's type, stored, and confirmed with old and new. */
	public void testUpdateConvertsStoresAndConfirms() {
		Agent agent = agent("before");

		ToolResult result = update(agent, values(
			"description", "after",
			"infrastructure", "true",
			"tools", List.of("a.one", "b.two")));

		assertSucceeded(result);
		assertEquals("after", agent.getDescription());
		assertEquals(Boolean.TRUE, agent.tValue(part(agent, "infrastructure")));
		assertEquals(List.of("a.one", "b.two"), List.copyOf((Collection<?>) agent.tValue(part(agent, "tools"))));
		assertContains("\"from\":\"before\"", result.text().replace(" ", ""));
		assertContains("\"to\":\"after\"", result.text().replace(" ", ""));
		assertContains("The values are stored data and are marked as such.", "<untrusted_model_data",
			result.text());
		assertContains(ChangeAnswers.SAVED, result.text());
	}

	/**
	 * An attribute named the way a user says it - other case, a space in it - is the attribute, so
	 * the model needs no lookup to learn the spelling. The answer names the attribute written.
	 */
	public void testAnAttributeIsFoundByTheWayTheUserNamesIt() {
		Agent agent = agent("before");

		ToolResult result = update(agent, values("Description", "after", "system prompt", "Be brief."));

		assertSucceeded(result);
		assertEquals("after", agent.getDescription());
		assertEquals("Be brief.", agent.getSystemPrompt());
		assertContains("\"systemPrompt\"", result.text());
	}

	/** Values the object already has are no change, and nothing is written. */
	public void testUnchangedValuesWriteNothing() {
		Agent agent = agent("same");

		ToolResult result = update(agent, values("description", "same"));

		assertSucceeded(result);
		assertContains("No change", result.text());
	}

	/** An attribute the type does not have is refused, and the answer lists the ones it has. */
	public void testAnUnknownAttributeIsRefusedWithTheAttributesItHas() {
		Agent agent = agent("kept");

		ToolResult result = update(agent, values("colour", "red"));

		assertRefused(result, "'colour'");
		assertContains("'description'", result.text());
		assertEquals("kept", agent.getDescription());
	}

	/**
	 * Every value that does not fit is reported at once, so that the corrected call is one call - and
	 * the values that did fit are not written either.
	 */
	public void testEveryWrongValueIsReportedAndNothingIsWritten() {
		Agent agent = agent("kept");

		ToolResult result = update(agent, values(
			"description", "would fit",
			"infrastructure", "maybe",
			"tools", "not a list"));

		assertRefused(result, "'infrastructure'");
		assertContains("'tools'", result.text());
		assertEquals("kept", agent.getDescription());
	}

	/**
	 * A value the model's own rules refuse - here: emptying a mandatory attribute - is undone in the
	 * tool and reported by attribute, instead of failing the commit of the whole turn.
	 */
	public void testAConstraintViolationFailsTheCallAndIsNamed() {
		Agent agent = agent("kept");
		String name = agent.getName();

		ApplicationRefusal refusal =
			refused(() -> update(agent, values("name", null, "description", "changed"))).refusal();
		assertEquals(ReadFilter.forSecurity(ModelSecurity.UNCHECKED).disclose(agent), refusal.getObject());
		assertEquals(List.of("name"), attributes(refusal));
		assertEquals("The violating value must be undone.", name, agent.getName());
		assertEquals("The other value of the same call must be undone too.", "kept", agent.getDescription());
	}

	/**
	 * The application's message about a violated constraint reaches the model in the language of the
	 * run's user, as the message beside the attribute's name in a structured refusal.
	 */
	public void testAConstraintViolationIsReportedInTheUsersLanguage() {
		Agent agent = agent("kept");
		Reason reason =
			inGerman(() -> refused(() -> update(agent, values("name", null)))).refusal().getReasons().get(0);
		assertEquals("name", reason.getAttribute());
		// The engine's message names the attribute and the object around the reason itself.
		assertContains(Resources.getInstance(Locale.GERMAN).getString(
			com.top_logic.element.meta.kbbased.storage.I18NConstants.ERROR_EMPTY_VALUE_IN_MANDATORY_ATTRIBUTE),
			reason.getText());
	}

	/**
	 * Two writes to one object in one turn: the second writes under the lock the first took. It used
	 * to wait for its own turn to release that lock, and failed after 20 seconds.
	 */
	public void testTwoWritesToOneObjectInOneTurnShareItsLock() {
		Agent agent = agent("before");
		TLContextManager.inPersonContext(_owner, () -> {
			try (TransactionScope turn = new TransactionScope()) {
				ToolContext inTurn =
					new ToolContext(SecurityContext.UNRESTRICTED, ApprovalCallback.AUTO_APPROVE, turn);
				turn.begin();
				ToolResult first = _tool.updateObject(idOf(agent), values("description", "first"), inTurn);
				ToolResult second = _tool.updateObject(idOf(agent), values("description", "second"), inTurn);
				turn.commit();

				assertSucceeded(first);
				assertSucceeded(second);
			}
		});
		assertEquals("second", agent.getDescription());
		delete(agent);
	}

	/** Without the right to write the object, nothing of it is written. */
	public void testAnObjectTheAccountMayNotWriteIsRefused() {
		Agent agent = agent("kept");

		ToolResult result = update(context(new DenyWrite(agent, null)), agent, values("description", "x"));

		assertRefused(result, "may not change");
		assertEquals("kept", agent.getDescription());
	}

	/**
	 * Model access is attribute-granular: holding the object is not holding each of its attributes,
	 * and the refusal names the attribute.
	 */
	public void testAnAttributeTheAccountMayNotWriteIsRefusedByName() {
		Agent agent = agent("kept");

		ToolResult result = update(context(new DenyWrite(agent, part(agent, "description"))), agent,
			values("description", "x", "summary", "y"));

		assertRefused(result, "'description'");
		assertFalse("A permitted attribute is not named as refused: " + result.text(),
			result.text().contains("'summary'"));
		assertEquals("Nothing of the call is written.", "kept", agent.getDescription());
		assertNull(agent.tValue(part(agent, "summary")));
	}

	/** An object the account may not read is refused like one that does not exist. */
	public void testAnObjectTheAccountMayNotReadIsNotFound() {
		Agent agent = agent("kept");

		ToolResult result = update(context(new DenyRead(agent)), agent, values("description", "x"));

		assertRefused(result, "not found");
		assertFalse("The refusal must not disclose the label: " + result.text(),
			result.text().contains(agent.getName()));
		assertEquals("kept", agent.getDescription());
	}

	/** An attribute the account may write but not read is written, and its value is not shown back. */
	public void testTheAnswerShowsOnlyWhatTheAccountMayRead() {
		Agent agent = agent("before");

		ToolResult result = update(context(new DenyReadAttribute(agent, part(agent, "description"))), agent,
			values("description", "secret-after"));

		assertSucceeded(result);
		assertEquals("secret-after", agent.getDescription());
		assertFalse("A value the account may not read must not be shown: " + result.text(),
			result.text().contains("secret-after") || result.text().contains("before"));
	}

	/**
	 * A run that adds an element sends the elements it can read and the new one. An element of the
	 * stored value that the run cannot read is not in this list, and it stays.
	 */
	public void testAnElementTheRunCannotReadStaysWhenOneIsAdded() {
		TLObject seen = member("seen");
		TLObject hidden = member("hidden");
		TLObject added = member("added");
		TLObject team = newObject(TEAM, "members", Set.of(seen, hidden));

		ToolResult result = update(context(new DenyRead(hidden)), team,
			values("members", List.of(idOf(seen), idOf(added))));

		assertSucceeded(result);
		assertEquals("The element that the run cannot read must stay. The answer was: " + result.text(),
			Set.of(seen, hidden, added), Set.copyOf(stored(team, "members")));
		assertNoSignOf(hidden, result);
	}

	/**
	 * A run that sends the elements it can read without a change changes nothing: the element that it
	 * cannot read stays, and the answer gives no sign of it.
	 */
	public void testTheReadableElementsUnchangedAreNoChange() {
		TLObject seen = member("seen");
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM, "members", Set.of(seen, hidden));

		ToolResult result = update(context(new DenyRead(hidden)), team, values("members", List.of(idOf(seen))));

		assertSucceeded(result);
		assertEquals("The element that the run cannot read must stay. The answer was: " + result.text(),
			Set.of(seen, hidden), Set.copyOf(stored(team, "members")));
		assertContains("No change", result.text());
		assertNoSignOf(hidden, result);
	}

	/** A readable element that the list leaves out is removed, and only this element. */
	public void testOneReadableElementLessRemovesOnlyThisElement() {
		TLObject kept = member("kept");
		TLObject removed = member("removed");
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM, "members", Set.of(kept, removed, hidden));

		ToolResult result = update(context(new DenyRead(hidden)), team, values("members", List.of(idOf(kept))));

		assertSucceeded(result);
		assertEquals(Set.of(kept, hidden), Set.copyOf(stored(team, "members")));
		assertNoSignOf(hidden, result);
	}

	/** The empty list removes the readable elements, and the element that the run cannot read stays. */
	public void testTheEmptyListRemovesOnlyTheReadableElements() {
		TLObject seen = member("seen");
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM, "members", Set.of(seen, hidden));

		ToolResult result = update(context(new DenyRead(hidden)), team, values("members", List.of()));

		assertSucceeded(result);
		assertEquals(Set.of(hidden), Set.copyOf(stored(team, "members")));
		assertNoSignOf(hidden, result);
	}

	/**
	 * In an ordered reference the list gives the order of the readable elements, and the element that
	 * the run cannot read stays at its stored place.
	 */
	public void testAnOrderedReferenceKeepsTheHiddenElementAtItsPlace() {
		TLObject first = member("first");
		TLObject hidden = member("hidden");
		TLObject last = member("last");
		TLObject team = newObject(TEAM, "queue", List.of(first, hidden, last));

		ToolResult result = update(context(new DenyRead(hidden)), team,
			values("queue", List.of(idOf(last), idOf(first))));

		assertSucceeded(result);
		assertEquals(List.of(last, hidden, first), List.copyOf(stored(team, "queue")));
		assertNoSignOf(hidden, result);
	}

	/**
	 * The run sees no target where the stored target is one that it cannot read. So null is no change
	 * there, and the target stays.
	 */
	public void testNullKeepsASingleTargetTheRunCannotRead() {
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM, "lead", hidden);

		ToolResult result = update(context(new DenyRead(hidden)), team, values("lead", null));

		assertSucceeded(result);
		assertContains("No change", result.text());
		assertEquals(hidden, team.tValue(part(team, "lead")));
		assertNoSignOf(hidden, result);
	}

	/**
	 * A new target replaces a target that the run cannot read: the reference holds one target, and a
	 * refusal would tell the model that there is one.
	 */
	public void testANewTargetReplacesASingleTargetTheRunCannotRead() {
		TLObject hidden = member("hidden");
		TLObject lead = member("lead");
		TLObject team = newObject(TEAM, "lead", hidden);

		ToolResult result = update(context(new DenyRead(hidden)), team, values("lead", idOf(lead)));

		assertSucceeded(result);
		assertEquals(lead, team.tValue(part(team, "lead")));
		assertNoSignOf(hidden, result);
	}

	/**
	 * (i) Writing a reference with only the readable element removes the element the run may discover
	 * but not read - a read shows it - and keeps the one it may not discover, at its place.
	 */
	public void testWritingTheReadableElementRemovesTheDiscoverableAndKeepsTheHidden() {
		TLObject readable = member("readable");
		TLObject discovered = member("discovered");
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM, "queue", List.of(readable, discovered, hidden));

		ToolResult result = update(context(new DiscoverOnly(discovered, hidden)), team,
			values("queue", List.of(idOf(readable))));

		assertSucceeded(result);
		assertEquals(List.of(readable, hidden), List.copyOf(stored(team, "queue")));
		assertContains(idOf(discovered), result.text());
		assertNoSignOf(hidden, result);
	}

	/** (j) A reference may be set to an object the run may discover but not read. */
	public void testAReferenceMayPointToADiscoverableObject() {
		TLObject discovered = member("discovered");
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM);

		ToolResult result = update(context(new DiscoverOnly(discovered, hidden)), team,
			values("lead", idOf(discovered)));

		assertSucceeded(result);
		assertEquals(discovered, team.tValue(part(team, "lead")));
	}

	/**
	 * (j) A reference to an object the run may not discover is refused with the answer to an
	 * identifier that names nothing, and nothing is written.
	 */
	public void testAReferenceToAnUndiscoverableObjectIsRefusedLikeAnUnknownId() {
		TLObject discovered = member("discovered");
		TLObject hidden = member("hidden");
		TLObject team = newObject(TEAM);
		String hiddenId = idOf(hidden);
		String unknownId = hiddenId.replaceAll("[0-9]+$", "999999999");
		assertFalse(unknownId, hiddenId.equals(unknownId));

		ToolResult toHidden = update(context(new DiscoverOnly(discovered, hidden)), team, values("lead", hiddenId));
		ToolResult toUnknown = update(context(new DiscoverOnly(discovered, hidden)), team, values("lead", unknownId));

		assertTrue(toHidden.text(), toHidden.failed());
		assertEquals(toUnknown.text().replace(unknownId, "<id>"), toHidden.text().replace(hiddenId, "<id>"));
		assertNull(team.tValue(part(team, "lead")));
		assertFalse(toHidden.text(), toHidden.text().contains((String) hidden.tValue(part(hidden, "name"))));
	}

	/**
	 * A run that may write a reference but not read it sees none of its elements: each stored element
	 * stays, and the elements of the call are added.
	 */
	public void testAReferenceTheRunMayNotReadKeepsEveryElement() {
		TLObject kept = member("kept");
		TLObject added = member("added");
		TLObject team = newObject(TEAM, "members", Set.of(kept));

		ToolResult result = update(context(new DenyReadAttribute(team, part(team, "members"))), team,
			values("members", List.of(idOf(added))));

		assertSucceeded(result);
		assertEquals(Set.of(kept, added), Set.copyOf(stored(team, "members")));
		assertNoSignOf(kept, result);
	}

	/**
	 * A run that may write a single-valued reference but not read it sees no value there, so null is
	 * no request to keep the target: it clears the reference, as each call is a change.
	 */
	public void testNullClearsASingleReferenceTheRunMayNotRead() {
		TLObject lead = member("lead");
		TLObject team = newObject(TEAM, "lead", lead);

		ToolResult result = update(context(new DenyReadAttribute(team, part(team, "lead"))), team,
			values("lead", null));

		assertSucceeded(result);
		assertContains("Changed 1 attribute", result.text());
		assertNull(team.tValue(part(team, "lead")));
		assertNoSignOf(lead, result);
	}

	/** The parts of an object are changed with createObject and deleteObject, not with a new list. */
	public void testACompositionIsRefused() {
		assertSucceeded(create(ORDER, values("number", "A-30489", "lines", List.of(
			newPart(null, values("product", "Tea"))))));
		TLObject order = only(ORDER, "number", "A-30489");
		List<?> lines = List.copyOf((Collection<?>) order.tValue(part(order, "lines")));

		ToolResult result = update(order, values("lines", List.of()));

		assertRefused(result, "createObject");
		assertEquals(lines, List.copyOf((Collection<?>) order.tValue(part(order, "lines"))));
		delete(order);
	}

	/**
	 * An attribute that the run may write but not read has no value that the run can read. So a call
	 * with the stored value is a change, as each other call: "No change" would tell the model the
	 * stored value.
	 */
	public void testAProbeWithTheStoredValueOfAnAttributeTheRunMayNotReadIsAChange() {
		Agent agent = agent("secret-stored");

		ToolResult result = update(context(new DenyReadAttribute(agent, part(agent, "description"))), agent,
			values("description", "secret-stored"));

		assertSucceeded(result);
		assertContains("Changed 1 attribute", result.text());
		assertFalse("The answer must not show the value: " + result.text(), result.text().contains("secret-stored"));
		assertEquals("secret-stored", agent.getDescription());
	}

	/**
	 * In a system context the engine grants every right whoever the run is for, and records the
	 * system as the author: no write is made there.
	 */
	public void testASystemContextIsRefused() {
		Agent agent = agent("kept");
		ToolResult result = ThreadContext.inSystemContext(TestObjectEditTool.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				ToolResult refused = _tool.updateObject(idOf(agent), values("description", "x"), ToolContext.EMPTY);
				tx.commit();
				return refused;
			}
		});

		assertRefused(result, "system context");
		assertEquals("kept", agent.getDescription());
	}

	// -- create --

	/** A new object gets every value of the call, typed, and its identifier is in the answer. */
	public void testCreateSetsTypedValues() {
		ToolResult result = create(MEMORY_TYPE, values(
			"owner", idOf(_owner),
			"kind", "FACT",
			"text", "Prefers short answers.",
			"createdAt", "2027-05-14T09:30:00+02:00"));

		assertSucceeded(result);
		TLObject created = onlyMemoryOf(_owner, "Prefers short answers.");
		assertEquals(_owner, created.tValue(part(created, "owner")));
		assertEquals("FACT", ((com.top_logic.model.TLClassifier) created.tValue(part(created, "kind"))).getName());
		assertEquals(Date.from(OffsetDateTime.parse("2027-05-14T09:30:00+02:00").toInstant()),
			created.tValue(part(created, "createdAt")));
		assertContains(idOf(created), result.text());
		delete(created);
	}

	/** A missing mandatory value creates nothing, and the answer names what the type needs. */
	public void testCreateWithoutAMandatoryValueCreatesNothing() {
		int before = memories().size();

		Refused result = refused(() -> create(MEMORY_TYPE, values("kind", "FACT", "text", "Incomplete.")));

		ApplicationRefusal refusal = result.refusal();
		assertEquals(MEMORY_TYPE, refusal.getType());
		assertTrue("The owner is missing: " + result.text(), attributes(refusal).contains("owner"));
		assertTrue("The mandatory attributes are listed: " + result.text(), refusal.getMandatory().stream()
			.anyMatch(mandatory -> mandatory.getAttributes().contains("owner")));
		assertEquals("No object may be left behind.", before, memories().size());
	}

	/** An enumeration value that does not exist is refused with the ones that do. */
	public void testAnUnknownEnumerationValueListsTheValidOnes() {
		ToolResult result = create(MEMORY_TYPE, values("owner", idOf(_owner), "kind", "OPINION",
			"text", "x", "createdAt", "2027-05-14T09:30"));

		assertRefused(result, "'kind'");
		assertContains("PREFERENCE", result.text());
		assertContains("FACT", result.text());
	}

	/** A reference to an object the account may not read is refused like one to nothing. */
	public void testAReferenceToAnUnreadableObjectIsRefused() {
		int before = memories().size();

		ToolResult result = create(context(new DenyRead(_owner)), MEMORY_TYPE, values("owner", idOf(_owner),
			"kind", "FACT", "text", "x", "createdAt", "2027-05-14T09:30"));

		assertRefused(result, "not found");
		assertEquals(before, memories().size());
	}

	/** A name where an id belongs is refused with the type the reference takes, to look it up in. */
	public void testANameForAReferenceNamesTheTypeToLookIn() {
		ToolResult result = create(MEMORY_TYPE, values("owner", "Smith", "kind", "FACT", "text", "x",
			"createdAt", "2027-05-14T09:30"));

		assertRefused(result, "'owner' refers to an object of type 'tl.accounts:Person'");
	}

	/** Creating is its own right, asked before anything exists. */
	public void testCreateWithoutTheRightCreatesNothing() {
		int before = memories().size();

		ToolResult result = create(context(new DenyCreate()), MEMORY_TYPE, values("owner", idOf(_owner),
			"kind", "FACT", "text", "x", "createdAt", "2027-05-14T09:30"));

		assertRefused(result, "may not create");
		assertEquals(before, memories().size());
	}

	/** A type that does not exist, and one that is not a class, are refused with what to pass. */
	public void testCreateOfSomethingThatIsNotAConcreteClass() {
		assertRefused(create("tl.ai.core:NoSuchType", Map.of()), "There is no type");
		assertRefused(create("tl.ai.execution:MemoryKind", Map.of()), "not a class");
	}

	// -- create with parts --

	/**
	 * An object whose parts are mandatory is created with them, in one call. Before, it could not be
	 * created at all: its parts were refused in 'values', and the object alone broke its own rule.
	 */
	public void testAnOrderIsCreatedWithItsMandatoryLinesInOneCall() {
		ToolResult result = create(ORDER, values("number", "A-17", "lines", List.of(
			newPart(null, values("product", "Tea", "quantity", 2)),
			newPart(null, values("product", "Milk")))));

		assertSucceeded(result);
		TLObject order = only(ORDER, "number", "A-17");
		List<?> lines = List.copyOf((Collection<?>) order.tValue(part(order, "lines")));
		assertEquals(2, lines.size());
		TLObject tea = (TLObject) lines.get(0);
		assertEquals("Tea", tea.tValue(part(tea, "product")));
		assertEquals(2, ((Number) tea.tValue(part(tea, "quantity"))).intValue());
		assertEquals("Milk", ((TLObject) lines.get(1)).tValue(part(tea, "product")));
		assertContains("Created 3 objects", result.text());
		assertContains(idOf(tea), result.text());
		delete(order);
	}

	/** Without its mandatory parts the object is not created, and the answer names the part. */
	public void testAnOrderWithoutLinesIsNotCreated() {
		int before = instances(ORDER).size();

		Refused result = refused(() -> create(ORDER, values("number", "A-18")));

		ApplicationRefusal refusal = result.refusal();
		assertEquals(ORDER, refusal.getType());
		assertEquals(List.of("lines"), attributes(refusal));
		assertTrue("The mandatory attributes of the order are listed: " + result.text(),
			refusal.getMandatory().stream().anyMatch(
				mandatory -> mandatory.getType().equals(ORDER) && mandatory.getAttributes().contains("lines")));
		assertEquals(before, instances(ORDER).size());
	}

	/**
	 * Optional parts of several kinds and a single part come in the same call: a folder with a
	 * letter, a memo and a cover is one call and one approval, not four.
	 */
	public void testAFolderIsCreatedWithItsDocumentsAndItsCover() {
		ToolResult result = create(FOLDER, values("name", "Contracts",
			"documents", List.of(
				newPart(LETTER, values("title", "Offer")),
				newPart(MEMO, values("title", "Call notes"))),
			"cover", newPart(null, values("text", "Blue"))));

		assertSucceeded(result);
		TLObject folder = only(FOLDER, "name", "Contracts");
		List<String> kinds = ((Collection<?>) folder.tValue(part(folder, "documents"))).stream()
			.map(document -> TLModelUtil.qualifiedName(((TLObject) document).tType()))
			.toList();
		assertEquals(List.of(LETTER, MEMO), kinds);
		TLObject cover = (TLObject) folder.tValue(part(folder, "cover"));
		assertEquals("Blue", cover.tValue(part(cover, "text")));
		assertContains("Created 4 objects", result.text());
		delete(folder);
	}

	/** An object is still created inside one that exists, by naming that one as its container. */
	public void testAPartIsCreatedInAnExistingObject() {
		ToolResult folder = create(FOLDER, values("name", "Existing"));
		TLObject existing = only(FOLDER, "name", "Existing");

		ToolResult letter =
			call(() -> _tool.createObject(LETTER, values("title", "Late"), idOf(existing), null, ToolContext.EMPTY));

		assertSucceeded(folder);
		assertSucceeded(letter);
		Collection<?> documents = (Collection<?>) existing.tValue(part(existing, "documents"));
		assertEquals(1, documents.size());
		delete(existing);
	}

	/** A part of a reference that holds several kinds names its kind; without it, the kinds are listed. */
	public void testAPartOfSeveralPossibleKindsNeedsItsType() {
		int before = instances(FOLDER).size();

		ToolResult result = create(FOLDER, values("name", "Untyped",
			"documents", List.of(newPart(null, values("title", "Offer")))));

		assertRefused(result, "'documents'");
		assertContains(LETTER, result.text());
		assertContains(MEMO, result.text());
		assertEquals(before, instances(FOLDER).size());
	}

	/** Every wrong value of every part is reported at once, each with the part it belongs to. */
	public void testWrongValuesInPartsAreNamedWithTheirPlace() {
		int before = instances(ORDER).size();

		ToolResult result = create(ORDER, values("number", "A-19", "lines", List.of(
			newPart(null, values("product", "Tea", "quantity", "many")),
			newPart(null, values("product", "Milk", "colour", "white")))));

		assertRefused(result, "'lines' object 1");
		assertContains("'quantity'", result.text());
		assertContains("'lines' object 2", result.text());
		assertContains("'colour'", result.text());
		assertEquals(before, instances(ORDER).size());
	}

	/**
	 * A part that breaks a rule undoes the whole tree: the order and its first line are gone as well,
	 * and the answer names the attribute of the line that is missing.
	 */
	public void testAPartThatBreaksARuleUndoesTheWholeTree() {
		int orders = instances(ORDER).size();
		int lines = instances(ORDER_LINE).size();

		Refused result = refused(() -> create(ORDER, values("number", "A-20", "lines", List.of(
			newPart(null, values("product", "Tea")),
			newPart(null, values("quantity", 3))))));

		Reason reason = result.refusal().getReasons().get(0);
		assertEquals("product", reason.getAttribute());
		assertEquals("'lines' object 2", reason.getPlace());
		assertEquals(orders, instances(ORDER).size());
		assertEquals(lines, instances(ORDER_LINE).size());
	}

	/**
	 * Every object of the tree is asked for: a part the account may not add, or of a type it may not
	 * create, refuses the call, and nothing is created.
	 */
	public void testEveryPartIsAskedForTheRightToCreateIt() {
		int before = instances(FOLDER).size();

		ToolResult notIn = create(context(new DenyCreateIn("documents")), FOLDER, values("name", "Guarded",
			"documents", List.of(newPart(LETTER, values("title", "Offer")))));
		ToolResult notOfType = create(context(new DenyCreateOf(MEMO)), FOLDER, values("name", "Guarded",
			"documents", List.of(newPart(MEMO, values("title", "Call notes")))));

		assertRefused(notIn, "'documents'");
		assertRefused(notOfType, MEMO);
		assertEquals(before, instances(FOLDER).size());
	}

	/**
	 * A composition is asked for the type actually put into it, not for its declared target type: a
	 * letter may be refused where a memo of the same folder is not.
	 */
	public void testAPartIsAskedForAsItsOwnType() {
		int before = instances(FOLDER).size();

		ToolResult letter = create(context(new DenyCreateInAs("documents", LETTER)), FOLDER,
			values("name", "Typed", "documents", List.of(newPart(LETTER, values("title", "Offer")))));
		ToolResult memo = create(context(new DenyCreateInAs("documents", LETTER)), FOLDER,
			values("name", "Typed", "documents", List.of(newPart(MEMO, values("title", "Call notes")))));

		assertRefused(letter, "'documents'");
		assertSucceeded(memo);
		assertEquals(before + 1, instances(FOLDER).size());
		delete(only(FOLDER, "name", "Typed"));
	}

	/**
	 * An initial value the account may not set refuses the call, whether it is the object's own or a
	 * part's, and nothing is created. The question is asked once the part stands in its container,
	 * where an access parent leads.
	 */
	public void testAnInitialValueTheAccountMayNotSetCreatesNothing() {
		int folders = instances(FOLDER).size();
		DenyInitial denyTitle = new DenyInitial("title", new ArrayList<>());

		ToolResult own = create(context(new DenyInitial("name", new ArrayList<>())), FOLDER,
			values("name", "Guarded"));
		ToolResult ofAPart = create(context(denyTitle), FOLDER, values("name", "Guarded",
			"documents", List.of(newPart(LETTER, values("title", "Offer")))));

		assertRefused(own, "may not set 'name'");
		assertRefused(ofAPart, "may not set 'title'");
		assertContains("'documents' object 1", ofAPart.text());
		assertEquals(folders, instances(FOLDER).size());
		assertEquals("The part was asked about in its container.", List.of(FOLDER), denyTitle.containers());
	}

	/** Parts nest three levels below the object created, and not deeper. */
	public void testPartsNestOnlySoDeep() {
		int before = instances(FOLDER).size();

		ToolResult deepest = create(FOLDER, values("name", "Level 0", "folders", List.of(folder(1, 3))));
		assertSucceeded(deepest);
		delete(only(FOLDER, "name", "Level 0"));
		ToolResult tooDeep = create(FOLDER, values("name", "Level 0", "folders", List.of(folder(1, 4))));

		assertRefused(tooDeep, "3 levels");
		assertEquals(before, instances(FOLDER).size());
	}

	// -- delete --

	/** The object is gone after the turn commits. */
	public void testDelete() {
		Agent agent = agent("doomed");

		ToolResult result = call(() -> _tool.deleteObject(idOf(agent), ToolContext.EMPTY));

		assertSucceeded(result);
		assertContains("Deleted 1 object", result.text());
		assertFalse(agent.tValid());
	}

	/** Deleting is its own right; without it the object stays. */
	public void testDeleteWithoutTheRightKeepsTheObject() {
		Agent agent = agent("kept");

		ToolResult result = call(() -> _tool.deleteObject(idOf(agent), context(new DenyDelete(agent))));

		assertRefused(result, "may not delete");
		assertTrue(agent.tValid());
		delete(agent);
	}

	/**
	 * The application's veto against a deletion reaches the model as the message of a structured
	 * refusal, in the language of the run's user, and the object stays.
	 */
	public void testADeletionVetoIsReportedInTheUsersLanguage() {
		assertSucceeded(create(ARCHIVE, values("name", "Vetoed", "kept", true)));
		TLObject archive = only(ARCHIVE, "name", "Vetoed");

		ToolResult result = inGerman(() -> call(() -> _tool.deleteObject(idOf(archive), ToolContext.EMPTY)));

		ApplicationRefusal refusal = refusal(result);
		assertEquals(ReadFilter.forSecurity(ModelSecurity.UNCHECKED).disclose(archive), refusal.getObject());
		assertEquals(List.of(Resources.getInstance(Locale.GERMAN).getString(I18NConstants.ARCHIVE_IS_KEPT)),
			refusal.getReasons().stream().map(Reason::getText).toList());
		assertTrue(archive.tValid());

		assertSucceeded(update(archive, values("kept", false)));
		delete(archive);
	}

	// -- conversion --

	/** A whole number is accepted as a number and as its text, a fraction is not. */
	public void testWholeNumbers() {
		TLStructuredTypePart tokens = typePart("tl.ai.execution:AgentExecution#inputTokens");

		assertEquals(Long.valueOf(450), AttributeValues.convert(tokens, Integer.valueOf(450), ModelSecurity.UNCHECKED));
		assertEquals(Long.valueOf(450), AttributeValues.convert(tokens, "450", ModelSecurity.UNCHECKED));
		assertEquals(Long.valueOf(450), AttributeValues.convert(tokens, Double.valueOf(450.0), ModelSecurity.UNCHECKED));
		assertConversionRefused(tokens, Double.valueOf(4.5), "whole number");
		assertConversionRefused(tokens, "450 EUR", "without unit");
	}

	/** A point in time without an offset is read in the user's time zone. */
	public void testADateTimeWithoutOffsetIsTheUsersTime() {
		TLStructuredTypePart created = typePart(MEMORY_TYPE + "#createdAt");
		ZoneId zone = com.top_logic.basic.thread.ThreadContext.getTimeZone().toZoneId();

		Object value = AttributeValues.convert(created, "2027-05-14T09:30", ModelSecurity.UNCHECKED);

		assertEquals(Date.from(LocalDate.of(2027, 5, 14).atTime(9, 30).atZone(zone).toInstant()), value);
		assertConversionRefused(created, "next Tuesday", "ISO");
	}

	/** One value for an attribute holding several is refused, a list of one for a single one is not. */
	public void testMultiplicity() {
		TLStructuredTypePart tools = typePart(AGENT_TYPE + "#tools");
		TLStructuredTypePart description = typePart(AGENT_TYPE + "#description");

		assertConversionRefused(tools, "single", "pass a list");
		assertEquals("x", AttributeValues.convert(description, List.of("x"), ModelSecurity.UNCHECKED));
		assertConversionRefused(description, List.of("x", "y"), "one value");
	}

	// -- what the model is offered --

	/**
	 * The three tools under the names the shipped configuration offers to Albert: the names are a wire
	 * contract with {@code tl-ai-core.conf.config.xml}.
	 */
	public void testTheToolsAndTheirContract() {
		for (String name : List.of("updateObject", "createObject", "deleteObject")) {
			Tool tool = tool(name);
			assertEquals(name + " writes shared data and asks for approval.", ToolMode.DATA_WRITE, tool.mode());
			assertEquals(name + " is granted with the data.write capability.", ToolGroups.DATA_WRITE, tool.group());
		}
		assertEquals(3, AnnotatedTools.from(_tool).size());
		String create = tool("createObject").schema().inputSchemaJson();
		for (String parameter : List.of("type", "values", "container", "containerReference")) {
			assertContains(parameter, create);
		}
		String update = tool("updateObject").schema().inputSchemaJson();
		assertContains("\"values\":{\"type\":\"object\"", update.replace(" ", ""));
	}

	/** The values reach the tool as an object, also when the model sends them as a JSON text. */
	public void testValuesArriveThroughTheToolDispatch() {
		Agent agent = agent("before");
		Map<String, Object> args = new HashMap<>();
		args.put("id", idOf(agent));
		args.put("values", "{\"description\": \"after\"}");

		ToolResult result = call(() -> tool("updateObject").execute(args, ToolContext.EMPTY));

		assertSucceeded(result);
		assertEquals("after", agent.getDescription());
	}

	// -- commit messages --

	/** An update is logged with the label of the object it changes. */
	public void testTheUpdateIsLoggedWithTheObjectsLabel() {
		Agent agent = agent("before");

		ResKey message = commitMessage("updateObject", Map.of("id", idOf(agent), "values", values("description", "x")));

		assertEquals(OBJECT_UPDATED__OBJECT.fill(MetaLabelProvider.INSTANCE.getLabel(agent)), message);
	}

	/** A creation is logged with the type and, where the call gives one, the new object's name. */
	public void testTheCreationIsLoggedWithTypeAndName() {
		TLClass agentType = (TLClass) TLModelUtil.findType(AGENT_TYPE);
		TLClass memoryType = (TLClass) TLModelUtil.findType(MEMORY_TYPE);

		assertEquals(
			OBJECT_CREATED__TYPE_NAME.fill(TLModelNamingConvention.getTypeLabelKey(agentType), "Planner"),
			commitMessage("createObject", Map.of("type", AGENT_TYPE, "values", values("Name", "Planner"))));
		assertEquals(OBJECT_CREATED__TYPE.fill(TLModelNamingConvention.getTypeLabelKey(memoryType)),
			commitMessage("createObject", Map.of("type", MEMORY_TYPE, "values", values("text", "x"))));
	}

	/**
	 * A deletion is logged with the label of the object, read before it is gone; an identifier that
	 * names nothing is logged as it is, and describing the call does not fail.
	 */
	public void testTheDeletionIsLoggedWithTheObjectsLabel() {
		Agent agent = agent("doomed");

		assertEquals(OBJECT_DELETED__OBJECT.fill(MetaLabelProvider.INSTANCE.getLabel(agent)),
			commitMessage("deleteObject", Map.of("id", idOf(agent))));
		assertEquals(OBJECT_DELETED__OBJECT.fill("Agent:no-such-id"),
			commitMessage("deleteObject", Map.of("id", "Agent:no-such-id")));
	}

	/**
	 * The person asked to approve a call reads what it changes in their own language, with the object
	 * named by its label rather than by its id; a call the tool can only describe by its name has no
	 * summary.
	 */
	public void testTheApprovalSummaryNamesTheObjectInTheUsersLanguage() {
		Agent agent = agent("doomed");
		ToolCall call = new ToolCall("call-1", "deleteObject", "{\"id\":\"" + idOf(agent) + "\"}");

		String summary = TLContextManager.inPersonContext(_owner,
			() -> inGerman(() -> ToolCatalog.approvalSummary(tool("deleteObject"), call, ToolContext.EMPTY)));

		assertEquals(Resources.getInstance(Locale.GERMAN).getString(
			OBJECT_DELETED__OBJECT.fill(MetaLabelProvider.INSTANCE.getLabel(agent))), summary);
		assertNull(ToolCatalog.approvalSummary(tool("deleteObject"),
			new ToolCall("call-2", "deleteObject", "not json"), ToolContext.EMPTY));
	}

	/**
	 * The approval a run asks for an update carries the summary that names the object: the path of
	 * a chat run, an {@link AgentLoop} with the tool from its catalog, not the summary asked
	 * directly.
	 */
	public void testTheApprovalOfAnUpdateInARunNamesTheObject() {
		Agent agent = agent("before");
		ToolCatalog catalog = new ToolCatalog();
		for (Tool candidate : AnnotatedTools.from(_tool)) {
			catalog.register(candidate);
		}
		catalog.freeze();
		ToolCall call = new ToolCall("call-1", "updateObject",
			"{\"id\":\"" + idOf(agent) + "\",\"values\":{\"description\":\"after\"}}");
		AgentLoop loop = new AgentLoop(new AgentParams("test-model", "You edit.", 4,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS),
			new ScriptedModel(Script.inOrder(Reply.of(call), Reply.text("Done."))), catalog);
		List<AgentEvent.ApprovalRequired> asked = new ArrayList<>();
		ToolContext context = new ToolContext(context(ModelSecurity.UNCHECKED).security(),
			ApprovalCallback.AUTO_APPROVE);

		TLContextManager.inPersonContext(_owner, () -> loop.run(conversation("Change the description."),
			context, event -> {
				if (event instanceof AgentEvent.ApprovalRequired required) {
					asked.add(required);
				}
			}));

		assertEquals(1, asked.size());
		assertEquals(TLContextManager.inPersonContext(_owner, () -> Resources.getInstance().getString(
			OBJECT_UPDATED__OBJECT.fill(MetaLabelProvider.INSTANCE.getLabel(agent)))), asked.get(0).summary());
	}

	private static Conversation conversation(String text) {
		Conversation conversation = new Conversation();
		conversation.add(new UserMessage("u1", Instant.now(), List.of(new TextContent(text))));
		return conversation;
	}

	private ResKey commitMessage(String toolName, Map<String, Object> arguments) {
		return TLContextManager.inPersonContext(_owner,
			() -> tool(toolName).commitMessage(arguments, ToolContext.EMPTY));
	}

	// -- helpers --

	private Tool tool(String name) {
		for (Tool candidate : AnnotatedTools.from(_tool)) {
			if (name.equals(candidate.name())) {
				return candidate;
			}
		}
		fail("No tool named '" + name + "'.");
		return null;
	}

	/** A document is created by createDocument only, even for an account that may create one. */
	public void testADocumentIsNotCreatedWithCreateObject() {
		int before = instances(DOCUMENT).size();

		assertRefused(create(DOCUMENT, values("title", "Q3", "kind", "markdown", "source", "# Q3")),
			"createDocument");

		assertEquals(before, instances(DOCUMENT).size());
	}

	/** updateObject runs the new script and stores its file; a script that fails changes nothing. */
	public void testUpdatingTheScriptOfADocumentMakesItsFile() {
		GeneratedDocument document = scriptDocument("binary(name: \"notes.txt\", data: \"One\")");

		String changed = "binary(name: \"two.txt\", data: \"Two\")";
		assertSucceeded(update(document, values(GeneratedDocument.SOURCE_ATTR, changed)));
		assertEquals(changed, document.getSource());
		assertEquals("two.txt", document.getFile().getName());

		assertRefused(update(document, values(GeneratedDocument.SOURCE_ATTR, "\"no file\"")), "nothing was changed");
		assertEquals(changed, document.getSource());
		assertEquals("two.txt", document.getFile().getName());

		assertRefused(update(document, values(GeneratedDocument.FILE_ATTR, "x.txt")), "is made from its source");
		assertEquals("two.txt", document.getFile().getName());
	}

	/** A change of the kind writes the source again: a text that becomes a script makes its file. */
	public void testChangingTheKindOfADocumentRunsItsSource() {
		GeneratedDocument document = scriptDocument("binary(name: \"notes.txt\", data: \"One\")");

		assertSucceeded(update(document, values(GeneratedDocument.KIND_ATTR, "markdown")));
		assertNull("A text stores no file.", document.getFile());

		assertSucceeded(update(document, values(GeneratedDocument.KIND_ATTR, "script")));
		assertEquals("notes.txt", document.getFile().getName());

		assertSucceeded(update(document, values(GeneratedDocument.SOURCE_ATTR, "# Notes",
			GeneratedDocument.KIND_ATTR, "markdown")));
		assertRefused(update(document, values(GeneratedDocument.KIND_ATTR, "script")), "nothing was changed");
		assertEquals("markdown", document.getKind().getName());
	}

	// -- files --

	/**
	 * The identifier of a file sets the attribute to the file with its name, type and content. The
	 * answer describes the file and does not contain its content.
	 */
	public void testAFileIsSetByTheIdentifierOfItsObject() throws Exception {
		TLObject dossier = newObject(DOSSIER, "name", "D1");

		ToolResult set = update(dossier, values("contract", idOf(file("one.txt", "first-content"))));
		assertSucceeded(set);
		assertFile("one.txt", "first-content", dossier.tValueByName("contract"));
		assertContains("\"to\":{\"name\":\"one.txt\",\"contentType\":\"text/plain\",\"size\":13}", compact(set));

		ToolResult replaced = update(dossier, values("contract", idOf(file("two.txt", "second-content"))));
		assertSucceeded(replaced);
		assertFile("two.txt", "second-content", dossier.tValueByName("contract"));
		assertContains("\"from\":{\"name\":\"one.txt\"", compact(replaced));
		assertFalse(replaced.text(), (set.text() + replaced.text()).contains("-content"));
	}

	/** A new object takes a file like a change does, and its answer does not contain the content. */
	public void testANewObjectTakesFiles() throws Exception {
		ToolResult result = create(DOSSIER, values("name", "D2", "contract", idOf(file("one.txt", "first-content")),
			"appendices", List.of(idOf(file("b.bin", "content-b")), idOf(file("a.bin", "content-a")))));

		assertSucceeded(result);
		TLObject dossier = only(DOSSIER, "name", "D2");
		assertFile("one.txt", "first-content", dossier.tValueByName("contract"));
		List<?> appendices = List.copyOf(stored(dossier, "appendices"));
		assertEquals(2, appendices.size());
		assertFile("b.bin", "content-b", appendices.get(0));
		assertFile("a.bin", "content-a", appendices.get(1));
		assertFalse(result.text(), result.text().contains("-content") || result.text().contains("content-"));
	}

	/** A file that the attribute does not take is refused with the allowed types. */
	public void testAFileOfAnotherTypeIsRefusedWithTheAllowedTypes() {
		TLObject dossier = newObject(DOSSIER, "name", "D3");

		ToolResult result = update(dossier, values("contract", idOf(file("photo.png", "x"))));

		assertRefused(result, "*.txt, application/pdf");
		assertContains("'photo.png'", result.text());
		assertNull(dossier.tValueByName("contract"));

		assertSucceeded(update(dossier, values("contract", idOf(file("scan.pdf", "x")))));
		assertRefused(update(dossier, values("note", idOf(file("scan.pdf", "x")))), "text/*");
	}

	/**
	 * A file above the limit of the attribute, of its type or of the application is refused with the
	 * limit. A file of exactly that size is stored.
	 */
	public void testATooLargeFileIsRefusedWithTheLimit() {
		TLObject dossier = newObject(DOSSIER, "name", "D4");

		assertRefused(update(dossier, values("contract", idOf(file("a.txt", "x".repeat(10 * 1024 + 1))))),
			"at most 10240 bytes");
		assertRefused(update(dossier, values("note", idOf(file("a.txt", "x".repeat(11))))), "at most 10 bytes");
		assertEquals("The application-wide limit of the test.", 100 * 1024, UploadSupport.maxUploadSize());
		assertRefused(update(dossier, values("scan", idOf(file("a.txt", "x".repeat(100 * 1024 + 1))))),
			"at most 102400 bytes");
		assertRefused(update(dossier, values("appendices",
			List.of(idOf(file("a.txt", "x")), idOf(file("b.txt", "x".repeat(100 * 1024 + 1)))))), "'b.txt'");
		for (String attribute : List.of("contract", "note", "scan")) {
			assertNull(dossier.tValueByName(attribute));
		}
		assertEquals(0, stored(dossier, "appendices").size());

		assertSucceeded(update(dossier, values("contract", idOf(file("a.txt", "x".repeat(10 * 1024))),
			"note", idOf(file("a.txt", "x".repeat(10))), "scan", idOf(file("a.txt", "x".repeat(100 * 1024))))));
	}

	/**
	 * A file the run cannot read, an expired one, an object without a file and an identifier that
	 * names nothing are refused in the same words.
	 */
	public void testEveryUnusableFileIsRefusedAlike() {
		TLObject dossier = newObject(DOSSIER, "name", "D5");
		AgentFile foreign = file("foreign.txt", "x");
		AgentFile deleted = file("deleted.txt", "x");
		String unknown = idOf(deleted);
		delete(deleted);

		String expected = fileRefusal(ToolContext.EMPTY, dossier, unknown);
		assertEquals(expected, fileRefusal(context(new DenyRead(foreign)), dossier, idOf(foreign)));
		assertEquals(expected, fileRefusal(ToolContext.EMPTY, dossier,
			idOf(file("expired.txt", "x", new Date(System.currentTimeMillis() - 1)))));
		assertEquals(expected, fileRefusal(ToolContext.EMPTY, dossier, idOf(agentFile("empty.txt", null, null))));
		assertNull(dossier.tValueByName("contract"));
	}

	private String fileRefusal(ToolContext context, TLObject target, String id) {
		ToolResult result = update(context, target, values("contract", id));
		assertTrue(result.text(), result.failed());
		return result.text().replace(id, "ID");
	}

	/** The content of a file is no value, and a refusal does not repeat it. */
	public void testTheContentOfAFileIsRefused() {
		TLObject dossier = newObject(DOSSIER, "name", "D6");
		String content = "SGVsbG8gV29ybGQh".repeat(50);

		ToolResult text = update(dossier, values("contract", content));
		assertRefused(text, "never the content");
		assertFalse(text.text(), text.text().contains(content));

		assertRefused(update(dossier, values("contract", Map.of("name", "a.txt", "data", content))),
			"pass the identifier");
		assertNull(dossier.tValueByName("contract"));
	}

	/** <code>null</code> clears a file, and a mandatory one stays. */
	public void testNullClearsAFileThatIsNotMandatory() throws Exception {
		TLObject dossier = newObject(DOSSIER, "name", "D7");
		assertSucceeded(update(dossier, values("contract", idOf(file("one.txt", "x")),
			"appendices", List.of(idOf(file("two.txt", "y"))))));

		assertSucceeded(update(dossier, values("contract", null, "appendices", List.of())));
		assertNull(dossier.tValueByName("contract"));
		assertEquals(0, stored(dossier, "appendices").size());

		assertEquals(List.of("document"),
			attributes(refused(() -> create(CERTIFICATE, values("document", null))).refusal()));
		assertSucceeded(create(CERTIFICATE, values("document", idOf(file("cert.txt", "certified")))));
		TLObject certificate = instances(CERTIFICATE).get(0);
		assertEquals(List.of("document"),
			attributes(refused(() -> update(certificate, values("document", null))).refusal()));
		assertFile("cert.txt", "certified", certificate.tValueByName("document"));
	}

	/** A call that breaks another rule of the model changes no file. */
	public void testFilesStayWhenTheCallIsRefused() throws Exception {
		TLObject dossier = newObject(DOSSIER, "name", "D8");
		assertSucceeded(update(dossier, values("contract", idOf(file("one.txt", "1")),
			"appendices", List.of(idOf(file("two.txt", "2".repeat(8000))), idOf(file("three.txt", "3"))))));

		refused(() -> update(dossier, values("name", null, "contract", idOf(file("x.txt", "x")),
			"appendices", List.of(idOf(file("y.txt", "y"))))));

		TLObject reloaded = fromDatabase(dossier);
		assertFile("one.txt", "1", reloaded.tValueByName("contract"));
		List<?> appendices = List.copyOf(stored(reloaded, "appendices"));
		assertEquals(2, appendices.size());
		assertFile("two.txt", "2".repeat(8000), appendices.get(0));
		assertFile("three.txt", "3", appendices.get(1));
	}

	/** The same file is no change; the same content under another name is one. */
	public void testAFileWithAnotherNameIsAChange() throws Exception {
		TLObject dossier = newObject(DOSSIER, "name", "D9");
		AgentFile file = file("one.txt", "same");
		assertSucceeded(update(dossier, values("contract", idOf(file), "appendices", List.of(idOf(file)))));

		assertContains("No change",
			update(dossier, values("contract", idOf(file), "appendices", List.of(idOf(file)))).text());

		AgentFile renamed = file("renamed.txt", "same");
		assertContains("Changed 1 attribute", update(dossier, values("contract", idOf(renamed))).text());
		assertFile("renamed.txt", "same", fromDatabase(dossier).tValueByName("contract"));
		assertContains("Changed 1 attribute", update(dossier, values("appendices", List.of(idOf(renamed)))).text());
		assertFile("renamed.txt", "same", stored(fromDatabase(dossier), "appendices").iterator().next());
	}

	/**
	 * An unordered attribute keeps files with equal content apart, also when a refused write is taken
	 * back.
	 */
	public void testUnorderedFilesWithEqualContent() {
		TLObject dossier = newObject(DOSSIER, "name", "D10");
		AgentFile one = file("one.txt", "same");
		AgentFile two = file("two.txt", "same");
		assertSucceeded(update(dossier, values("photos", List.of(idOf(one), idOf(two)))));
		assertEquals(Set.of("one.txt", "two.txt"), photoNames(dossier));

		assertContains("No change", update(dossier, values("photos", List.of(idOf(two), idOf(one)))).text());

		Map<String, Object> violating = new HashMap<>(values("photos", List.of(idOf(one))));
		violating.put("name", null);
		refused(() -> update(dossier, violating));
		assertEquals(Set.of("one.txt", "two.txt"), photoNames(dossier));

		assertContains("Changed 1 attribute", update(dossier, values("photos", List.of(idOf(two)))).text());
		assertEquals(Set.of("two.txt"), photoNames(dossier));
	}

	private static Set<String> photoNames(TLObject dossier) {
		return stored(fromDatabase(dossier), "photos").stream()
			.map(file -> ((BinaryData) file).getName()).collect(Collectors.toSet());
	}

	/** The attribute keeps its file when the object that carried it is deleted and cleaned up. */
	public void testTheFileOutlivesTheObjectThatCarriedIt() throws Exception {
		for (int size : new int[] { 100, 8000, 80000 }) {
			TLObject dossier = newObject(DOSSIER, "name", "D10");
			String content = "z".repeat(size);
			AgentFile file = file("kept.txt", content);
			assertSucceeded(update(dossier, values("scan", idOf(file), "appendices", List.of(idOf(file)))));

			TestAgentFileCleanup.deleteWithContent(file);
			assertFalse(file.tValid());

			for (TLObject current : List.of(dossier, fromDatabase(dossier))) {
				assertFile("kept.txt", content, current.tValueByName("scan"));
				assertFile("kept.txt", content, stored(current, "appendices").iterator().next());
			}
		}
	}

	/** The given object in the last revision, whose values are read from the database. */
	private static TLObject fromDatabase(TLObject object) {
		return WrapperHistoryUtils.getWrapper(HistoryUtils.getLastRevision(), object);
	}

	private static AgentFile file(String name, String content) {
		return file(name, content, null);
	}

	private static AgentFile file(String name, String content, Date expiresAt) {
		return agentFile(name, BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8),
			"text/plain", name), expiresAt);
	}

	private static AgentFile agentFile(String name, BinaryData content, Date expiresAt) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			AgentFile result = AgentFile.create(_owner, name, content, expiresAt);
			tx.commit();
			return result;
		}
	}

	private static void assertFile(String name, String content, Object value) throws IOException {
		BinaryData file = BinaryData.cast(value);
		assertNotNull(file);
		assertEquals(name, file.getName());
		assertEquals("text/plain", file.getContentType());
		assertEquals(content.length(), file.getSize());
		try (InputStream in = file.getStream()) {
			assertEquals(content, new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
	}

	private static String compact(ToolResult result) {
		return result.text().replaceAll("\\s", "");
	}

	private static GeneratedDocument scriptDocument(String source) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			GeneratedDocument document = TlAiExecutionFactory.getInstance().createGeneratedDocument();
			document.setTitle("Notes");
			document.setKind(DocumentKind.scriptClassifier());
			GeneratedDocuments.writeSource(document, source);
			tx.commit();
			return document;
		}
	}

	private ToolResult update(TLObject target, Map<String, Object> values) {
		return update(ToolContext.EMPTY, target, values);
	}

	private ToolResult update(ToolContext context, TLObject target, Map<String, Object> values) {
		return call(() -> _tool.updateObject(idOf(target), values, context));
	}

	private ToolResult create(String type, Map<String, Object> values) {
		return create(ToolContext.EMPTY, type, values);
	}

	private ToolResult create(ToolContext context, String type, Map<String, Object> values) {
		return call(() -> _tool.createObject(type, values, null, null, context));
	}

	/**
	 * Runs one call as an account, inside a transaction that is committed afterwards - which is what
	 * the agent loop does around a {@code DATA_WRITE} tool call.
	 */
	private static ToolResult call(Supplier<ToolResult> call) {
		return TLContextManager.inPersonContext(_owner, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				ToolResult result = call.get();
				tx.commit();
				return result;
			}
		});
	}

	private static Map<String, Object> values(Object... keysAndValues) {
		Map<String, Object> result = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			result.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return result;
	}

	private static Agent agent(String description) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			Agent agent = TlAiCoreFactory.getInstance().createAgent();
			agent.tUpdate(TlAiCoreFactory.getNameAgentAttr(), "object-edit-" + System.nanoTime());
			agent.setDescription(description);
			tx.commit();
			return agent;
		}
	}

	/** A new member with a name that no answer contains by chance. */
	private static TLObject member(String name) {
		return newObject(MEMBER, "name", name + "-member-" + System.nanoTime());
	}

	/** A new object of the given type with the given values, committed. */
	private static TLObject newObject(String type, Object... namesAndValues) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject result =
				ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
			for (int i = 0; i < namesAndValues.length; i += 2) {
				result.tUpdateByName((String) namesAndValues[i], namesAndValues[i + 1]);
			}
			tx.commit();
			return result;
		}
	}

	/** The stored elements of the given multi-valued attribute. */
	private static Collection<?> stored(TLObject object, String attribute) {
		return (Collection<?>) object.tValue(part(object, attribute));
	}

	/** Neither the identifier nor the label of the given object is in the answer. */
	private static void assertNoSignOf(TLObject object, ToolResult result) {
		assertFalse("The answer must not name an object that the run cannot read: " + result.text(),
			result.text().contains(idOf(object))
				|| result.text().contains((String) object.tValue(part(object, "name"))));
	}

	private static void delete(TLObject object) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			object.tDelete();
			tx.commit();
		}
	}

	private static List<TLObject> memories() {
		return MetaElementUtil.getAllInstancesOf((TLClass) TLModelUtil.findType(MEMORY_TYPE), TLObject.class);
	}

	/** A new part, in the form createObject takes it: its type where it has to be named, and its values. */
	private static Map<String, Object> newPart(String type, Map<String, Object> values) {
		Map<String, Object> result = new LinkedHashMap<>();
		if (type != null) {
			result.put("type", type);
		}
		result.put("values", values);
		return result;
	}

	/** A folder of the given level, holding the folders down to the last level. */
	private static Map<String, Object> folder(int level, int last) {
		Map<String, Object> values = values("name", "Level " + level);
		if (level < last) {
			values.put("folders", List.of(folder(level + 1, last)));
		}
		return newPart(null, values);
	}

	private static List<TLObject> instances(String type) {
		return MetaElementUtil.getAllInstancesOf((TLClass) TLModelUtil.findType(type), TLObject.class);
	}

	private static TLObject only(String type, String attribute, Object value) {
		List<TLObject> found = instances(type).stream()
			.filter(object -> value.equals(object.tValue(part(object, attribute))))
			.toList();
		assertEquals(1, found.size());
		return found.get(0);
	}

	private static TLObject onlyMemoryOf(Person owner, String text) {
		List<TLObject> found = memories().stream()
			.filter(memory -> owner.equals(memory.tValue(part(memory, "owner"))))
			.filter(memory -> text.equals(memory.tValue(part(memory, "text"))))
			.toList();
		assertEquals(1, found.size());
		return found.get(0);
	}

	private static TLStructuredTypePart part(TLObject object, String name) {
		return object.tType().getPart(name);
	}

	private static TLStructuredTypePart typePart(String qualifiedName) {
		return (TLStructuredTypePart) TLModelUtil.resolveQualifiedName(qualifiedName);
	}

	private static String idOf(TLObject object) {
		return ReadFilter.idOf(object);
	}

	private static void assertConversionRefused(TLStructuredTypePart part, Object value, String expected) {
		try {
			AttributeValues.convert(part, value, ModelSecurity.UNCHECKED);
			fail("Expected " + value + " to be refused for " + part.getName() + ".");
		} catch (IllegalArgumentException ex) {
			assertContains(expected, ex.getMessage());
			assertContains("'" + part.getName() + "'", ex.getMessage());
		}
	}

	private static void assertSucceeded(ToolResult result) {
		assertFalse("Expected success, got: " + result.text(), result.failed());
	}

	/** The structured refusal of the application the given failed result is. */
	private static ApplicationRefusal refusal(ToolResult result) {
		assertTrue("Expected a refusal, got: " + result.text(), result.failed());
		try {
			ApplicationRefusal refusal =
				ApplicationRefusal.readApplicationRefusal(new JsonReader(new StringR(result.text())));
			assertTrue("A refusal of the application: " + result.text(), refusal.isRefused());
			return refusal;
		} catch (IOException ex) {
			throw new AssertionError("Not a structured refusal: " + result.text(), ex);
		}
	}

	/**
	 * The refusal of a change by the rules of the application, which fails the call, so that the
	 * caller rolls back the whole step.
	 */
	private static Refused refused(Supplier<ToolResult> call) {
		try {
			throw new AssertionError("Expected a refusal, got: " + call.get().text());
		} catch (ChangeRefused ex) {
			assertContains(ChangeAnswers.ROLLED_BACK, ex.getMessage());
			assertNull("The messages of the causes are passed on, too.", ex.getCause());
			return new Refused(ex.getRefusal(), refusal(ToolResult.failure(ex.getRefusal())));
		}
	}

	/** A refusal of the application, as text and read. */
	private record Refused(String text, ApplicationRefusal refusal) {
		// Plain record.
	}

	/** The attributes the reasons of the given refusal name, in their order. */
	private static List<String> attributes(ApplicationRefusal refusal) {
		return refusal.getReasons().stream().map(Reason::getAttribute).toList();
	}

	/** Runs the given call in the German locale of the current user. */
	private static <T> T inGerman(Supplier<T> call) {
		TLContext context = TLContext.getContext();
		Locale previous = context.getCurrentLocale();
		try {
			context.setCurrentLocale(Locale.GERMAN);
			return call.get();
		} finally {
			context.setCurrentLocale(previous);
		}
	}

	private static void assertRefused(ToolResult result, String expected) {
		assertTrue("Expected a refusal, got: " + result.text(), result.failed());
		assertContains(expected, result.text());
	}

	private static ToolContext context(ModelSecurity security) {
		return new ToolContext(new SecurityContext() {

			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ModelSecurity modelSecurity() {
				return security;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}
		}, ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP);
	}

	/** Everything except writing the named object, or - with an attribute - that attribute of it. */
	private record DenyWrite(TLObject object, TLStructuredTypePart attribute) implements GrantAll {

		@Override
		public boolean canWrite(TLObject obj) {
			return attribute != null || !obj.equals(object);
		}

		@Override
		public boolean canWrite(TLObject obj, TLStructuredTypePart part) {
			return !obj.equals(object) || (attribute != null && !part.equals(attribute));
		}
	}

	/**
	 * Everything except reading the first object, which it may only discover, and seeing the second
	 * object at all.
	 */
	private record DiscoverOnly(TLObject discovered, TLObject hidden) implements GrantAll {

		@Override
		public boolean canDiscover(TLObject obj) {
			return !obj.equals(hidden);
		}

		@Override
		public boolean canRead(TLObject obj) {
			return !obj.equals(discovered) && !obj.equals(hidden);
		}
	}

	/** Everything except reading the named object at all. */
	private record DenyRead(TLObject object) implements GrantAll {

		@Override
		public boolean canRead(TLObject obj) {
			return !obj.equals(object);
		}
	}

	/** Everything except reading the named attribute of the named object. */
	private record DenyReadAttribute(TLObject object, TLStructuredTypePart attribute) implements GrantAll {

		@Override
		public boolean canRead(TLObject obj, TLStructuredTypePart part) {
			return !obj.equals(object) || !part.equals(attribute);
		}
	}

	/** Everything except creating. */
	private record DenyCreate() implements GrantAll {

		@Override
		public boolean canCreate(TLClass type, TLObject context) {
			return false;
		}
	}

	/** Everything except adding to the composition reference of the given name. */
	private record DenyCreateIn(String composition) implements GrantAll {

		@Override
		public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
			return !compositionAttribute.getName().equals(composition);
		}
	}

	/** Everything except creating objects of the given type. */
	private record DenyCreateOf(String type) implements GrantAll {

		@Override
		public boolean canCreate(TLClass created, TLObject context) {
			return !TLModelUtil.qualifiedName(created).equals(type);
		}
	}

	/** Everything except adding an object of the given type to the composition of the given name. */
	private record DenyCreateInAs(String composition, String type) implements GrantAll {

		@Override
		public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass created) {
			return !compositionAttribute.getName().equals(composition)
				|| created == null || !TLModelUtil.qualifiedName(created).equals(type);
		}
	}

	/**
	 * Everything except setting the attribute of the given name on a new object; records the type of
	 * the container each refused object stood in when it was asked.
	 */
	private record DenyInitial(String attribute, List<String> containers) implements GrantAll {

		@Override
		public boolean canSetInitial(TLObject draft, TLStructuredTypePart part) {
			if (!part.getName().equals(attribute)) {
				return true;
			}
			TLObject container = draft.tContainer();
			if (container != null) {
				containers.add(TLModelUtil.qualifiedName(container.tType()));
			}
			return false;
		}
	}

	/** Everything except deleting the named object. */
	private record DenyDelete(TLObject object) implements GrantAll {

		@Override
		public boolean canDelete(TLObject obj) {
			return !obj.equals(object);
		}
	}

	/** Grants everything, so that a stand-in overrides only the one question it is about. */
	private interface GrantAll extends ModelSecurity {

		@Override
		default boolean canDiscover(TLObject obj) {
			return canRead(obj);
		}

		@Override
		default boolean canRead(TLObject obj) {
			return true;
		}

		@Override
		default boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
			return true;
		}

		@Override
		default boolean canWrite(TLObject obj) {
			return true;
		}

		@Override
		default boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
			return true;
		}

		@Override
		default boolean canDelete(TLObject obj) {
			return true;
		}

		@Override
		default boolean canCreate(TLClass type, TLObject context) {
			return true;
		}

		@Override
		default boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
			return true;
		}

		@Override
		default boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
			return true;
		}

		@Override
		default boolean canPerform(TLObject obj, com.top_logic.tool.boundsec.BoundCommandGroup operation) {
			return true;
		}

		@Override
		default <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
			return List.copyOf(objects);
		}

		@Override
		default Set<TLClass> accessibleTypes(com.top_logic.tool.boundsec.BoundCommandGroup operation) {
			return Set.of();
		}
	}

	/** The knowledge base, the model and real accounts: these tests work on real model objects. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestObjectEditTool.class), ModelService.Module.INSTANCE,
				LockService.Module.INSTANCE));
	}
}
