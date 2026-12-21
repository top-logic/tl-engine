/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import junit.framework.Test;

import org.w3c.dom.Document;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.core.workspace.Environment;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.TLObject;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the commands "Load project data" and "Save project data" of the view
 * <code>projects/overview.view.xml</code>, with the scripts and the data file this application
 * ships. As in the application, the scripts run with the access checks of the user.
 */
@SuppressWarnings("javadoc")
public class TestProjectDataTransfer extends AbstractSearchExpressionTest {

	private static final String VIEW = "/WEB-INF/views/projects/overview.view.xml";

	private static final String DATA = "/WEB-INF/data/Z01_Project.objects.xml";

	private static final String PROJECTS = "all(`tl.demo.projectManagement:ProjectScope`)";

	private static final String MILESTONES = "all(`tl.demo.projectManagement:Milestone`)";

	private static final String DUE_DATE = ".get(`tl.demo.projectManagement:Milestone#dueDate`)";

	private static final String DUE_DATE_SETTER = ".set(`tl.demo.projectManagement:Milestone#dueDate`, ";

	private static final String TICKETS = "all(`tl.demo.projectManagement:Ticket`)";

	private static final String CONTACTS =
		"all(`Contacts:PersonContact`).filter(c -> $c.get(`Contacts:PersonContact#account`) == null)";

