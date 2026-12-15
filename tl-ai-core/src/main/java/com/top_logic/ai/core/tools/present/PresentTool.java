/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.present;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.model.TLObject;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.ai.core.tools.script.QueryLanguage;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;

/**
 * Shows model objects to the user - as a table, a tree table, a chart or a form - or data computed
 * from them, in
 * whatever the user is looking at beside the conversation.
 *
 * <p>
 * The agent says <em>what</em> to show: a TL-Script query or the ids of objects it already holds,
 * and how. This class finds the objects, with the acting user's rights, and checks that the request
 * can be shown at all; <em>where</em> it is shown is a subclass's business ({@link #deliver}). A
 * chat page puts it into its pane, an eval records it. An application gets the tool by registering
 * one of those subclasses as the factory {@code present}; tl-ai-core registers none, because without
 * a page there is nothing to show on. For the same reason a run that has no place to show anything
 * is not offered the tool at all ({@link #noPlaceToShow}).
 * </p>
 *
 * <h2>Why a query</h2>
 *
 * <p>
 * "Show me all events as a table" used to cost a model ten tool calls: load the skill with the
 * instance tools, list the instances, fetch each one, write a Markdown table, cite every row. With a
 * query the server finds the objects itself and the page renders them with their own columns, so the
 * same request is one call. The objects come back in the answer as their identity
 * ({@link ReadFilter#disclose(Object)}), so the model can talk about them without fetching them again.
 * </p>
 *
 * <h2>Data, not only objects</h2>
 *
 * <p>
 * "How many per status" is the most common chart question, and its answer is no set of objects: it
 * is a count per group, which the query computes. A query may therefore return data, in the format a
 * developer's chart script returns - a whole Chart.js configuration, as the {@code data} of a
 * {@code <chartjs>} component or a {@code <chart>} element computes it - or one of its short forms, a
 * dictionary from label to number or a list of records. See {@link ChartData}. Such a chart has no
 * object behind its points, so a click on one opens nothing.
 * </p>
 *
 * <h2>What bounds it</h2>
 *
 * <ul>
 * <li><b>Rights.</b> A query's objects are reduced to the ones the acting user may discover
 * ({@link ReadFilter#discoverable(java.util.Collection)}), as a table of the application shows them.
 * Ids are resolved with the same rights
 * ({@link TidResolver#resolveDiscoverable}) and all or nothing: one undiscoverable or unknown id
 * refuses the call, since a page showing three of four objects the model named would quietly lie
 * about what the user sees.</li>
 * <li><b>No writes.</b> The query changes no stored data: it may create and set transient objects -
 * the rows of an evaluation that is not to be stored - but a write to the knowledge base or an
 * effect outside it refuses the call ({@link TLScriptExecutor#executeTransient}). The chart functions
 * are refused when they would change anything ({@link TLScriptExecutor#compileReadOnly}). That is why
 * the tool is {@link ToolMode#READ} and needs no approval - the approval dialog would sit in the very
 * page this is trying to fill.</li>
 * <li><b>Checked before shown.</b> A chart's functions are tried on every object first, so a function
 * that fails or a value that is not a number is answered as an error the model can correct, rather
 * than as an empty chart. Data is checked the same way, and bounded: what lies beyond
 * {@link ChartData#MAX_POINTS} points is cut, and the answer says so.</li>
 * </ul>
 */
public abstract class PresentTool {

	/** How many objects the answer lists before it only counts the rest. */
	public static final int MAX_LISTED = 50;

	/** The key the object of a chart's point is disclosed under. */
	private static final String POINT_OBJECT = "object";

	/** The key the label of a chart's point is written under. */
	private static final String POINT_LABEL = "label";

	/** The key the value of a chart's point is written under. */
	private static final String POINT_VALUE = "value";

