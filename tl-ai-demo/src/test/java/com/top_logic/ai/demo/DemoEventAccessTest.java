/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.function.BooleanSupplier;

import junit.framework.Test;

import com.top_logic.ai.chat.view.ChatConversationElement;
import com.top_logic.ai.chat.view.ChatConversationElement.Config.Writable;
import com.top_logic.ai.chat.view.ChatConversationElement.Prompt;
import com.top_logic.ai.mcp.server.publication.McpToolResult;
import com.top_logic.base.services.InitialGroupManager;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.AccessControl;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.provider.DefaultCountryDefault;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.securityObjectProvider.SecurityRootObjectProvider;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The roles of the demo's event management ({@code WEB-INF/conf/demo.events.security.config.xml})
 * against the model access rights, the API the views, TL-Script and the agent tools decide with.
 *
 * <p>
 * The tests of this module boot with the security test bed ({@code secdemo.config.xml}), which adds
 * the rules of its own model {@code pm} and replaces the tool access policy; the access definition
 * of {@code demo.events} is the one of the regular configuration. The test creates its own accounts -
 * the anonymous account, an ordinary account, the manager of one event and of another, a member of
 * the organizing unit of the first event, a member of the groups {@code masterData} and
 * {@code accounting} - and the events, venue and invoices they are checked on.
 * </p>
 */
public class DemoEventAccessTest extends SecDemoPersonaTest {

	/** An account in the default group only. */
	private static final String ORDINARY = "evtordinary";

	/** The manager of {@link #EVENT_A}. */
	private static final String MANAGER = "evtmanager";

	/** The manager of {@link #EVENT_B}. */
	private static final String OTHER_MANAGER = "evtothermanager";

	/** A member of the organizing unit of {@link #EVENT_A}. */
	private static final String ORGANIZER = "evtorganizer";

	/** A member of the group {@link #MASTER_DATA_GROUP}. */
	private static final String MASTER_DATA = "evtmasterdata";

	/** A member of the group {@link #ACCOUNTING_GROUP}. */
	private static final String ACCOUNTING = "evtaccounting";

	/** The group whose members manage the venues and contacts. */
	private static final String MASTER_DATA_GROUP = "masterData";

	/** The group whose members manage the invoices. */
	private static final String ACCOUNTING_GROUP = "accounting";

	/** The event managed by {@link #MANAGER} and organized by the unit of {@link #ORGANIZER}. */
	private static final String EVENT_A = "Access test event A";

	/** The event managed by {@link #OTHER_MANAGER}. */
	private static final String EVENT_B = "Access test event B";

	private static final String VENUE = "Access test venue";

	private static final String ORG_UNIT = "Access test unit";

	private static final String EVENT = "demo.events:Event";

	private static final String NAME = "demo.events:Named#name";

	/** The derived figures of an event computed from registrations, sponsorships and invoices. */
	private static final List<String> FINANCIAL_FIGURES =
		List.of("demo.events:Event#revenue", "demo.events:Event#totalExpenses", "demo.events:Event#balance");

	/** The derived figures of an event that count registrations without naming anybody. */
	private static final List<String> CAPACITY_FIGURES =
		List.of("demo.events:Event#registrationCount", "demo.events:Event#remainingCapacity");

	/** A creation without a container, decided on the security root. */
	private static final TLObject NO_CONTEXT = null;

	private static final BoundCommandGroup READ = SimpleBoundCommandGroup.READ;

	private static final BoundCommandGroup WRITE = SimpleBoundCommandGroup.WRITE;

	private static final BoundCommandGroup DELETE = SimpleBoundCommandGroup.DELETE;