	private Person _user;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			_user = TestPerson.createPerson("projectDataUser");
			tx.commit();
		}
		clear();
		// The initial import into an empty database, which does not update existing objects.
		change("file -> $file.instanceImport()", shipped());
	}

	@Override
	protected void tearDown() throws Exception {
		clear();
		TestPerson.deletePersonAndUser(_user);
		super.tearDown();
	}

	private void clear() throws Exception {
		change("x -> {" + PROJECTS + ".delete(); " + CONTACTS + ".delete();}", (Object) null);
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	@Override
	protected Person initialUser() {
		return Person.byName("root");
	}

	/** The view with the two commands can be displayed. */
	public void testView() throws Exception {
		assertNotNull(ViewLoader.loadView(ViewLoader.fullPath("projects/overview.view.xml")));
	}

	/** The commands are offered to an administrator in a development checkout only. */
	public void testVisibility() throws Exception {
		assertVisible(false);

		String before = System.getProperty(Environment.OPERATION_MODE);
		System.setProperty(Environment.OPERATION_MODE, Environment.OPERATION_MODE_DEVELOPMENT);
		try {
			assertVisible(true);

			becomeUser(_user);
			assertVisible(false);
		} finally {
			if (before == null) {
				System.clearProperty(Environment.OPERATION_MODE);
			} else {
				System.setProperty(Environment.OPERATION_MODE, before);
			}
		}
	}

	private void assertVisible(boolean expected) throws Exception {
		for (String command : List.of("loadProjectData", "saveProjectData")) {
			String visible = script("//generic-command[@name='" + command + "']/executability/visible-if/@expr");
			assertEquals(command, expected, Boolean.TRUE.equals(execute(search(visible))));
		}
	}

	/** The shipped file is exactly what "Save" writes for a database filled from it. */
	public void testSaveReproducesShippedFile() throws Exception {
		assertEquals(text(shipped()), text(save()));
	}

	/** The shipped command loads the shipped file and changes nothing but the replaced parts. */
	public void testLoadUnchangedFile() throws Exception {
		Collection<?> projects = objects(PROJECTS);
		Collection<?> milestones = objects(MILESTONES);
		Collection<?> contacts = objects(CONTACTS);
		int tickets = objects(TICKETS).size();

		change("x -> " + loadScript(), (Object) null);

		assertEquals(toSet(projects), toSet(objects(PROJECTS)));
		assertEquals(toSet(milestones), toSet(objects(MILESTONES)));
		assertEquals(toSet(contacts), toSet(objects(CONTACTS)));
		assertEquals(tickets, objects(TICKETS).size());
		assertEquals(text(shipped()), text(save()));
	}

	/** Renaming objects in the application arrives in the file, and the file loads again. */
	public void testSaveRenamedProject() throws Exception {
		change("x -> " + project("P1") + ".set(`tl.demo.projectManagement:ProjectScope#name`, 'Renamed')",
			(Object) null);

		BinaryData saved = save();
		assertTrue(text(saved).contains("value=\"Renamed\""));
		assertFalse(text(saved).contains("value=\"P1\""));

		load(saved);
		assertEquals(2, objects(PROJECTS).size());
		assertEquals(4, objects(CONTACTS).size());
	}

	/** Values edited in the file update the existing objects, also a name. */
	public void testLoadEditedFile() throws Exception {
		Collection<?> projects = objects(PROJECTS);
		Collection<?> milestones = objects(MILESTONES);
		Collection<?> contacts = objects(CONTACTS);

		load(edited("value=\"Projekt 1\"", "value=\"Edited\"", "value=\"M1\"", "value=\"M1 edited\"",
			"value=\"Weber\"", "value=\"Weber-Edited\""));

		assertEquals(toSet(projects), toSet(objects(PROJECTS)));
		assertEquals(toSet(milestones), toSet(objects(MILESTONES)));
		assertEquals(toSet(contacts), toSet(objects(CONTACTS)));
		assertEquals("Edited",
			eval(project("P1") + ".get(`tl.demo.projectManagement:ProjectScope#description`)"));
		assertEquals(1, objects(MILESTONES
			+ ".filter(m -> $m.get(`tl.demo.projectManagement:Milestone#name`) == 'M1 edited')").size());
		assertEquals(1, objects(CONTACTS
			+ ".filter(c -> $c.get(`Contacts:PersonContact#name`) == 'Weber-Edited')").size());
	}

	/** Projects and contacts the file does not contain are kept. */
	public void testLoadKeepsOtherObjects() throws Exception {
		BinaryData file = save();
		newProject("Other");
		newContact("other@example.com");

		load(file);

		assertEquals(3, objects(PROJECTS).size());
		assertEquals(5, objects(CONTACTS).size());
	}

	/** Two projects of the same name could not be told apart when loading. */
	public void testSaveRefusesDuplicateProject() throws Exception {
		newProject("P1");
		assertRefused("P1");
	}

	/** Two milestones of one project with the same name could not be told apart, either. */
	public void testSaveRefusesDuplicateMilestone() throws Exception {
		rename("M2", "M3");
		assertTrue("Same name in different projects.", text(save()).contains("global-id=\"M3\""));

		rename("M1", "M3");
		assertRefused("P1: M3");
	}

	/** Milestones of the same name are told apart by their project. */
	public void testSameMilestoneNameInTwoProjects() throws Exception {
		prepareSameMilestoneName();
		Collection<?> milestones = objects(MILESTONES);
		Collection<?> own = milestonesOf("P1");
		Collection<?> other = milestonesOf("P2");
		BinaryData saved = save();
		change("x -> " + MILESTONES + ".foreach(m -> $m.set(`tl.demo.projectManagement:Milestone#dueDate`, null))",
			(Object) null);

		load(saved);

		assertEquals(toSet(milestones), toSet(objects(MILESTONES)));
		assertEquals(own, milestonesOf("P1"));
		assertEquals(other, milestonesOf("P2"));
		assertSameMilestoneName();
		assertEquals(text(saved), text(save()));
	}

	/** A milestone missing in its project is created, not taken from another project. */
	public void testMilestoneNameInOtherProjectOnly() throws Exception {
		prepareSameMilestoneName();
		BinaryData saved = save();
		change("x -> " + milestone("P2", "M1") + ".delete()", (Object) null);
		Collection<?> own = milestonesOf("P1");

		load(saved);

		assertEquals(own, milestonesOf("P1"));
		assertEquals(1, milestonesOf("P2").size());
		assertSameMilestoneName();
	}

	/** The milestones of a project that is created are created as well. */
	public void testMilestoneNameInOtherProjectOfNewProject() throws Exception {
		prepareSameMilestoneName();
		BinaryData saved = save();
		change("x -> " + project("P2") + ".delete()", (Object) null);
		Collection<?> own = milestonesOf("P1");

		load(saved);

		assertEquals(own, milestonesOf("P1"));
		assertEquals(1, milestonesOf("P2").size());
		assertSameMilestoneName();
	}

	/**
	 * The initial import, which does not update existing objects, takes no milestone from a project
	 * that exists already.
	 */
	public void testInitialImportKeepsOtherMilestones() throws Exception {
		change("x -> { " + project("P1") + ".delete(); " + project("P2")
			+ ".set(`tl.demo.projectManagement:ProjectScope#name`, 'Other'); }", (Object) null);
		Collection<?> other = milestonesOf("Other");
		assertEquals(1, other.size());

		change("file -> $file.instanceImport()", shipped());

		assertEquals(other, milestonesOf("Other"));
		assertEquals(2, milestonesOf("P1").size());
		assertEquals(1, milestonesOf("P2").size());
		assertFalse(other.equals(milestonesOf("P2")));
	}

	/** Renaming a project in the file keeps the project and its milestones. */
	public void testLoadRenamedProject() throws Exception {
		Collection<?> projects = objects(PROJECTS);
		Collection<?> milestones = milestonesOf("P1");

		load(edited("value=\"P1\"", "value=\"Renamed\""));

		assertEquals(toSet(projects), toSet(objects(PROJECTS)));
		assertEquals(milestones, milestonesOf("Renamed"));
	}

	/** Gives each project a milestone "M1" with a due date of its own and tickets. */
	private void prepareSameMilestoneName() throws Exception {
		rename("M3", "M1");
		change("x -> {" + milestone("P1", "M1") + DUE_DATE_SETTER + "date(2026, 0, 1));"
			+ milestone("P2", "M1") + DUE_DATE_SETTER + "date(2026, 1, 2)); }", (Object) null);
		assertSameMilestoneName();
	}

	private void assertSameMilestoneName() throws Exception {
		assertEquals(Boolean.TRUE, eval(milestone("P1", "M1") + DUE_DATE + " == date(2026, 0, 1)"));
		assertEquals(Boolean.TRUE, eval(milestone("P2", "M1") + DUE_DATE + " == date(2026, 1, 2)"));
		assertEquals(2, objects(milestone("P1", "M1") + ".get(`tl.demo.projectManagement:Milestone#tickets`)").size());
		assertEquals(2, objects(milestone("P2", "M1") + ".get(`tl.demo.projectManagement:Milestone#tickets`)").size());
		assertEquals("Each ticket belongs to the project of its milestone.", 0, objects(TICKETS
			+ ".filter(t -> $t.get(`tl.demo.projectManagement:Ticket#milestone`).container() != $t.container())").size());
	}

	private Collection<?> milestonesOf(String project) throws Exception {
		return objects(project(project) + ".get(`tl.demo.projectManagement:ProjectScope#milestones`)");
	}

	private static String milestone(String project, String name) {
		return project(project) + ".get(`tl.demo.projectManagement:ProjectScope#milestones`)"
			+ ".filter(m -> $m.get(`tl.demo.projectManagement:Milestone#name`) == '" + name + "').singleElement()";
	}

	/** A ticket created after loading gets a number no ticket of the project has. */
	public void testTicketNumberAfterLoad() throws Exception {
		assertNextTicketNumberUnused();
		load(shipped());
		assertNextTicketNumberUnused();
	}

	private void assertNextTicketNumberUnused() throws Exception {
		change("x -> { project = " + project("P1") + ";"
			+ " ticket = new(`tl.demo.projectManagement:Ticket`, $project);"
			+ " $ticket.set(`tl.demo.projectManagement:Ticket#title`, 'New');"
			+ " $project.add(`tl.demo.projectManagement:ProjectScope#tickets`, $ticket); }", (Object) null);
		Collection<?> numbers = objects(project("P1") + ".get(`tl.demo.projectManagement:ProjectScope#tickets`)"
			+ ".map(t -> $t.get(`tl.demo.projectManagement:Ticket#number`))");
		assertEquals("Numbers: " + numbers, numbers.size(), toSet(numbers).size());
	}

	private void rename(String milestone, String name) throws Exception {
		change("name -> " + MILESTONES + ".filter(m -> $m.get(`tl.demo.projectManagement:Milestone#name`) == '"
			+ milestone + "').foreach(m -> $m.set(`tl.demo.projectManagement:Milestone#name`, $name))", name);
	}

	public void testSaveRefusesContactWithoutEmail() throws Exception {
		newContact(null);
		assertRefused("Doe");
	}

	public void testSaveRefusesDuplicateEmail() throws Exception {
		newContact("clara.weber@example.com");
		assertRefused("Weber");
	}

	/** A ticket assigned to the contact of an account finds that contact again. */
	public void testContactOfAccount() throws Exception {
		change("x -> { contact = all(`tl.accounts:Person`).filter(p -> $p.get(`tl.accounts:Person#name`) == 'root')"
			+ ".singleElement().get(`tl.accounts:Person#contact`);"
			+ TICKETS + ".foreach(t -> $t.set(`tl.demo.projectManagement:Ticket#assignee`, $contact)); }",
			(Object) null);
		Person root = Person.byName("root");
		TLObject contact = (TLObject) root.tValueByName("contact");
		assertNotNull("The account must have a contact.", contact);

		BinaryData saved = save();
		assertTrue(text(saved).contains("account:root"));
		load(saved);

		for (Object ticket : objects(TICKETS)) {
			assertEquals(contact, ((TLObject) ticket).tValueByName("assignee"));
		}
	}

	private void assertRefused(String name) throws Exception {
		try {
			save();
			fail("Must refuse to save.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(name));
		}
	}

	private void newProject(String name) throws Exception {
		change("name -> new(`tl.demo.projectManagement:ProjectScope`)"
			+ ".set(`tl.demo.projectManagement:ProjectScope#name`, $name)", name);
	}

	private void newContact(String email) throws Exception {
		change("email -> { c = new(`Contacts:PersonContact`); $c.set(`Contacts:PersonContact#name`, 'Doe');"
			+ " $c.set(`Contacts:PersonContact#firstname`, 'Jo'); $c.set(`Contacts:PersonContact#email`, $email); }",
			email);
	}

	private static String project(String name) {
		return PROJECTS + ".filter(p -> $p.get(`tl.demo.projectManagement:ProjectScope#name`) == '" + name
			+ "').singleElement()";
	}

	private BinaryData save() throws Exception {
		BinaryDataSource result = (BinaryDataSource) execute(
			search(script("//generic-command[@name='saveProjectData']/execute-script/function")));
		return result.toData();
	}

	private void load(BinaryData file) throws Exception {
		String resource = "webResource('" + DATA + "')";
		String script = loadScript();
		assertTrue(script, script.contains(resource));
		change("file -> " + script.replace(resource, "$file"), file);
	}

	private static String loadScript() throws Exception {
		return script("//generic-command[@name='loadProjectData']/with-transaction/execute-script/@function");
	}

	/** The script at the given place of the shipped view. */
	private static String script(String xpath) throws Exception {
		try (InputStream in = FileManager.getInstance().getStream(VIEW)) {
			Document view = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
			String result = XPathFactory.newInstance().newXPath().evaluate(xpath, view);
			assertFalse("No script at: " + xpath, result.isBlank());
			return result;
		}
	}

	private static BinaryData shipped() {
		return FileManager.getInstance().getData(DATA);
	}

	private static BinaryData edited(String... replacements) throws Exception {
		String content = text(shipped());
		for (int n = 0; n < replacements.length; n += 2) {
			assertTrue(replacements[n], content.contains(replacements[n]));
			content = content.replace(replacements[n], replacements[n + 1]);
		}
		return BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8), "text/xml",
			"Z01_Project.objects.xml");
	}

	private static String text(BinaryData data) throws Exception {
		try (InputStream in = data.getStream()) {
			return StreamUtilities.readAllFromStream(in, StandardCharsets.UTF_8);
		}
	}

	private List<Object> objects(String script) throws Exception {
		return new ArrayList<>((Collection<?>) execute(search(script)));
	}

	private void change(String script, Object argument) throws Exception {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), argument);
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestProjectDataTransfer.class);
	}

}