	/**
	 * Shows objects to the user beside the conversation.
	 *
	 * @param query
	 *        TL-Script expression evaluating to the objects or the data to show; alternative to
	 *        {@code ids}.
	 * @param ids
	 *        Ids of objects the model already holds; alternative to {@code query}.
	 * @param as
	 *        How to show them; {@code null} for a form of one object, a table of several and a chart
	 *        of data.
	 * @param chart
	 *        What a chart computes from each object, required for a {@link PresentAs#CHART chart} of
	 *        objects; for data only its kind, and nothing for a whole Chart.js configuration.
	 * @param children
	 *        TL-Script function of one object computing its children, required for a
	 *        {@link PresentAs#TREE_TABLE tree table} and refused for everything else. Like the query, it
	 *        may create transient children.
	 * @param types
	 *        Qualified names of the types on the levels of a {@link PresentAs#TREE_TABLE tree table},
	 *        whose attributes it offers as columns; refused for everything else.
	 * @param title
	 *        What to call the view, or {@code null}.
	 * @param channel
	 *        Where on the page, for a page that offers more than one place; {@code null} otherwise.
	 * @param context
	 *        The run, supplying the rights the objects are found with.
	 * @return What the user now sees, with the objects as their identity or the data's labels and
	 *         values, or why nothing was shown.
	 */
	@ToolMethod(
		description = "Show model objects, or data computed from them, to the user beside this conversation, "
			+ "as a table, a tree table, a chart or a form. Use it whenever the user asks to see, show, list, open, "
			+ "display or chart something, and for any answer that is a set of objects - never write such "
			+ "a set as a Markdown table. Pass a TL-Script 'query'; the server evaluates it with the "
			+ "user's rights, so do not list or fetch anything yourself first. The query returns either "
			+ "(1) objects, e.g. all(`module:Type`).filter(x -> ...): 'as' TABLE (columns come from the "
			+ "type), TREE_TABLE with 'children' (the query returns the top-level objects, the rows below "
			+ "each are its children - for objects in a hierarchy, such as parts of parts or folders of "
			+ "folders), FORM (exactly one object) or CHART with chart={kind, label, value}; or (2) data: "
			+ "{label: number}, e.g. a count per group all(`module:Type`).groupBy(x -> "
			+ "$x.get(`module:Type#status`), g -> $g.size()), or {label: {series: number}} or a list of "
			+ "records [{\"label\": ..., \"a\": 1, \"b\": 2}] for several series - as CHART with "
			+ "chart={kind} or as TABLE; or (3) for any other chart (stacked, bars with a line, two axes) "
			+ "a whole Chart.js configuration {'type': 'bar', 'data': {'labels': [...], 'datasets': "
			+ "[{'label': ..., 'data': [...], 'type': 'line', 'stack': ...}]}, 'options': {...}}, exactly as a "
			+ "chart component's script returns it - then omit 'chart'. Pass 'ids' instead of a query only "
			+ "for objects you already hold. Omitted, 'as' is TREE_TABLE with 'children', otherwise FORM "
			+ "for one object, TABLE for several and CHART for data. To show rows that are not stored - an evaluation, a comparison - the query may "
			+ "create transient objects of a model type and set their attributes, e.g. list(1, 2, 3).map(n -> "
			+ "{o = new(`module:Type`, transient: true); $o.set(`module:Type#name`, ...); $o;}). Where no "
			+ "model type fits the rows, define one with modelInstantiateModule(definition), which takes a "
			+ "<module> element written as in a *.model.xml (with a name no module of the model has) and "
			+ "returns a transient module: {m = modelInstantiateModule('<module name=\"tmp.figures\"><class "
			+ "name=\"Figure\"><attributes><property name=\"name\" type=\"tl.core:String\"/><property "
			+ "name=\"amount\" type=\"tl.core:Double\"/></attributes></class></module>'); t = "
			+ "$m.get(`tl.model:TLModule#types`).indexBy(x -> $x.get(`tl.model:TLType#name`))['Figure']; "
			+ "list(1, 2, 3).map(n -> {o = new($t, transient: true); $o.set($t.attribute('name'), ...); "
			+ "$o;})} - the table shows its attributes as columns, in this order; a reference between "
			+ "classes of the module gives the children of a TREE_TABLE, and 'types' may name its "
			+ "classes, e.g. tmp.figures:Figure. Creating or changing "
			+ "stored objects is refused. Transient objects have no id: they are shown, but cannot be "
			+ "passed as 'ids' later. This changes no stored data. After it, answer in one or two "
			+ "sentences what the user now sees, and call no further tool.",
		mode = ToolMode.READ, group = ToolGroups.INTERACTION,
		marking = AnswerMarking.TOOL, unavailable = "noPlaceToShow")
	public String present(
			@P(value = "TL-Script expression evaluating to the objects or the data to show, e.g. "
				+ "all(`crm:Customer`).filter(c -> $c.get(`crm:Customer#active`)), or "
				+ "all(`crm:Customer`).groupBy(c -> $c.get(`crm:Customer#region`), g -> $g.size()). "
				+ "Use the qualified names outlineModel or searchModel reported.",
				required = false) String query,
			@P(value = "Ids of objects you already hold: the " + ReadFilter.TID + " of each, as tool results "
				+ "wrote it. Instead of 'query'.", required = false) List<String> ids,
			@P(value = "TABLE, TREE_TABLE, CHART or FORM. Omit to get a tree table with 'children', otherwise "
				+ "a form for one object, a table for several and a chart of data.",
				required = false) PresentAs as,
			@P(value = "For as=CHART: kind (BAR, LINE or PIE); for objects also label and value - each a "
				+ "TL-Script function of one object, e.g. label: c -> $c.get(`crm:Customer#name`), value: "
				+ "c -> $c.get(`crm:Customer#revenue`). For data only kind. Omit it for a whole Chart.js "
				+ "configuration.", required = false) ChartSpec chart,
			@P(value = "For as=TREE_TABLE: TL-Script function of one object computing its children, e.g. "
				+ "n -> $n.get(`module:Part#parts`). It is applied to the objects of every level: for levels "
				+ "of different types tell them apart, e.g. n -> ifElse($n.instanceOf(`module:Order`), "
				+ "$n.get(`module:Order#lines`), list()), list() being no children. Like the query, it may "
				+ "create transient children, n -> list(1, 2).map(i -> {c = new(`module:Type`, transient: "
				+ "true); ...; $c;}). The tree shows each row by its label, plus the attributes the top "
				+ "levels share.", required = false) String children,
			@P(value = "For as=TREE_TABLE: the qualified names of the types on all levels of the tree, e.g. "
				+ "[\"module:Order\", \"module:OrderLine\"]. The user can then show any of their attributes "
				+ "as a column, also of levels shown only when a row is opened. Omitted, the types of the "
				+ "first two levels are taken.", required = false) List<String> types,
			@P(value = "Short title of the view in the user's language, e.g. \"Umsatz pro Kunde\".",
				required = false) String title,
			@P(value = "Page channel to write. Omit it: only needed when the page offers several.",
				required = false) String channel,
			ToolContext context) {
		String expression = trimmed(query);
		List<String> named = cleaned(ids);
		if (expression.isEmpty() && named.isEmpty()) {
			return "Error: nothing to show. Pass a TL-Script 'query' evaluating to the objects, or their 'ids'.";
		}
		if (!expression.isEmpty() && !named.isEmpty()) {
			return "Error: pass either 'query' or 'ids', not both.";
		}
		String childFunction = trimmed(children);
		if (!childFunction.isEmpty() && as != null && as != PresentAs.TREE_TABLE) {
			return "Nothing was presented: 'children' is for as=TREE_TABLE only. Omit it for " + as + ".";
		}
		PresentAs requested = as == null && !childFunction.isEmpty() ? PresentAs.TREE_TABLE : as;
		List<String> typeNames = cleaned(types);
		if (!typeNames.isEmpty() && requested != PresentAs.TREE_TABLE) {
			return "Nothing was presented: 'types' is for as=TREE_TABLE only. Omit it"
				+ (requested == null ? "." : " for " + requested + ".");
		}

		ReadFilter readFilter = ReadFilter.of(context);
		List<TLObject> objects;
		if (expression.isEmpty()) {
			objects = new ArrayList<>();
			for (String id : named) {
				try {
					// A discover check, with the acting user's rights: an object they may not see is
					// reported exactly like one that does not exist.
					objects.add(TidResolver.resolveDiscoverable(id, readFilter.security()));
				} catch (IllegalArgumentException ex) {
					// The resolver's message is a whole sentence that says which kind of wrong
					// identifier this was (TidDiagnostics); it is passed on as it stands.
					return "Nothing was presented: " + ex.getMessage();
				}
			}
		} else {
			TLScriptExecutor.ExecutionResult result = TLScriptExecutor.executeTransient(expression);
			if (!result.isSuccess()) {
				return "Nothing was presented: the query failed: " + (result.isRefusal()
					? result.getErrorMessage()
					: QueryLanguage.withReadingHelp(result.getErrorMessage()));
			}
			if (ChartData.isData(result.getResult())) {
				return presentData(result.getResult(), expression, requested, chart, trimmed(title), trimmed(channel),
					readFilter, context);
			}
			String notObjects = Presentation.notObjects(result.getResult());
			if (notObjects != null) {
				return "Nothing was presented: the query returned " + notObjects + ". Return model objects, "
					+ "data as {label: number} or a list of records, or a whole Chart.js configuration.";
			}
			objects = readFilter.discoverable(Presentation.asObjects(result.getResult()));
		}
		// Duplicates drop out here: the same object can be named twice, or found twice, and a table
		// showing it twice would be the page saying something the model did not.
		objects = List.copyOf(new LinkedHashSet<>(objects));
		if (objects.isEmpty()) {
			return expression.isEmpty()
				? "Nothing was presented: no object."
				: "Nothing was presented: the query found no object the user may see. Tell the user.";
		}

		PresentAs shownAs = requested != null ? requested : (objects.size() == 1 ? PresentAs.FORM : PresentAs.TABLE);
		String name = trimmed(title);
		String heading = name.isEmpty() ? null : name;
		String source = expression.isEmpty() ? null : expression;
		Presentation presentation;
		List<Presentation.Point> points = List.of();
		try {
			switch (shownAs) {
				case FORM:
					if (objects.size() != 1) {
						return "Nothing was presented: a FORM shows exactly one object, and this is "
							+ objects.size() + ". Use TABLE.";
					}
					presentation = Presentation.of(PresentAs.FORM, objects, heading, source);
					break;
				case CHART:
					if (chart == null || chart.kind() == null) {
						return "Nothing was presented: a CHART needs 'chart' with kind, label and value.";
					}
					presentation = Presentation.chart(objects, chart, heading, source);
					points = presentation.points();
					break;
				case TREE_TABLE:
					presentation = Presentation.tree(objects, childFunction, typeNames, readFilter, heading, source);
					// Tried on every top-level object before anything is shown, as a chart's functions
					// are: the page opens these rows at once, and a function failing there is the
					// model's error to correct, not an empty tree.
					for (TLObject object : objects) {
						presentation.children(object);
					}
					break;
				default:
					presentation = Presentation.of(PresentAs.TABLE, objects, heading, source);
					break;
			}
		} catch (IllegalArgumentException ex) {
			return "Nothing was presented: " + ex.getMessage();
		}

		String refusal = deliver(presentation, trimmed(channel), context);
		if (refusal != null) {
			return refusal;
		}
		return describe(presentation, points, readFilter);
	}

