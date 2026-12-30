/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.util.Collection;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * Answers a question about the data with one TL-Script expression, evaluated on the server.
 *
 * <p>
 * The tool for an answer that is <em>stated</em> rather than shown: "which event has the most
 * seats?", "how many registrations are there?". Selecting, sorting, maximum and minimum, top n,
 * counting, summing and filtering happen inside the expression, so the model reads the result and
 * never the rows it was computed from - which is what keeps a question over a thousand objects as
 * cheap as one over four (#616). To show objects, {@code present} takes the same kind of query.
 * </p>
 *
 * <h2>What bounds it</h2>
 *
 * <ul>
 * <li><b>Read only.</b> An expression that would create, set or delete anything - or have any other
 * side effect, anywhere in it - is refused before it runs
 * ({@link TLScriptExecutor#compileReadOnly(String)}), so the tool is {@link ToolMode#READ}, needs no
 * approval, and can be a core tool of an agent. Changing data is {@code changeData}'s, with its
 * approval.</li>
 * <li><b>Rights.</b> TL-Script reads with the model access rights of the acting user, and an object
 * in the result the user may not discover is left out ({@link ReadFilter#filtered(Object)}): the
 * result is the filtered view of the data, where {@code getInstance} shows the masked view with a
 * placeholder.</li>
 * <li><b>Size.</b> A list in the result is cut at {@link #MAX_ROWS} entries and says how many there
 * were: a question whose answer is a thousand rows is a question for {@code present}.</li>
 * </ul>
 *
 * <p>
 * Named {@code query} because that is what the model does with it, and because {@code present}'s
 * parameter of the same name takes the same expressions: what one of them is told about writing a
 * query holds for the other. A query that fails - it does not compile, or fails while it runs - is
 * answered with the language's reading functions ({@link QueryLanguage#READING}), which the
 * description leaves out; once per run, see {@link ReadingHelp}.
 * </p>
 */
public class QueryTool {

	/** How many entries of a list result are written out. */
	public static final int MAX_ROWS = 50;

	/**
	 * Creates a {@link QueryTool}.
	 */
	public QueryTool() {
		// Required public no-arg constructor for ReflectiveToolFactory.
	}

	/**
	 * Evaluates a read-only TL-Script expression and returns its result.
	 *
	 * @param expression
	 *        The expression.
	 * @param context
	 *        The run, supplying the rights the result is filtered with.
	 * @return The result as JSON - a value, an object as its identity, an array for a list, an object
	 *         for a dictionary; or why it could not be evaluated.
	 */
	@ToolMethod(
		description = "Answer a question about the data with one read-only TL-Script expression, "
			+ "evaluated on the server with the user's rights. Put selecting, sorting, max/min, "
			+ "top-n, counting, summing and filtering INTO the expression and read only the result - "
			+ "never list instances to evaluate rows yourself. E.g. "
			+ "all(`crm:Customer`).size(), "
			+ "all(`crm:Customer`).sort((c -> $c.get(`crm:Customer#revenue`)).comparator().desc()).firstElement() "
			+ "(sort takes a comparator, not a key), or "
			+ "all(`crm:Customer`).map(c -> $c.get(`crm:Customer#revenue`)).sum(). "
			+ "The result is JSON; an object in it comes back as {\"" + ReadFilter.TID + "\": ..., \""
			+ ReadFilter.TYPE + "\": ..., \"" + ReadFilter.DISPLAY + "\": ...} - pass its " + ReadFilter.TID
			+ " to other tools. The result holds only the objects you may see: an object you may not see is"
			+ " missing from a list, a reference to it is null, and size() counts only the ones you may see"
			+ " - unlike getInstance, which shows such an object as {\"" + ReadFilter.HIDDEN + "\": true} at"
			+ " its place. A list longer than " + MAX_ROWS + " entries comes back as {\"" + ReadFilter.ITEMS
			+ "\": [the first " + MAX_ROWS + "], \"" + ReadFilter.TOTAL + "\": n}. "
			+ "The expression must not change data. To SHOW objects to the user, call present "
			+ "with the query instead where you have it.",
		mode = ToolMode.READ, group = ToolGroups.DATA_READ,
		marking = AnswerMarking.TOOL)
	public String query(
			@P("TL-Script expression, using the qualified names outlineModel or searchModel reported.")
			String expression,
			ToolContext context) {
		String source = expression == null ? "" : expression.trim();
		if (source.isEmpty()) {
			return "Error: no expression. Pass a TL-Script expression, e.g. all(`crm:Customer`).size().";
		}
		TLScriptExecutor.ExecutionResult result = TLScriptExecutor.executeReadOnly(expression);
		if (!result.isSuccess()) {
			// Help on demand: the language's functions go with a query that failed for how it is
			// written, and with nothing else - a sheet in this tool's description would be paid for in
			// every request. A query refused for changing data is not helped by it.
			return "Error: " + (result.isRefusal() ? result.getErrorMessage()
				: context.readingHelp().withHelp(result.getErrorMessage()));
		}
		ReadFilter filter = ReadFilter.of(context);
		// The filtered view the secured evaluation of the script delivers: an object the principal may
		// not discover is missing, not a placeholder - also one the script found another way.
		Object visible = filter.filtered(result.getResult());
		String answer = filter.markedJson("query", visible, MAX_ROWS);
		if (visible instanceof Collection<?> many && many.size() > MAX_ROWS) {
			return answer + "\nThe list is cut at " + MAX_ROWS + " of " + many.size()
				+ " entries. Narrow the expression, aggregate it, or show the list with present.";
		}
		return answer;
	}
}
