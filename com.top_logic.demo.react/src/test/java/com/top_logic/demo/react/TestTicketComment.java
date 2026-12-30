/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.InputStream;
import java.util.Collection;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import junit.framework.Test;

import org.w3c.dom.Document;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.model.TLObject;

/**
 * Test of adding a comment to a ticket: the scripts of <code>tickets/comment-composer.view.xml</code>
 * and of the lists of comments displaying it.
 */
@SuppressWarnings("javadoc")
public class TestTicketComment extends AbstractSearchExpressionTest {

	private static final String COMPOSER = "tickets/comment-composer.view.xml";

	private static final String TICKET = "demo.tickets:Ticket";

	private static final String COMMENT = "demo.tickets:Comment";

	/** A comment added on the page of the tickets is stored together with its files. */
	public void testAddOnPage() throws Exception {
		assertAdded("tickets.view.xml");
	}

	/** A comment added in the dialog of a ticket of the board is stored together with its files. */
	public void testAddInDialog() throws Exception {
		assertAdded("board/ticket-detail.view.xml");
	}

	private void assertAdded(String view) throws Exception {
		assertNotNull(ViewLoader.loadView(ViewLoader.fullPath(view)));
		BinaryData file = BinaryDataFactory.createBinaryData(new byte[] { 1, 2, 3 }, "application/octet-stream", "a.bin");

		TLObject draft = (TLObject) execute(search("x -> new(`" + COMMENT + "`, transient: true)"), (Object) null);
		String fill = script(COMPOSER, "//store-form-state/with-result/execute-script/@function");
		assertSame("The list links the draft holding the files.", draft,
			execute(search("draft -> files -> " + fill), draft, List.of(file)));

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject ticket = (TLObject) execute(search("x -> new(`" + TICKET + "`)"), (Object) null);
			execute(search("ticket -> comment -> "
				+ script(view, "//object-list[@element-as='comment']/@link")), ticket, draft);

			TLObject comment = (TLObject) single(ticket.tValueByName("comments"));
			assertFalse(comment.tTransient());
			TLObject attachment = (TLObject) single(comment.tValueByName("attachments"));
			assertFalse(attachment.tTransient());
			assertEquals("a.bin", ((BinaryData) attachment.tValueByName("data")).getName());
		}
	}

	private static Object single(Object values) {
		Collection<?> collection = (Collection<?>) values;
		assertEquals(1, collection.size());
		return collection.iterator().next();
	}

	/** The script at the given place of the given shipped view. */
	private static String script(String view, String xpath) throws Exception {
		try (InputStream in = FileManager.getInstance().getStream(ViewLoader.fullPath(view))) {
			Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
			String result = XPathFactory.newInstance().newXPath().evaluate(xpath, document);
			assertFalse("No script at: " + xpath, result.isBlank());
			return result;
		}
	}

	public static Test suite() {
		return suite(TestTicketComment.class);
	}

}
