/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import junit.framework.Test;

import org.w3c.dom.Document;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;

/**
 * Test of the view <code>demo/data-list-status-demo.view.xml</code>: the order of the groups, which is
 * the order of their first rows, does not depend on the names of the tickets in them.
 */
@SuppressWarnings("javadoc")
public class TestStatusList extends AbstractSearchExpressionTest {

	private static final String VIEW = "demo/data-list-status-demo.view.xml";

	private static final String TICKET = "demo.tickets:Ticket";

	private static final String STATUS = "demo.tickets:TicketStatus";

	private static final String OPEN = "open";

	private static final String IN_PROGRESS = "inProgress";

	private static final String CLOSED = "closed";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clear();
	}

	@Override
	protected void tearDown() throws Exception {
		clear();
		super.tearDown();
	}

	public void testView() throws Exception {
		assertNotNull(ViewLoader.loadView(ViewLoader.fullPath(VIEW)));
	}

	/** The groups stand in the order of the status, the tickets of a group in the order of their names. */
	public void testGroupsByStatus() throws Exception {
		newTicket("a", CLOSED, null);
		newTicket("D", OPEN, null);
		newTicket("b", IN_PROGRESS, null);
		newTicket("c", OPEN, null);

		assertEquals(List.of("c", "D", "b", "a"), names(false));
		assertEquals(List.of(OPEN, IN_PROGRESS, CLOSED), groups(false));

		change("x -> all(`" + TICKET + "`).filter(t -> $t.get(`" + TICKET + "#name`) == 'c').foreach(t -> $t.set(`"
			+ TICKET + "#status`, `" + STATUS + "#" + CLOSED + "`))");
		assertEquals(List.of("D", "b", "a", "c"), names(false));
		assertEquals(List.of(OPEN, IN_PROGRESS, CLOSED), groups(false));
	}

	/** The groups stand in the order of the categories, the tickets without category at the end. */
	public void testGroupsByCategory() throws Exception {
		newTicket("a", OPEN, null);
		newTicket("d", OPEN, "bug");
		newTicket("b", CLOSED, "Question");
		newTicket("e", CLOSED, "Feature");
		newTicket("c", IN_PROGRESS, "Question");

		assertEquals(List.of("d", "e", "b", "c", "a"), names(true));
		assertEquals(4, groups(true).size());
	}

	/** The names of the tickets in the order the list shows them, within the groups. */
	private List<Object> names(boolean byCategory) throws Exception {
		List<Object> result = new ArrayList<>();
		for (Object ticket : rows(byCategory)) {
			result.add(((TLObject) ticket).tValueByName("name"));
		}
		return result;
	}

	/** The groups in the order of their first rows. */
	private List<Object> groups(boolean byCategory) throws Exception {
		Set<Object> result = new LinkedHashSet<>();
		for (Object ticket : rows(byCategory)) {
			Object group = execute(search(script("//data-list/group-by")), ticket, Boolean.valueOf(byCategory));
			result.add(group instanceof TLClassifier classifier ? classifier.getName() : group);
		}
		return new ArrayList<>(result);
	}

	private Collection<?> rows(boolean byCategory) throws Exception {
		return (Collection<?>) execute(search(script("//data-list/rows")), Boolean.valueOf(byCategory));
	}

	private void newTicket(String name, String status, String category) throws Exception {
		change("x -> { ticket = new(`" + TICKET + "`); $ticket.set(`" + TICKET + "#name`, '" + name + "');"
			+ " $ticket.set(`" + TICKET + "#status`, `" + STATUS + "#" + status + "`);"
			+ " $ticket.set(`" + TICKET + "#category`, " + (category == null ? "null" : "'" + category + "'") + "); }");
	}

	private void clear() throws Exception {
		change("x -> all(`" + TICKET + "`).delete()");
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

	private void change(String script) throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), new Object[] { null });
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestStatusList.class);
	}

}
