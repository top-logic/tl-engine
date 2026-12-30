/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;

import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.InvisibleCharacters;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.persistency.attribute.macro.MacroEvaluation;
import com.top_logic.util.Resources;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * The log of a conversation as files for an issue: one for reading and one with everything that was
 * recorded.
 *
 * <p>
 * A log has the runs of the conversation, oldest first, as far as the given rights allow reading
 * their turns, and in each run what is recorded at this moment.
 * </p>
 *
 * <p>
 * A person reads both files outside this application, so their {@link InvisibleCharacters invisible
 * characters} are to be seen: the file for reading names them by their code, the other one has them in
 * the escaped notation of JSON, which keeps the recorded text.
 * </p>
 */
final class SessionLog {

	/** Content type of the file for reading. */
	static final String HTML_TYPE = "text/html";

	/** Content type of the file with everything recorded. */
	static final String JSON_TYPE = "application/json";

	/**
	 * What the name of both files starts with; the time follows, so that a later log attached to the
	 * same issue has another name.
	 */
	static final String NAME_PREFIX = "conversation-log-";

	/** Property of the JSON file: the list of its runs. */
	static final String RUNS = "runs";

	/** Property of a run: the identifier of the run. */
	static final String RUN_ID = "runId";

	/** Property of a run: the identifier of the run that started it, <code>null</code> for a run of the user. */
	static final String PARENT_RUN_ID = "parentRunId";

	/** Property of a run: the name of its agent. */
	static final String AGENT = "agent";

	/** Property of a run: the model it started with. */
	static final String MODEL = "model";

	/** Property of a run: its state. */
	static final String STATUS = "status";

	/** Property of a run: when it started, in ISO 8601. */
	static final String STARTED_AT = "startedAt";

	/** Property of a run: its turns, as {@link ConversationLogSerializer} writes them. */
	static final String CONVERSATION = "conversation";

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

	private static final String STYLE = """
		body { font-family: sans-serif; margin: 2em; }
		pre { white-space: pre-wrap; background: #f4f4f4; padding: 0.5em; }
		.aiTrPart { margin: 0.5em 0; padding-left: 0.75em; border-left: 3px solid #ccc; }
		.aiTrUser .aiTrPart { border-color: #36c; }
		.aiTrText, .aiTrThinking, .aiTrAnswer { white-space: pre-wrap; }
		.aiTrThinking, .aiTrTime, .aiTrNote { color: #666; }
		.aiTrKind { font-weight: bold; }
		.aiTrAlert { color: #b00; }
		""";

	private SessionLog() {
		// Static utility.
	}

	/**
	 * The log of the given conversation.
	 *
	 * @param session
	 *        The conversation.
	 * @param security
	 *        The rights of the user who sends the log.
	 * @return A file of type {@link #HTML_TYPE} and one of type {@link #JSON_TYPE}, or an empty list if
	 *         there is nothing recorded the user may read.
	 */
	static List<BinaryData> files(AgentSession session, ModelSecurity security) {
		List<AgentExecution> runs = runsOf(session).stream()
			.filter(run -> mayReadTurns(run, security))
			.filter(run -> !AgentExecutionStore.getInstance().turnsOf(run).isEmpty())
			.toList();
		if (runs.isEmpty()) {
			return List.of();
		}
		String name = NAME_PREFIX + TIME.format(LocalDateTime.now());
		return List.of(file(html(runs), HTML_TYPE, name + ".html"), file(json(runs), JSON_TYPE, name + ".json"));
	}

	/**
	 * The runs of the given conversation, oldest first. The one place that knows how a conversation
	 * holds its runs.
	 */
	private static List<AgentExecution> runsOf(AgentSession session) {
		return AgentExecutionStore.getInstance().executionsOf(session);
	}

	private static boolean mayReadTurns(AgentExecution run, ModelSecurity security) {
		return security.canRead(run)
			&& security.canRead(run, TlAiExecutionFactory.getTranscriptHtmlAgentExecutionAttr());
	}

	private static BinaryData file(String content, String contentType, String name) {
		return BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8), contentType, name);
	}

	private static String html(List<AgentExecution> runs) {
		String title = Resources.getInstance().getString(I18NConstants.LOG_TITLE);
		StringBuilder body = new StringBuilder();
		TagWriter head = new TagWriter();
		head.beginTag(HTMLConstants.HEAD);
		head.beginBeginTag(HTMLConstants.META);
		head.writeAttribute(HTMLConstants.CHARSET_ATTR, "utf-8");
		head.endEmptyTag();
		textTag(head, HTMLConstants.TITLE, title);
		head.beginTag(HTMLConstants.STYLE_ELEMENT);
		head.writeText(STYLE);
		head.endTag(HTMLConstants.STYLE_ELEMENT);
		head.endTag(HTMLConstants.HEAD);

		body.append("<!DOCTYPE html>\n<html>");
		body.append(head);
		body.append("<body>");
		body.append(heading(HTMLConstants.H1, title));
		for (AgentExecution run : runs) {
			body.append(heading(HTMLConstants.H2,
				InvisibleCharacters.name((String) run.tValueByName(AgentExecution.DISPLAY_NAME_ATTR))));
			body.append(MacroEvaluation.toHtml(run,
				(SearchExpression) run.tValueByName(AgentExecution.TRANSCRIPT_HTML_ATTR)));
		}
		body.append("</body></html>");
		return body.toString();
	}

	private static String heading(String tag, String text) {
		TagWriter out = new TagWriter();
		textTag(out, tag, text);
		return out.toString();
	}

	private static void textTag(TagWriter out, String tag, String text) {
		out.beginTag(tag);
		out.writeText(text);
		out.endTag(tag);
	}

	private static String json(List<AgentExecution> runs) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			json.beginObject();
			json.name(RUNS);
			json.beginArray();
			for (AgentExecution run : runs) {
				AgentExecution parent = run.getParentExecution();
				Date startedAt = run.getStartedAt();
				List<PersistedTurn> turns = AgentExecutionStore.getInstance().readTurns(run);
				json.beginObject();
				json.name(RUN_ID).value(run.getRunId());
				json.name(PARENT_RUN_ID).value(parent == null ? null : parent.getRunId());
				json.name(AGENT).value(run.getAgentName());
				json.name(MODEL).value(run.getModel());
				json.name(STATUS).value(run.getStatus().getName());
				json.name(STARTED_AT).value(startedAt == null ? null : startedAt.toInstant().toString());
				json.name(CONVERSATION).jsonValue(ConversationLogSerializer.dtosToJson(turns));
				json.endObject();
			}
			json.endArray();
			json.endObject();
		} catch (IOException ex) {
			throw new IllegalStateException("Writing to memory cannot fail.", ex);
		}
		return InvisibleCharacters.escapeJson(buffer.toString());
	}

}