	/**
	 * Shows data a query computed: a chart, or a table of the chart's labels and numbers.
	 */
	private String presentData(Object result, String expression, PresentAs as, ChartSpec chart, String title,
			String channel, ReadFilter readFilter, ToolContext context) {
		if (chart != null && !(trimmed(chart.label()).isEmpty() && trimmed(chart.value()).isEmpty())) {
			return "Nothing was presented: 'label' and 'value' are functions of one object, and this query "
				+ "computed data, whose labels and numbers are already there. Pass chart={kind} only, or "
				+ "nothing for a whole Chart.js configuration.";
		}
		ChartKind kind = chart != null && chart.kind() != null ? chart.kind() : ChartKind.BAR;
		String heading = title.isEmpty() ? null : title;
		ChartData data;
		Presentation presentation;
		try {
			data = ChartData.of(result, kind, heading, readFilter);
			presentation = Presentation.data(as != null ? as : PresentAs.CHART, data, heading, expression);
		} catch (IllegalArgumentException ex) {
			return "Nothing was presented: " + ex.getMessage();
		}
		if (data.series().stream().allMatch(series -> series.values().isEmpty())) {
			return "Nothing was presented: the data holds no value the user may see. Tell the user.";
		}

		String refusal = deliver(presentation, channel, context);
		if (refusal != null) {
			return refusal;
		}
		return describeData(presentation, data);
	}

