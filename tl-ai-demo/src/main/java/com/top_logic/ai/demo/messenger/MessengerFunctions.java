/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.messenger;

import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.chat.run.HeadlessChatOutcome;
import com.top_logic.ai.chat.run.HeadlessChatRequest;
import com.top_logic.ai.chat.run.HeadlessChatRun;
import com.top_logic.ai.chat.run.SessionRecord;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * The invoice check of the demo: an agent run without a chat window, whose approvals and questions
 * reach the person on the page "Messages" ({@link MessengerListener}), and the answer given there.
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #check(TLObject)} is called <code>demoMessengerCheck</code>.
 */
@ScriptPrefix("demoMessenger")
public class MessengerFunctions extends TLScriptFunctions {

	/**
	 * Starts an agent check of the given invoice as the current user, without a chat window.
	 *
	 * <p>
	 * The run is recorded in a chat of the user about the invoice, so it can also be followed and
	 * answered in the chat. Its approvals and questions become messages on the page "Messages". The
	 * function returns at once; the run works on a thread of its own.
	 * </p>
	 *
	 * @param invoice
	 *        The invoice to check.
	 */
	public static void check(@Mandatory TLObject invoice) {
		Person person = TLContext.currentUser();
		Resources resources = Resources.getInstance();
		String number = String.valueOf(invoice.tValueByName("invoiceNumber"));
		HeadlessChatRequest request = new HeadlessChatRequest(person,
			resources.getString(I18NConstants.CHECK_PROMPT__NUMBER_ID.fill(number, ReadFilter.idOf(invoice))),
			null, ApprovalMode.MANUAL,
			new SessionRecord(resources.getString(I18NConstants.CHECK_TITLE__NUMBER.fill(number)), invoice),
			new MessengerListener(person, invoice));
		Thread runner = new Thread(() -> run(request, number), "demo-messenger-check");
		runner.setDaemon(true);
		runner.start();
	}

	private static void run(HeadlessChatRequest request, String number) {
		try {
			HeadlessChatOutcome outcome = HeadlessChatRun.run(request, new CancellationToken());
			Logger.info("Check of invoice " + number + " ended: " + outcome.status(), MessengerFunctions.class);
		} catch (RuntimeException ex) {
			Logger.error("Check of invoice " + number + " failed.", ex, MessengerFunctions.class);
		}
	}

	/**
	 * Gives the current user's answer to the run that waits for the request of the given message.
	 *
	 * @param message
	 *        The message of the request.
	 * @param response
	 *        For an approval <code>APPROVED</code>, <code>APPROVED_FOR_SESSION</code> or
	 *        <code>REJECTED</code>; for a question the answer.
	 * @param comment
	 *        The reason of a rejection, empty for none.
	 * @throws TopLogicException
	 *         If the request has already ended.
	 */
	public static void respond(@Mandatory TLObject message, @Mandatory String response, String comment) {
		String requestId = (String) message.tValueByName(MessengerListener.REQUEST_ID);
		boolean taken = AccountRuns.respond(TLContext.currentUser(), requestId, response,
			comment == null || comment.isBlank() ? null : comment, null, MessengerListener.ANSWERED_VIA);
		if (!taken) {
			throw new TopLogicException(I18NConstants.ERROR_REQUEST_ENDED);
		}
	}

}
