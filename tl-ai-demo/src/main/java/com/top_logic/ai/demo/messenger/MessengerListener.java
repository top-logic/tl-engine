/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.messenger;

import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.InteractionAnswer;
import com.top_logic.ai.core.agent.approval.InteractionListener;
import com.top_logic.ai.core.agent.approval.InteractionOption;
import com.top_logic.ai.core.agent.approval.PendingApproval;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * The demo's way to the person for one run: puts every approval and question of the run into a
 * message of the model {@code demo.messenger}, and marks the message when its request ended.
 *
 * <p>
 * The engine calls a listener one call after the other for one run, on a thread of its own and in
 * a system context, so each call writes in a transaction of its own without an access check. The
 * messages of the run are kept by request id, because {@link #ended(String, InteractionAnswer)}
 * names nothing else.
 * </p>
 */
final class MessengerListener implements InteractionListener {

	/** The way of an answer given on the page "Messages", as the conversation log shows it. */
	static final String ANSWERED_VIA = "demo-messenger";

	static final String MESSAGE_TYPE = "demo.messenger:Message";

	static final String REQUEST_ID = "requestId";

	private static final String KIND = "demo.messenger:MessageKind#";

	private static final String STATUS = "demo.messenger:MessageStatus#";

	private final Person _recipient;

	private final TLObject _invoice;

	private final Map<String, TLObject> _messages = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link MessengerListener}.
	 *
	 * @param recipient
	 *        The person the run asks.
	 * @param invoice
	 *        The invoice the run checks.
	 */
	MessengerListener(Person recipient, TLObject invoice) {
		_recipient = recipient;
		_invoice = invoice;
	}

	@Override
	public void approvalAsked(PendingApproval approval) {
		ApprovalRequest request = approval.request();
		ApprovalPreview preview = request.preview();
		Resources resources = Resources.getInstance(Resources.findBestLocale(_recipient));
		String title = preview == null || preview.title() == null ? request.toolName()
			: resources.getString(preview.title());
		create(approval.id(), "APPROVAL", title, message -> {
			message.tUpdateByName("text", request.displayReason());
			message.tUpdateByName("details",
				preview == null ? details(request.arguments()) : details(preview, resources));
			message.tUpdateByName("everyCall", Boolean.valueOf(request.confirmEveryCall()));
		});
	}

	@Override
	public void questionAsked(UserInteractionRequest question) {
		if (question.getElicitation() != null) {
			// Only the card in the chat answers a question of an MCP server.
			return;
		}
		String header = question.getHeader();
		create(question.getId(), "QUESTION", header == null || header.isBlank() ? "askUser" : header, message -> {
			message.tUpdateByName("text", question.getQuestion());
			message.tUpdateByName("options", question.getOptions().stream()
				.map(InteractionOption::label)
				.collect(Collectors.joining("\n")));
		});
	}

	@Override
	public void ended(String requestId, InteractionAnswer answer) {
		TLObject message = _messages.remove(requestId);
		if (message == null) {
			return;
		}
		write(() -> {
			message.tUpdateByName("status", status(switch (answer.state()) {
				case RESOLVED -> "ANSWERED";
				case TIMED_OUT -> "TIMED_OUT";
				case CANCELLED, PENDING -> "STOPPED";
			}));
			message.tUpdateByName("answer", answer.response());
			message.tUpdateByName("comment", answer.comment());
			message.tUpdateByName("answeredVia", answer.answeredVia());
			message.tUpdateByName("endedAt", new Date());
		});
	}

	private void create(String requestId, String kind, String title, Consumer<TLObject> content) {
		write(() -> {
			TLClass type = (TLClass) TLModelUtil.findType(MESSAGE_TYPE);
			TLObject message = ModelService.getInstance().getFactory().createObject(type, null);
			message.tUpdateByName("recipient", _recipient);
			message.tUpdateByName("invoice", _invoice);
			message.tUpdateByName("kind", TLModelUtil.<TLClassifier> findPart(KIND + kind));
			message.tUpdateByName("status", status("OPEN"));
			message.tUpdateByName("title", title);
			message.tUpdateByName(REQUEST_ID, requestId);
			message.tUpdateByName("askedAt", new Date());
			content.accept(message);
			_messages.put(requestId, message);
		});
	}

	private static TLClassifier status(String name) {
		return TLModelUtil.findPart(STATUS + name);
	}

	private static String details(Map<String, Object> arguments) {
		return arguments.entrySet().stream()
			.map(entry -> entry.getKey() + ": " + entry.getValue())
			.collect(Collectors.joining("\n"));
	}

	/** What the call sends, as the card of the chat shows it: the texts and the names of the files. */
	private static String details(ApprovalPreview preview, Resources resources) {
		return Stream.concat(
			preview.fields().stream().map(field -> resources.getString(field.label()) + ": " + field.text()),
			preview.files().stream().map(ApprovalPreview.File::name))
			.collect(Collectors.joining("\n"));
	}

	private static void write(Runnable change) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		Transaction tx = kb.beginTransaction();
		try {
			change.run();
			tx.commit();
		} finally {
			tx.rollback();
		}
	}

}