	/**
	 * Why the given run has no place to show anything, or <code>null</code> when it has one.
	 *
	 * <p>
	 * Asked before the model is offered this tool (see {@link ToolMethod#unavailable()}): a run that
	 * cannot be shown anything is not offered it, and answers a request to see objects in text instead
	 * of with a call that can only be refused. Every run has a place here; a subclass whose place a run
	 * can lack - a chat page that names no channel - says so, with the sentence {@link #deliver} would
	 * refuse with.
	 * </p>
	 *
	 * @param context
	 *        The run.
	 * @return The reason, phrased for the model, or <code>null</code>.
	 */
	protected String noPlaceToShow(ToolExecutionContext context) {
		return null;
	}

	/**
	 * Puts the presentation where the user sees it.
	 *
	 * @param presentation
	 *        What to show; its objects are discoverable by the acting user.
	 * @param channel
	 *        The place the model named, or the empty string when it named none.
	 * @param context
	 *        The run.
	 * @return {@code null} when the user now sees it, otherwise the sentence the model is answered
	 *         with instead - a whole sentence, since it is the tool's entire answer.
	 */
	protected abstract String deliver(Presentation presentation, String channel, ToolContext context);

	/**
	 * The answer to a call that reached the user: what is shown, and the objects as JSON, marked as
	 * business data - each object as its identity, a chart's point as its object, label and value.
	 */
	private static String describe(Presentation presentation, List<Presentation.Point> points,
			ReadFilter readFilter) {
		List<TLObject> objects = presentation.objects();
		Object shown;
		if (points.isEmpty()) {
			shown = objects;
		} else {
			List<Map<String, Object>> rows = new ArrayList<>(points.size());
			for (Presentation.Point point : points) {
				Map<String, Object> row = new LinkedHashMap<>();
				row.put(POINT_OBJECT, point.object());
				row.put(POINT_LABEL, point.label());
				row.put(POINT_VALUE, point.value());
				rows.add(row);
			}
			shown = rows;
		}
		String what;
		switch (presentation.as()) {
			case FORM:
				what = "The user now sees the form of this object:";
				break;
			case CHART:
				what = "The user now sees a " + presentation.chart().kind().name().toLowerCase() + " chart of "
					+ objects.size() + (objects.size() == 1 ? " object" : " objects") + " (label: value):";
				break;
			case TREE_TABLE:
				what = "The user now sees a tree table of " + objects.size()
					+ (objects.size() == 1 ? " top-level object" : " top-level objects")
					+ ", each opened to its children:";
				break;
			default:
				what = "The user now sees a table of " + objects.size()
					+ (objects.size() == 1 ? " object:" : " objects:");
				break;
		}
		return what + "\n" + readFilter.markedJson("present", shown, MAX_LISTED)
			+ "\nDo not repeat these as a table. Say in one or two sentences what the user sees.";
	}