	private static final BoundCommandGroup DISCOVER = SimpleBoundCommandGroup.DISCOVER;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ThreadContext.inSystemContext(DemoEventAccessTest.class, DemoEventAccessTest::ensureFixture);
	}

	// --- The configuration is in effect ------------------------------------------------------------

	/** The grants of the regular configuration are active in this boot, beside the test bed's. */
	public void testRegularDefinitionIsActive() {
		Collection<BoundedRole> readers = rights().getAllowedRoles(type(EVENT), READ);
		assertTrue("demo.events:Event grants Read to eventReader: " + readers,
			readers.stream().anyMatch(role -> "eventReader".equals(role.getName())));
		assertNotNull(Group.getGroupByName(MASTER_DATA_GROUP));
		assertNotNull(Group.getGroupByName(ACCOUNTING_GROUP));
	}

	/** A new account joins the default group, the anonymous account does not. */
	public void testDefaultGroup() {
		Group defaultGroup = InitialGroupManager.getInstance().getDefaultGroup();
		assertNotNull("The application has a default group.", defaultGroup);
		assertTrue(defaultGroup.getMembers().contains(person(ORDINARY)));
		assertFalse(defaultGroup.getMembers().contains(anonymous()));
	}

	// --- The anonymous visitor ---------------------------------------------------------------------

	/** A visitor reads the events, their programme and the venues. */
	public void testVisitorReads() {
		Person visitor = anonymous();
		assertAllowed(visitor, event(EVENT_A), READ);
		assertAllowed(visitor, session(EVENT_A), READ);
		assertAllowed(visitor, speakerAssignment(EVENT_A), READ);
		assertAllowed(visitor, venue(), READ);
		assertAllowed(visitor, room(), READ);
		assertAllowed(visitor, address(), READ);
		assertAllowed(visitor, speaker(EVENT_A), DISCOVER);
		assertDenied(visitor, speaker(EVENT_A), READ);
	}

	/** A visitor reads neither the registrations, the sponsorships nor the invoices. */
	public void testVisitorReadsNoPersonalOrAccountingData() {
		Person visitor = anonymous();
		assertDenied(visitor, registration(EVENT_A), READ);
		assertDenied(visitor, sponsorship(EVENT_A), READ);
		assertDenied(visitor, invoice(EVENT_A), READ);
		assertDenied(visitor, event(EVENT_A), part("demo.events:Event#registrations"), READ);
		assertDenied(visitor, event(EVENT_A), part("demo.events:Event#invoices"), READ);
	}

	/** A visitor creates, changes and deletes nothing. */
	public void testVisitorChangesNothing() {
		Person visitor = anonymous();
		assertNoCreate(visitor, EVENT, NO_CONTEXT);
		assertNoCreate(visitor, "demo.events:Venue", NO_CONTEXT);
		assertNoCreate(visitor, "demo.events:Invoice", NO_CONTEXT);
		assertNoCreate(visitor, "Contacts:PersonContact", NO_CONTEXT);
		assertDenied(visitor, event(EVENT_A), WRITE);
		assertDenied(visitor, event(EVENT_A), DELETE);
		assertDenied(visitor, session(EVENT_A), WRITE);
		assertDenied(visitor, venue(), WRITE);
		assertDenied(visitor, room(), WRITE);
	}

	// --- An ordinary account -----------------------------------------------------------------------

	/** An account reads the events and creates one, which is decided on the security root. */
	public void testOrdinaryAccountReadsAndCreatesEvents() {
		Person account = person(ORDINARY);
		assertAllowed(account, event(EVENT_A), READ);
		assertAllowed(account, session(EVENT_A), READ);
		assertAllowed(account, venue(), READ);
		assertAllowed(account, speaker(EVENT_A), READ);
		assertTrue(ORDINARY + " creates an event.", rights().isAllowedCreate(account, type(EVENT), NO_CONTEXT));
	}

	/** An account changes no event it neither manages nor organizes, and reads none of its personal data. */
	public void testOrdinaryAccountChangesNoForeignEvent() {
		Person account = person(ORDINARY);
		assertDenied(account, event(EVENT_A), WRITE);
		assertDenied(account, event(EVENT_A), DELETE);
		assertDenied(account, session(EVENT_A), WRITE);
		assertDenied(account, registration(EVENT_A), READ);
		assertDenied(account, sponsorship(EVENT_A), READ);
		assertDenied(account, invoice(EVENT_A), READ);
		assertNoCreate(account, "demo.events:Venue", NO_CONTEXT);
		assertNoCreate(account, "demo.events:Invoice", NO_CONTEXT);
		assertNoCreate(account, "Contacts:PersonContact", NO_CONTEXT);
		assertFalse(rights().isAllowedCreate(account, event(EVENT_A), part("demo.events:Event#registrations")));
	}

	/**
	 * The figures computed from registrations, sponsorships and invoices are read by manager,
	 * organizer and accounting only; the capacity figures by every reader of the event.
	 */
	public void testFinancialFigures() {
		TLObject event = event(EVENT_A);
		for (Person reader : List.of(anonymous(), person(ORDINARY), person(OTHER_MANAGER), person(MASTER_DATA))) {
			for (String figure : FINANCIAL_FIGURES) {
				assertDenied(reader, event, part(figure), READ);
			}
			for (String figure : CAPACITY_FIGURES) {
				assertAllowed(reader, event, part(figure), READ);
			}
		}
		for (Person reader : List.of(person(MANAGER), person(ORGANIZER), person(ACCOUNTING))) {
			for (String figure : FINANCIAL_FIGURES) {
				assertAllowed(reader, event, part(figure), READ);
			}
			for (String figure : CAPACITY_FIGURES) {
				assertAllowed(reader, event, part(figure), READ);
			}
		}
	}

	// --- Manager and organizer ---------------------------------------------------------------------

	/** The manager changes and deletes the event, its programme and its registrations. */
	public void testManagerChangesTheEvent() {
		assertChangesEventA(person(MANAGER));
	}

	/** A member of the organizing unit has the rights of the manager. */
	public void testOrganizerChangesTheEvent() {
		assertChangesEventA(person(ORGANIZER));
	}

	/** Manager and organizer change another event no more than an ordinary account. */
	public void testManagerAndOrganizerChangeNoOtherEvent() {
		for (String login : List.of(MANAGER, ORGANIZER)) {
			Person account = person(login);
			assertAllowed(account, event(EVENT_B), READ);
			assertDenied(account, event(EVENT_B), WRITE);
			assertDenied(account, event(EVENT_B), DELETE);
			assertDenied(account, registration(EVENT_B), READ);
			assertDenied(account, operation("ShowRegistrations"), event(EVENT_B));
		}
	}

	/** Manager and organizer do not read the invoices of their event. */
	public void testManagerReadsNoInvoices() {
		for (String login : List.of(MANAGER, ORGANIZER)) {
			Person account = person(login);
			assertDenied(account, invoice(EVENT_A), READ);
			assertDenied(account, event(EVENT_A), part("demo.events:Event#invoices"), READ);
			assertDenied(account, operation("ShowInvoices"), event(EVENT_A));
		}
	}

	private void assertChangesEventA(Person account) {
		TLObject event = event(EVENT_A);
		assertAllowed(account, event, WRITE);
		assertAllowed(account, event, DELETE);
		assertAllowed(account, session(EVENT_A), WRITE);
		assertAllowed(account, session(EVENT_A), DELETE);
		assertAllowed(account, speakerAssignment(EVENT_A), WRITE);
		assertAllowed(account, registration(EVENT_A), READ);
		assertAllowed(account, registration(EVENT_A), WRITE);
		assertAllowed(account, registration(EVENT_A), DELETE);
		assertAllowed(account, sponsorship(EVENT_A), READ);
		assertAllowed(account, sponsorship(EVENT_A), WRITE);
		assertAllowed(account, event, part("demo.events:Event#registrations"), READ);
		assertAllowed(account, operation("ShowRegistrations"), event);
		assertAllowed(account, operation("ShowSponsorships"), event);
		assertTrue(rights().isAllowedCreate(account, event, part("demo.events:Event#sessions")));
		assertTrue(rights().isAllowedCreate(account, event, part("demo.events:Event#registrations")));
		assertTrue(rights().isAllowedCreate(account, event, part("demo.events:Event#sponsorships")));
	}

	// --- Master data -------------------------------------------------------------------------------

	/** A member of "masterData" creates, changes and deletes venues and contacts. */
	public void testMasterDataManagesVenuesAndContacts() {
		Person account = person(MASTER_DATA);
		assertTrue(rights().isAllowedCreate(account, type("demo.events:Venue"), NO_CONTEXT));
		assertAllowed(account, venue(), WRITE);
		assertAllowed(account, venue(), DELETE);
		assertAllowed(account, room(), WRITE);
		assertAllowed(account, address(), WRITE);
		assertTrue(rights().isAllowedCreate(account, venue(), part("demo.events:Venue#rooms")));
		assertTrue(rights().isAllowedCreate(account, type("Contacts:PersonContact"), NO_CONTEXT));
		assertTrue(rights().isAllowedCreate(account, type("Contacts:CompanyContact"), NO_CONTEXT));
		assertAllowed(account, speaker(EVENT_A), WRITE);
		assertAllowed(account, speaker(EVENT_A), DELETE);
	}

	/** Master data changes no event it neither manages nor organizes. */
	public void testMasterDataChangesNoEvent() {
		Person account = person(MASTER_DATA);
		assertAllowed(account, event(EVENT_A), READ);
		assertDenied(account, event(EVENT_A), WRITE);
		assertDenied(account, registration(EVENT_A), READ);
		assertDenied(account, invoice(EVENT_A), READ);
	}

	// --- Accounting --------------------------------------------------------------------------------

	/** A member of "accounting" reads every invoice and its lines. */
	public void testAccountingReadsInvoices() {
		Person account = person(ACCOUNTING);
		for (String event : List.of(EVENT_A, EVENT_B)) {
			assertAllowed(account, invoice(event), READ);
			assertAllowed(account, invoiceLine(event), READ);
			assertAllowed(account, event(event), part("demo.events:Event#invoices"), READ);
			assertAllowed(account, operation("ShowInvoices"), event(event));
		}
		assertAllowed(account, operation("ShowInvoices"), securityRoot());
		assertDenied(person(ORDINARY), operation("ShowInvoices"), securityRoot());
		assertDenied(anonymous(), operation("ShowInvoices"), securityRoot());
	}

	/**
	 * The first questions of the chat page: the card about the overdue invoices is offered to
	 * accounting only, every other card to every account.
	 */
	public void testInvoiceCardForAccountingOnly() throws Exception {
		ChatConversationElement.Config conversation =
			TestPresentedObjectsPane.search(TestPresentedObjectsPane.view(), ChatConversationElement.Config.class);
		UnitAccess invoiceCard = null;
		for (Prompt prompt : conversation.getPrompts().getCards()) {
			AccessControl access = prompt.getAccessControl();
			if (access == null) {
				continue;
			}
			assertNull("Only the invoice card is guarded.", invoiceCard);
			assertEquals("ShowInvoices", access.getOperation().id());
			invoiceCard = UnitAccess.create(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, access);
		}
		assertNotNull("The invoice card is guarded.", invoiceCard);

		assertTrue(isOffered(invoiceCard, person(ACCOUNTING)));
		assertFalse(isOffered(invoiceCard, person(ORDINARY)));
		assertFalse(isOffered(invoiceCard, person(MANAGER)));
		assertFalse(isOffered(invoiceCard, anonymous()));
	}

	/** Whether a card with the given access is offered to the given account, as in a browser window. */
	private static boolean isOffered(UnitAccess access, Person account) {
		return decideAs(account, () -> AccessChecks.isOffered(access));
	}

	/**
	 * The chat page: about a paid invoice no conversation is begun and an existing one is not
	 * continued; about an invoice in any other state, about another object and about nothing both are
	 * possible.
	 */
	public void testChatAboutAPaidInvoiceIsReadOnly() throws Exception {
		ChatConversationElement.Config conversation =
			TestPresentedObjectsPane.search(TestPresentedObjectsPane.view(), ChatConversationElement.Config.class);
		Writable writable =
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(conversation.getWritable());
		assertNotNull("The chat page decides which chats are writable.", writable);

		TLObject invoice = invoice(EVENT_A);
		// Nothing is committed: the invoice keeps its state for the other tests.
		try (Transaction tx = kb().beginTransaction()) {
			TLObject chat = create("tl.ai.execution:AgentSession");

			assertWritable(true, writable, chat, invoice);
			for (String status : List.of("RECEIVED", "CHECKED", "APPROVED", "REJECTED")) {
				invoice.tUpdateByName("status", classifier("demo.events:InvoiceStatus#" + status));
				assertWritable(true, writable, chat, invoice);
			}

			invoice.tUpdateByName("status", classifier("demo.events:InvoiceStatus#PAID"));
			assertWritable(false, writable, chat, invoice);

			assertWritable(true, writable, chat, event(EVENT_A));
			assertWritable(true, writable, chat, null);
		}
	}

	/**
	 * Asserts the decision for a new conversation about the given subject and for the given existing
	 * chat about it, as made for a member of accounting, who reads the invoices.
	 */
	private static void assertWritable(boolean expected, Writable writable, TLObject chat, TLObject subject) {
		Person account = person(ACCOUNTING);
		assertEquals("A new conversation about " + subject, expected,
			decideAs(account, () -> writable.writable(null, subject)));
		assertEquals("An existing chat about " + subject, expected,
			decideAs(account, () -> writable.writable(chat, subject)));
	}

	/** The given decision made for the given account with access checks, as in a browser window. */
	private static boolean decideAs(Person account, BooleanSupplier decision) {
		Person before = TLContextManager.getSubSession().getPerson();
		actAs(account);
		try {
			return ThreadContext.<Boolean, RuntimeException, RuntimeException> withSecurityChecks(true,
				() -> Boolean.valueOf(decision.getAsBoolean())).booleanValue();
		} finally {
			actAs(before);
		}
	}

	/**
	 * Accounting creates an invoice without a container (the "New" buttons, decided on the security
	 * root) and in an event, and changes and deletes it.
	 */
	public void testAccountingManagesInvoices() {
		Person account = person(ACCOUNTING);
		assertTrue("Without a container.", rights().isAllowedCreate(account, type("demo.events:Invoice"), NO_CONTEXT));
		for (String event : List.of(EVENT_A, EVENT_B)) {
			assertTrue("In " + event + ".",
				rights().isAllowedCreate(account, event(event), part("demo.events:Event#invoices")));
			assertAllowed(account, event(event), part("demo.events:Event#invoices"), WRITE);
			assertAllowed(account, invoice(event), WRITE);
			assertAllowed(account, invoice(event), DELETE);
			assertAllowed(account, invoiceLine(event), WRITE);
			assertTrue(rights().isAllowedCreate(account, invoice(event), part("demo.events:Invoice#lines")));
		}
		assertDenied(account, event(EVENT_A), WRITE);
		assertDenied(account, registration(EVENT_A), READ);
	}

	// --- Over MCP ----------------------------------------------------------------------------------

	/**
	 * An ordinary account changing another's event with {@code change_data} over MCP is refused by the
	 * model access rights, although the tool access policy lets the call through.
	 */
	public void testMcpWriteToAForeignEventIsRefused() throws Exception {
		try (AutoCloseable policy = DemoMcpWriteTest.useRegularPolicy()) {
			McpToolResult result =
				DemoMcpWriteTest.callChangeData(person(ORDINARY), rename(EVENT_A, EVENT_A + " (changed)"));

			assertTrue("The change must be refused: " + DemoMcpWriteTest.text(result),
				Boolean.TRUE.equals(result.isError()));
			assertNotNull("The event keeps its name.", findEvent(EVENT_A));
		}
	}

	/** The manager changes its event with {@code change_data} over MCP. */
	public void testMcpWriteOfTheManagerSucceeds() throws Exception {
		String changed = EVENT_A + " (changed)";
		try (AutoCloseable policy = DemoMcpWriteTest.useRegularPolicy()) {
			McpToolResult result = DemoMcpWriteTest.callChangeData(person(MANAGER), rename(EVENT_A, changed));

			assertFalse("The change must be made: " + DemoMcpWriteTest.text(result),
				Boolean.TRUE.equals(result.isError()));
			assertNotNull("The event has the new name.", findEvent(changed));
		} finally {
			ThreadContext.inSystemContext(DemoEventAccessTest.class, () -> {
				TLObject event = findEvent(changed);
				if (event != null) {
					try (Transaction tx = kb().beginTransaction()) {
						event.tUpdate(part(NAME), EVENT_A);
						tx.commit();
					}
				}
			});
		}
	}

	private static String rename(String name, String newName) {
		return "all(`" + EVENT + "`).filter(e -> $e.get(`" + NAME + "`) == \"" + name + "\").firstElement()"
			+ ".set(`" + NAME + "`, \"" + newName + "\")";
	}

	// --- Assertions --------------------------------------------------------------------------------

	private static void assertAllowed(Person person, TLObject object, BoundCommandGroup operation) {
		assertTrue(person.getName() + " must be allowed " + operation.getID() + " on " + object,
			rights().isAllowed(person, object, operation));
	}

	private static void assertDenied(Person person, TLObject object, BoundCommandGroup operation) {
		assertFalse(person.getName() + " must not be allowed " + operation.getID() + " on " + object,
			rights().isAllowed(person, object, operation));
	}

	private static void assertAllowed(Person person, BoundCommandGroup operation, TLObject object) {
		assertAllowed(person, object, operation);
	}

	private static void assertDenied(Person person, BoundCommandGroup operation, TLObject object) {
		assertDenied(person, object, operation);
	}

	private static void assertAllowed(Person person, TLObject object, TLStructuredTypePart attribute,
			BoundCommandGroup operation) {
		assertTrue(person.getName() + " must be allowed " + operation.getID() + " on " + attribute.getName()
			+ " of " + object, rights().isAllowed(person, object, attribute, operation));
	}

	private static void assertDenied(Person person, TLObject object, TLStructuredTypePart attribute,
			BoundCommandGroup operation) {
		assertFalse(person.getName() + " must not be allowed " + operation.getID() + " on " + attribute.getName()
			+ " of " + object, rights().isAllowed(person, object, attribute, operation));
	}

	private static void assertNoCreate(Person person, String type, TLObject context) {
		assertFalse(person.getName() + " must not create a " + type,
			rights().isAllowedCreate(person, type(type), context));
	}

	// --- Fixture -----------------------------------------------------------------------------------

	private static ModelAccessRights rights() {
		return ModelAccessRights.getInstance();
	}

	private static BoundCommandGroup operation(String name) {
		BoundCommandGroup group = CommandGroupRegistry.getInstance().getGroup(name);
		assertNotNull("The command group '" + name + "' is registered.", group);
		return group;
	}

	private static TLObject securityRoot() {
		return SecurityRootObjectProvider.INSTANCE.getSecurityRoot();
	}

	private static Person anonymous() {
		Person anonymous = PersonManager.getManager().getAnonymous();
		assertNotNull("The anonymous account exists.", anonymous);
		return anonymous;
	}

	private static Person person(String login) {
		Person person = Person.byName(login);
		assertNotNull(login, person);
		return person;
	}

	private static TLObject event(String name) {
		TLObject event = findEvent(name);
		assertNotNull(name, event);
		return event;
	}

	private static TLObject findEvent(String name) {
		return byName(EVENT, name);
	}

	private static TLObject venue() {
		TLObject venue = byName("demo.events:Venue", VENUE);
		assertNotNull(VENUE, venue);
		return venue;
	}

	private static TLObject room() {
		return first(venue(), "rooms");
	}

	private static TLObject address() {
		return (TLObject) venue().tValueByName("address");
	}

	private static TLObject session(String event) {
		return first(event(event), "sessions");
	}

	private static TLObject speakerAssignment(String event) {
		return first(session(event), "speakers");
	}

	private static TLObject speaker(String event) {
		return (TLObject) speakerAssignment(event).tValueByName("person");
	}

	private static TLObject registration(String event) {
		return first(event(event), "registrations");
	}

	private static TLObject sponsorship(String event) {
		return first(event(event), "sponsorships");
	}

	private static TLObject invoice(String event) {
		return first(event(event), "invoices");
	}

	private static TLObject invoiceLine(String event) {
		return first(invoice(event), "lines");
	}

	private static TLObject first(TLObject owner, String reference) {
		Collection<?> values = (Collection<?>) owner.tValueByName(reference);
		assertFalse(reference + " of " + owner, values.isEmpty());
		return (TLObject) values.iterator().next();
	}

	private static TLObject byName(String type, String name) {
		for (TLObject object : instancesOf(type)) {
			if (name.equals(object.tValueByName("name"))) {
				return object;
			}
		}
		return null;
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	private static TLStructuredTypePart part(String name) {
		return (TLStructuredTypePart) TLModelUtil.findPart(name);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * Creates the accounts, the venue, the organizing unit and the two events, unless they exist.
	 */
	private static void ensureFixture() {
		if (findEvent(EVENT_B) != null) {
			return;
		}
		try (Transaction tx = kb().beginTransaction()) {
			for (String login : List.of(ORDINARY, MANAGER, OTHER_MANAGER, ORGANIZER, MASTER_DATA, ACCOUNTING)) {
				if (Person.byName(login) == null) {
					Person.create(kb(), login, null);
				}
			}
			tx.commit();
		}
		try (Transaction tx = kb().beginTransaction()) {
			Group.getGroupByName(MASTER_DATA_GROUP).addMember(person(MASTER_DATA));
			Group.getGroupByName(ACCOUNTING_GROUP).addMember(person(ACCOUNTING));

			TLObject speaker = create("Contacts:PersonContact");
			speaker.tUpdateByName("name", "Speaker");
			TLObject participant = create("Contacts:PersonContact");
			participant.tUpdateByName("name", "Participant");
			TLObject sponsor = create("Contacts:CompanyContact");
			sponsor.tUpdateByName("name", "Sponsor");
			sponsor.tUpdateByName("street", "Main street 1");
			sponsor.tUpdateByName("ZIPCode", "12345");
			sponsor.tUpdateByName("city", "Town");
			sponsor.tUpdateByName("country", DefaultCountryDefault.INSTANCE.defaultCountry());

			TLObject unit = create("orgStructure:OrgUnit");
			unit.tUpdateByName("name", ORG_UNIT);
			unit.tUpdateByName("orgID", "ACC");
			unit.tUpdateByName("member", List.of(contact(person(ORGANIZER))));

			TLObject venue = create("demo.events:Venue");
			venue.tUpdateByName("name", VENUE);
			TLObject room = create("demo.events:Room");
			room.tUpdateByName("name", "Room 1");
			venue.tUpdateByName("rooms", List.of(room));
			venue.tUpdateByName("address", create("demo.events:Address"));

			TLObject eventA = newEvent(EVENT_A, person(MANAGER), speaker, participant, sponsor);
			eventA.tUpdateByName("organizer", unit);
			eventA.tUpdateByName("venue", venue);
			newEvent(EVENT_B, person(OTHER_MANAGER), speaker, participant, sponsor);
			tx.commit();
		}
	}

	private static TLObject newEvent(String name, Person manager, TLObject speaker, TLObject participant,
			TLObject sponsor) {
		TLObject event = create(EVENT);
		event.tUpdateByName("name", name);
		event.tUpdateByName("manager", manager);
		event.tUpdateByName("startDate", new Date());
		event.tUpdateByName("status", classifier("demo.events:EventStatus#PLANNED"));

		TLObject assignment = create("demo.events:SpeakerAssignment");
		assignment.tUpdateByName("person", speaker);
		TLObject session = create("demo.events:Session");
		session.tUpdateByName("name", "Keynote");
		session.tUpdateByName("speakers", List.of(assignment));
		event.tUpdateByName("sessions", List.of(session));

		TLObject registration = create("demo.events:Registration");
		registration.tUpdateByName("participant", participant);
		event.tUpdateByName("registrations", List.of(registration));

		TLObject sponsorship = create("demo.events:Sponsorship");
		sponsorship.tUpdateByName("sponsor", sponsor);
		event.tUpdateByName("sponsorships", List.of(sponsorship));

		TLObject line = create("demo.events:InvoiceLine");
		line.tUpdateByName("description", "Catering");
		TLObject invoice = create("demo.events:Invoice");
		invoice.tUpdateByName("invoiceNumber", name + " 1");
		invoice.tUpdateByName("invoiceDate", new Date());
		invoice.tUpdateByName("direction", classifier("demo.events:InvoiceDirection#INCOMING"));
		invoice.tUpdateByName("lines", List.of(line));
		event.tUpdateByName("invoices", List.of(invoice));
		return event;
	}

	private static TLObject classifier(String name) {
		return (TLObject) TLModelUtil.findPart(name);
	}

	private static TLObject contact(Person account) {
		TLObject contact = (TLObject) account.tValueByName("contact");
		assertNotNull("The account " + account.getName() + " has a contact.", contact);
		return contact;
	}

	private static TLObject create(String type) {
		return ModelService.getInstance().getFactory().createObject(type(type));
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(DemoEventAccessTest.class);
	}
}
