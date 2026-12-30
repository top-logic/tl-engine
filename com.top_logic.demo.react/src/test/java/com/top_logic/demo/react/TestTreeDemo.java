/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import junit.framework.Test;

import org.w3c.dom.Document;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.util.Resources;

/**
 * Test of the view <code>demo/tree-demo.view.xml</code>: the order of the tickets of a milestone, the
 * name of a created ticket, the place of the command showing the displayed rows, the reasons of the
 * disabled commands, and the label of the column with the approval.
 */
@SuppressWarnings("javadoc")
public class TestTreeDemo extends AbstractSearchExpressionTest {

	private static final String VIEW = "demo/tree-demo.view.xml";

	private static final String SCOPE = "tl.demo.projectManagement:ProjectScope";

	private static final String MILESTONE = "tl.demo.projectManagement:Milestone";

	private static final String TICKET = "tl.demo.projectManagement:Ticket";

	private static final String TITLE = "title";

	private static final String NUMBER = "number";

	private static final String TICKETS = "tickets";

	private TLObject _milestone;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clear();
		change("x -> { scope = new(`" + SCOPE + "`); $scope.set(`" + SCOPE + "#name`, 'P');"
			+ " milestone = new(`" + MILESTONE + "`); $milestone.set(`" + MILESTONE + "#name`, 'M');"
			+ " $scope.add(`" + SCOPE + "#milestones`, $milestone); }", null);
		_milestone = (TLObject) execute(search("all(`" + MILESTONE + "`).singleElement()"));
	}

	@Override
	protected void tearDown() throws Exception {
		clear();
		super.tearDown();
	}

	private void clear() throws Exception {
		change("x -> { all(`" + SCOPE + "`).delete(); all(`" + MILESTONE + "`).delete(); }", null);
	}

	public void testView() throws Exception {
		assertNotNull(ViewLoader.loadView(ViewLoader.fullPath(VIEW)));
	}

	/** Both trees and the table beside them show the tickets of a milestone by their number. */
	public void testTicketOrder() throws Exception {
		int count = 12;
		for (int n = 0; n < count; n++) {
			newTicket();
		}
		// The storage order is not the one of the numbers.
		change("milestone -> $milestone.get(`" + MILESTONE + "#tickets`).foreach(t -> $t.set(`" + TICKET
			+ "#number`, " + (7 * count) + " - 5 * $t.get(`" + TICKET + "#number`)))", _milestone);

		assertOrdered(count, "node -> " + script("//tree/children"));
		assertOrdered(count, "node -> " + script("//tree-table/children"));
		assertOrdered(count, "selectedMilestone -> " + script("//tab[@id='tickets']/table/rows"));

		change("milestone -> $milestone.get(`" + MILESTONE + "#tickets`).filter(t -> $t.get(`" + TICKET
			+ "#title`) == 'Ticket 3').delete()", _milestone);
		assertOrdered(count - 1, "node -> " + script("//tree/children"));
	}

	private void assertOrdered(int count, String script) throws Exception {
		List<Long> numbers = new ArrayList<>();
		for (Object ticket : (Collection<?>) execute(search(script), _milestone)) {
			numbers.add(Long.valueOf(((Number) ((TLObject) ticket).tValueByName(NUMBER)).longValue()));
		}
		assertEquals(count, numbers.size());
		assertEquals(numbers.stream().sorted().toList(), numbers);
	}

	/** A ticket created after another one was deleted has a name of its own. */
	public void testNameOfNewTicket() throws Exception {
		newTicket();
		newTicket();
		newTicket();
		assertEquals(List.of("Ticket 1", "Ticket 2", "Ticket 3"), titles());

		change("milestone -> $milestone.get(`" + MILESTONE + "#tickets`).filter(t -> $t.get(`" + TICKET
			+ "#title`) == 'Ticket 1').delete()", _milestone);
		newTicket();
		assertEquals(List.of("Ticket 2", "Ticket 3", "Ticket 4"), titles());
	}

	/** The command showing the displayed rows is offered where the table publishing them is displayed. */
	public void testDisplayedRowsCommand() throws Exception {
		String table = "//tab[.//generic-command[contains(@inputs, 'displayedRows')]]//tree-table/@displayed-rows";
		assertEquals("displayedRows", script(table));
	}

	/**
	 * The column with the names is wider than a text column is by itself: it holds the indentation of
	 * the tree as well.
	 */
	public void testWidthOfNames() throws Exception {
		assertEquals("320", script("//tree-table/columns/computed-column[@name='name']/@width"));
	}

	/** A command that lacks its object names the object to select. */
	public void testReasonOfMissingSelection() throws Exception {
		assertReason("selectedScope", "scope", "Select a single project.", "Ein einzelnes Projekt auswählen.");
		assertReason("selectedMilestone", "milestone", "Select a single milestone.",
			"Einen einzelnen Meilenstein auswählen.");
		assertReason("selectedTicket", "ticket", "Select a single ticket.", "Ein einzelnes Ticket auswählen.");
		assertReason("selectedMilestones", "milestones", "Select one or more milestones and nothing else.",
			"Einen oder mehrere Meilensteine auswählen und nichts anderes.");
	}

	private void assertReason(String channel, String argument, String english, String german) throws Exception {
		String commands = "//generic-command[@inputs='" + channel + " as " + argument + "']";
		int count = Integer.parseInt(script("count(" + commands + ")"));
		assertTrue("No command for: " + channel, count > 0);
		for (int n = 1; n <= count; n++) {
			String rule = argument + " -> " + script("(" + commands + ")[" + n + "]/executability/*[1]/@expr");
			ResKey reason = (ResKey) execute(search(rule), new Object[] { null });
			assertEquals(english, Resources.getInstance(Locale.ENGLISH).getString(reason));
			assertEquals(german, Resources.getInstance(Locale.GERMAN).getString(reason));
		}
	}

	/** The column with the approval has the label of the attribute it shows. */
	public void testLabelOfApproval() throws Exception {
		TLStructuredTypePart approved = _milestone.tType().getPart("approved");
		assertEquals(TLModelNamingConvention.resourceKey(approved).getKey(),
			script("//tree-table/columns/computed-column[@name='approved']/label/@key"));
	}

	private List<String> titles() {
		List<String> result = new ArrayList<>();
		for (Object ticket : (Collection<?>) _milestone.tValueByName(TICKETS)) {
			result.add((String) ((TLObject) ticket).tValueByName(TITLE));
		}
		result.sort(null);
		return result;
	}

	/** Runs the command "New ticket" for the milestone. */
	private void newTicket() throws Exception {
		change("milestone -> " + script(
			"//generic-command[@inputs='selectedMilestone as milestone']/with-transaction/execute-script"
				+ "[contains(@function, 'new(')]/@function"),
			_milestone);
	}

	/** The script at the given place of the shipped view. */
	private static String script(String xpath) throws Exception {
		try (InputStream in = FileManager.getInstance().getStream(ViewLoader.fullPath(VIEW))) {
			Document view = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
			String result = XPathFactory.newInstance().newXPath().evaluate(xpath, view);
			assertFalse("No script at: " + xpath, result.isBlank());
			return result;
		}
	}

	private void change(String script, Object argument) throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), argument);
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestTreeDemo.class);
	}

}