	/**
	 * The answer to a call that showed data: what is shown, its labels with their values, marked as
	 * business data, and what was cut.
	 */
	private static String describeData(Presentation presentation, ChartData data) {
		List<String> labels = data.labels();
		List<ChartData.Series> series = data.series();
		StringBuilder rows = new StringBuilder();
		if (data.isTabular()) {
			int listed = Math.min(labels.size(), MAX_LISTED);
			for (int n = 0; n < listed; n++) {
				if (n > 0) {
					rows.append('\n');
				}
				rows.append(labels.get(n)).append(':');
				for (int s = 0; s < series.size(); s++) {
					List<?> values = series.get(s).values();
					Object value = n < values.size() ? values.get(n) : null;
					rows.append(s == 0 ? " " : ", ");
					if (series.size() > 1) {
						rows.append(series.get(s).name()).append(' ');
					}
					rows.append(value instanceof Number number ? ChartData.number(number) : "-");
				}
			}
			if (labels.size() > listed) {
				rows.append("\n... and ").append(labels.size() - listed).append(" more");
			}
		} else {
			for (int s = 0; s < series.size(); s++) {
				if (s > 0) {
					rows.append('\n');
				}
				rows.append(series.get(s).name()).append(": ").append(series.get(s).values().size()).append(" points");
			}
		}
		String what;
		String shape = labels.size() + (labels.size() == 1 ? " label" : " labels")
			+ (series.size() > 1 ? " in " + series.size() + " series" : "");
		if (presentation.as() == PresentAs.TABLE) {
			what = "The user now sees a table of " + shape + ":";
		} else {
			what = "The user now sees a " + data.type() + " chart of " + shape + ":";
		}
		String cut = data.cut();
		return what + "\n" + ReadFilter.marked("present", rows.toString())
			+ (cut == null ? "" : "\n" + cut)
			+ "\nDo not repeat these as a table. Say in one or two sentences what the user sees.";
	}

	private static String trimmed(String value) {
		return value == null ? "" : value.trim();
	}

	/** The given values without the blank ones, each once, in the order they were named. */
	private static List<String> cleaned(List<String> values) {
		if (values == null) {
			return List.of();
		}
		Set<String> result = new LinkedHashSet<>();
		for (String value : values) {
			if (value != null && !value.isBlank()) {
				result.add(value.trim());
			}
		}
		return new ArrayList<>(result);
	}
}
