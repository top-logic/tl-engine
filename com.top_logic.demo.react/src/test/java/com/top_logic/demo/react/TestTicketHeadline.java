/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.demo.react.model.tickets.DemoTicketsFactory;
import com.top_logic.demo.react.model.tickets.HeadlineStorage;
import com.top_logic.demo.react.model.tickets.Ticket;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the {@link HeadlineStorage}: the headline of a ticket with and without a name.
 */
@SuppressWarnings("javadoc")
public class TestTicketHeadline extends AbstractSearchExpressionTest {

	private static final String STATUS_TYPE = "demo.tickets:TicketStatus";

	private static final String OPEN = "open";

	private static final String NAME = "Crash";

	/** An empty name leaves no trace in the headline. */
	public void testHeadline() {
		TLObject ticket = TransientModelFactory.createTransientObject(DemoTicketsFactory.getTicketType());
		TLClassifier open = ((TLEnumeration) TLModelUtil.findType(STATUS_TYPE)).getClassifier(OPEN);
		ticket.tUpdateByName(Ticket.STATUS_ATTR, open);
		String status = "(" + ticket.tValueByName(Ticket.STATUS_LABEL_ATTR) + ")";

		assertEquals(status, ticket.tValueByName(Ticket.HEADLINE_ATTR));

		ticket.tUpdateByName(Ticket.NAME_ATTR, NAME);
		assertEquals(NAME + " " + status, ticket.tValueByName(Ticket.HEADLINE_ATTR));
	}

	public static Test suite() {
		return suite(TestTicketHeadline.class);
	}

}
