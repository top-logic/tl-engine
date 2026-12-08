/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.document;

import java.util.Locale;

import com.top_logic.ai.core.agent.PresentationPlace;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.document.DocumentFormat;
import com.top_logic.model.search.document.DocumentKind;
import com.top_logic.model.search.document.DocumentKinds;
import com.top_logic.model.search.document.DocumentType;
import com.top_logic.model.search.document.FileView;
import com.top_logic.model.search.document.ScriptKind;
import com.top_logic.util.error.TopLogicException;

/**
 * The tool with which an agent writes a document for the user.
 *
 * <p>
 * A document is a source of a document kind ({@link DocumentKinds}), stored as a
 * {@link GeneratedDocument} of the conversation, which only the conversation's owner reads and
 * writes. It is shown beside the conversation ({@link PresentationPlace}), where the user exports
 * it to a file. The agent changes it afterwards with the text-edit tools on its source attribute.
 * </p>
 *
 * <p>
 * The source of a document of kind <code>script</code> is a TL-Script returning a file. It is run
 * here, read-only and with the rights of the user, by the write rule of the document API
 * ({@link DocumentType#prepare(DocumentKind, String)}); the file is stored with the source, and a
 * script that fails stores nothing.
 * </p>
 *
 * <h2>Why READ</h2>
 *
 * <p>
 * The tool is {@link ToolMode#READ}: it changes no business data and nothing another account
 * sees. What it writes is a document of the acting user's own conversation, stored by the
 * {@link AgentExecutionStore} on its writer thread outside the turn's transaction - the way a
 * screenshot of the browser tools is stored. An approval card for it would ask the user to confirm
 * the very thing they just asked for. The group is {@link ToolGroups#WORKSPACE}, the user's own
 * workspace, so an administrator grants the tool with it.
 * </p>
 */
public class DocumentTools {

	/** The answer for a run whose execution is not recorded: the document has no conversation. */
	static final String NOT_RECORDED =
		"Error: a document is kept in the conversation of a recorded agent run; this run is not recorded, so "
			+ "nothing was created. Answer in text instead.";

	/**
	 * The example script of the tool description, kept short; the skill
	 * <code>tl-design-script-document</code> has the reference.
	 */
	static final String SCRIPT_EXAMPLE = "pptDeck(name: \"Review\", slides: [pptTitle(\"Review\", \"Q3\"), "
		+ "pptContent(\"Sales grew\", content: pptBullets([\"North +18 %\", \"South +6 %\"]), notes: \"Start with North.\")])";

	/** What the answer tells the model to say once the user sees the document. */
	private static final String SHOWN_HINT =
		" The user now sees it beside the conversation, with its exports. Say in one sentence what you wrote; "
			+ "do not repeat its content.";

	/**
	 * Creates a {@link DocumentTools}.
	 */
	public DocumentTools() {
		// Required public no-arg constructor for ReflectiveToolFactory.
	}

	/**
	 * Why this run has nowhere to show a document, or <code>null</code> when it has a place.
	 */
	protected String noPlaceToShow(ToolExecutionContext context) {
		return PresentationPlace.get().noPlace(context);
	}

	/**
	 * Creates a document for the user and shows it.
	 */
	@ToolMethod(
		name = "createDocument",
		description = "Write a document for the user and show it beside the conversation. Use it whenever "
			+ "the user asks for a document, a file, a report, a write-up, a presentation, a spreadsheet or an HTML "
			+ "page to keep, download or send - not for an answer that belongs in the chat, and not for a page the "
			+ "application publishes under a URL of its own for others to open (only that is publishPage). A request "
			+ "for an HTML file or page with no word about publishing it is this tool. "
			+ "'kind' markdown is a Markdown text (headings, paragraphs, lists, tables, task lists '- [ ] item'); "
			+ "html is an HTML page or fragment, without scripts. The user exports these to PDF and other formats "
			+ "from the shown document: a text that should become a PDF is markdown or html, never a script. "
			+ "'kind' script is for a PowerPoint presentation, an Excel workbook or a file built from application "
			+ "data: 'content' is one read-only TL-Script expression returning the file, run now with the user's "
			+ "rights; the file is stored with the document. E.g. " + SCRIPT_EXAMPLE + ". Load the skill "
			+ "tl-design-script-document before writing a script: it has the functions and their arguments. "
			+ "Images only as data: URLs. "
			+ "To change the document later, read and edit its source with text-edit.readText and "
			+ "text-edit.editText on the object id and attribute this tool answers with (an edit of a script runs "
			+ "it again); do not create it again. "
			+ "This changes no data. After it, answer in one sentence what you wrote.",
		mode = ToolMode.READ, group = ToolGroups.WORKSPACE,
		marking = AnswerMarking.NONE, unavailable = "noPlaceToShow")
	public String createDocument(
			@P("Short title in the user's language, e.g. \"Projektbericht\"; an export adds the file extension.") String name,
			@P("markdown, html or script.") String kind,
			@P("The whole document in the language of its kind; for script one TL-Script expression returning the file.") String content,
			ToolContext context) {
		if (StringServices.isEmpty(name)) {
			return "Error: the document needs a name.";
		}
		DocumentKinds kinds = DocumentKinds.getInstance();
		String kindName = kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT);
		DocumentKind documentKind = kinds.getKind(kindName);
		if (documentKind == null) {
			return "Error: unknown kind '" + kind + "'. Use one of: " + String.join(", ", kinds.getNames()) + ".";
		}
		AgentExecution origin = context == null ? null : context.executionHandle().get();
		if (origin == null || !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return NOT_RECORDED;
		}
		DocumentType.Write write;
		try {
			write = DocumentType.prepare(documentKind, content);
		} catch (TopLogicException ex) {
			return "Error: nothing was created. " + TLScriptExecutor.messageOf(ex);
		}
		String id;
		try {
			id = AgentExecutionStore.getInstance().createDocument(origin, name.trim(), kindName, write);
		} catch (RuntimeException ex) {
			Logger.error("Storing a document failed: " + ex.getMessage(), ex, DocumentTools.class);
			return "Error: the document could not be stored: " + ex.getMessage();
		}
		TLObject document;
		try {
			context.catchUpWithCommits();
			document = TidResolver.resolve(id, ReadFilter.of(context).security());
		} catch (IllegalArgumentException ex) {
			return "Created the document '" + name + "'. It is kept with this conversation, but cannot be shown: "
				+ ex.getMessage();
		}
		String created = "Created the document '" + name + "' (kind " + kindName + "), object id '"
			+ ReadFilter.idOf(document) + "', source attribute '" + GeneratedDocument.SOURCE_ATTR + "'."
			+ (write.file() == null ? "" : " " + describe(write.file()));
		String refusal = PresentationPlace.get().show(document, context);
		if (refusal != null) {
			return created + " It is kept with this conversation, but was not shown: " + refusal;
		}
		return created + SHOWN_HINT;
	}

	/**
	 * What the agent is told about the file of a script: name, format, size, and what the
	 * {@link FileView} of its format says about its content.
	 */
	static String describe(BinaryData file) {
		DocumentFormat format = ScriptKind.format(file);
		StringBuilder result = new StringBuilder("File '").append(file.getName()).append("' (")
			.append(format.name()).append(", ").append(file.getSize()).append(" bytes).");
		FileView view = DocumentKinds.getInstance().getFileView(format.name());
		String content = view == null ? null : view.describe(file);
		if (content != null) {
			result.append(' ').append(content);
		}
		return result.toString();
	}

}
