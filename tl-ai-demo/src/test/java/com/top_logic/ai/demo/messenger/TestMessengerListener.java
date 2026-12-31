/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.messenger;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.demo.SecDemoPersonaTest;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of {@link MessengerListener}: the message shows what the card in the chat shows.
 */
@SuppressWarnings("javadoc")
public class TestMessengerListener extends SecDemoPersonaTest {

	/** A tool that asks at every call: what it sends is complete in the message, which says that it holds once. */
	public void testApprovalOfASendingTool() {
		ApprovalPreview preview = new ApprovalPreview(ResKey.text("Send mail"),
			List.of(new ApprovalPreview.Field(ResKey.text("To"), "bob@example.com\neve@example.com")),
			List.of(new ApprovalPreview.File("plan.txt", 10, "text/plain", null, null)));

		TLObject message = message("send", true, preview);

		assertEquals("Send mail", message.tValueByName("title"));
		assertEquals("To: bob@example.com\neve@example.com\nplan.txt", message.tValueByName("details"));
		assertEquals(Boolean.TRUE, message.tValueByName("everyCall"));
	}

	public void testOrdinaryApproval() {
		TLObject message = message("ordinary", false, null);

		assertEquals("someTool", message.tValueByName("title"));
		assertEquals("id: 42", message.tValueByName("details"));
		assertEquals(Boolean.FALSE, message.tValueByName("everyCall"));
	}

	private static TLObject message(String id, boolean everyCall, ApprovalPreview preview) {
		ApprovalRequest request = new ApprovalRequest(id, "someTool", "call", Map.of("id", "42"), ToolMode.EXTERNAL,
			"Reason", "Summary", Duration.ofSeconds(1), everyCall, preview);
		new MessengerListener(Person.byName(ANNA), null).approvalAsked(new PendingApproval(request, 0, null));
		TLClass type = (TLClass) TLModelUtil.findType(MessengerListener.MESSAGE_TYPE);
		for (TLObject message : MetaElementUtil.getAllInstancesOf(type, TLObject.class)) {
			if (id.equals(message.tValueByName(MessengerListener.REQUEST_ID))) {
				return message;
			}
		}
		throw new AssertionError("No message.");
	}

	public static Test suite() {
		return suite(TestMessengerListener.class);
	}

}
