/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.present;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.script.ReadingHelp;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;

/**
 * What the agent asked a page to show: a set of objects, and whether as a table, a tree table, a
 * chart or a form - or data a query computed, as a chart or a table.
 *
 * <p>
 * The value the {@code present} tool hands to a page. It carries the objects themselves, already
 * reduced to the ones the acting user may discover, or the computed data as {@link ChartData}, never the
 * expression that found them - a page re-evaluating the query would ask a second time, at another
 * moment and possibly with other rights, and could show something the agent never saw. The
 * {@link #query() query} is kept as text only to say where the objects or the data came from.
 * </p>
 *
 * <p>
 * A tree table carries its top-level objects and the function computing the children of an object
 * ({@link #children(TLObject)}), with the rights of the user it was presented for: a child list is
 * computed when the page opens a row, and holds only the children that user may discover. Like the
 * query, the function may create transient children (see {@link TLScriptExecutor#compileTransient(String)});
 * they are created anew whenever a row is opened.
 * </p>
 *
 * <p>
 * Every chart reaches the page in one format, the Chart.js configuration of {@link #chartData()}:
 * a chart of objects computes it from its objects, a chart of data carries it.
 * </p>
 *
 * <p>
 * Immutable. A page keeps one per step of its history, and going back to a step must show what that
 * step showed.
 * </p>
 */
public final class Presentation {

	/**
	 * The label and value of one object, as a chart draws it.
	 *
	 * @param object
	 *        The object the point stands for, which a click on the point opens.
	 * @param label
	 *        What the point is called.
	 * @param value
	 *        The point's number.
	 */
	public record Point(TLObject object, String label, Number value) {
		// Sole record.
	}

	private final PresentAs _as;

	private final List<TLObject> _objects;

	private final String _title;

	private final String _query;

	private final ChartSpec _chart;

	private final QueryExecutor _labelFunction;

	private final QueryExecutor _valueFunction;

	private final ChartData _data;

	private final String _childrenSource;

	private final QueryExecutor _childrenFunction;

	private final ReadFilter _readFilter;

	private final List<TLClass> _types;

	private Presentation(PresentAs as, List<TLObject> objects, String title, String query, ChartSpec chart,
			QueryExecutor labelFunction, QueryExecutor valueFunction, ChartData data) {
		this(as, objects, title, query, chart, labelFunction, valueFunction, data, null, null, null, List.of());
	}

	private Presentation(PresentAs as, List<TLObject> objects, String title, String query, ChartSpec chart,
			QueryExecutor labelFunction, QueryExecutor valueFunction, ChartData data, String childrenSource,
			QueryExecutor childrenFunction, ReadFilter readFilter, List<TLClass> types) {
		_as = as;
		_objects = List.copyOf(objects);
		_title = title;
		_query = query;
		_chart = chart;
		_labelFunction = labelFunction;
		_valueFunction = valueFunction;
		_data = data;
		_childrenSource = childrenSource;
		_childrenFunction = childrenFunction;
		_readFilter = readFilter;
		_types = List.copyOf(types);
	}

	/**
	 * A table or a form of the given objects.
	 *
	 * @param as
	 *        {@link PresentAs#TABLE} or {@link PresentAs#FORM}; a form takes exactly one object.
	 * @param objects
	 *        The objects, readable by the user the page belongs to.
	 * @param title
	 *        What the page calls this view, or {@code null} to let the page decide.
	 * @param query
	 *        The expression that found the objects, or {@code null} when they were named by id.
	 */
	public static Presentation of(PresentAs as, List<TLObject> objects, String title, String query) {
		if (as == PresentAs.CHART) {
			throw new IllegalArgumentException("A chart needs a ChartSpec, see chart(...).");
		}
		if (as == PresentAs.TREE_TABLE) {
			throw new IllegalArgumentException("A tree table needs a children function, see tree(...).");
		}
		if (as == PresentAs.FORM && objects.size() != 1) {
			throw new IllegalArgumentException("A form shows exactly one object, not " + objects.size() + ".");
		}
		return new Presentation(as, objects, title, query, null, null, null, null);
	}

	/**
	 * A chart of the given objects.
	 *
	 * @param objects
	 *        The objects, readable by the user the page belongs to.
	 * @param chart
	 *        What the chart computes from each of them.
	 * @param title
	 *        What the page calls this view, or {@code null} to let the page decide.
	 * @param query
	 *        The expression that found the objects, or {@code null} when they were named by id.
	 * @param help
	 *        The help the message of a function that does not compile is given with.
	 * @throws IllegalArgumentException
	 *         If a function of the spec does not compile; the message says which and why.
	 */
	public static Presentation chart(List<TLObject> objects, ChartSpec chart, String title, String query,
			ReadingHelp help) {
		QueryExecutor label = function("label", chart.label(), help);
		QueryExecutor value = function("value", chart.value(), help);
		return new Presentation(PresentAs.CHART, objects, title, query, chart, label, value, null);
	}

	/**
	 * A tree table of the given objects: they are its top-level rows, and the given function
	 * computes the children of a row.
	 *
	 * @param objects
	 *        The top-level objects, readable by the user the page belongs to.
	 * @param children
	 *        TL-Script function of one object computing its children. It may create transient
	 *        objects, but change no stored data.
	 * @param types
	 *        Qualified names of the types of the objects on every level of the tree, whose attributes
	 *        the page offers as columns; empty to let the page decide from the objects it shows first.
	 * @param readFilter
	 *        The rights of the user the page belongs to, which every child list is reduced to.
	 * @param title
	 *        What the page calls this view, or {@code null} to let the page decide.
	 * @param query
	 *        The expression that found the objects, or {@code null} when they were named by id.
	 * @param help
	 *        The help the message of a function that does not compile is given with.
	 * @throws IllegalArgumentException
	 *         If the children function does not compile or has an effect outside the knowledge base,
	 *         or a type is no class of the model; the message says why, for the model.
	 */
	public static Presentation tree(List<TLObject> objects, String children, List<String> types,
			ReadFilter readFilter, String title, String query, ReadingHelp help) {
		if (children == null || children.isBlank()) {
			throw new IllegalArgumentException("a TREE_TABLE needs 'children', a TL-Script function of one object"
				+ " computing its children, e.g. n -> $n.get(`module:Type#children`).");
		}
		QueryExecutor function;
		try {
			function = TLScriptExecutor.compileTransient(children);
		} catch (TLScriptExecutor.OutsideKnowledgeBase ex) {
			throw new IllegalArgumentException("the children function: " + ex.getMessage(), ex);
		} catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("the children function does not compile: "
				+ help.withHelp(ex.getMessage()), ex);
		}
		return new Presentation(PresentAs.TREE_TABLE, objects, title, query, null, null, null, null,
			children.trim(), function, readFilter, classes(types, objects));
	}

	/**
	 * The classes of the given qualified names, each once, in the order they were named.
	 *
	 * <p>
	 * A name is looked up in the application model, and else in the models of the given objects: a
	 * class of a transient module, e.g. one the query created with the TL-Script function
	 * {@code modelInstantiateModule()}, is no part of the application model.
	 * </p>
	 */
	private static List<TLClass> classes(List<String> names, List<TLObject> objects) {
		LinkedHashSet<TLClass> result = new LinkedHashSet<>();
		for (String name : names) {
			if (name == null || name.isBlank()) {
				continue;
			}
			TLType type = findType(name.trim(), objects);
			if (!(type instanceof TLClass tlClass)) {
				throw new IllegalArgumentException("'" + name.trim() + "' in 'types' is no class of objects but a "
					+ type.getModelKind().name().toLowerCase() + ".");
			}
			result.add(tlClass);
		}
		return List.copyOf(result);
	}

	private static TLType findType(String name, List<TLObject> objects) {
		try {
			return TLModelUtil.findType(name);
		} catch (TopLogicException ex) {
			Set<TLModel> tried = new HashSet<>();
			tried.add(ModelService.getApplicationModel());
			for (TLObject object : objects) {
				TLModel model = object.tType().getModel();
				if (model == null || !tried.add(model)) {
					continue;
				}
				try {
					return TLModelUtil.findType(model, name);
				} catch (TopLogicException notThere) {
					// Try the model of the next object.
				}
			}
			throw new IllegalArgumentException("there is no type '" + name + "' for 'types'. Pass the"
				+ " qualified names 'module:Type' as outlineModel or searchModel list them, or the names of"
				+ " the module the query created with modelInstantiateModule().", ex);
		}
	}

	/**
	 * A chart or a table of data a query computed.
	 *
	 * @param as
	 *        {@link PresentAs#CHART} or {@link PresentAs#TABLE}; a table takes data that
	 *        {@link ChartData#isTabular() reads as one}.
	 * @param data
	 *        The data, already reduced to what the user may discover.
	 * @param title
	 *        What the page calls this view, or {@code null} to let the page decide.
	 * @param query
	 *        The expression that computed the data.
	 * @throws IllegalArgumentException
	 *         If the data cannot be shown as asked; the message says why, for the model.
	 */
	public static Presentation data(PresentAs as, ChartData data, String title, String query) {
		switch (as) {
			case FORM:
				throw new IllegalArgumentException("a FORM shows one object, and the query computed data. Use CHART"
					+ " or TABLE.");
			case TREE_TABLE:
				throw new IllegalArgumentException("a TREE_TABLE shows objects and their children, and the query"
					+ " computed data. Use CHART or TABLE.");
			case TABLE:
				if (!data.isTabular()) {
					throw new IllegalArgumentException("a TABLE shows a label and numbers per row, and this chart's"
						+ " points have coordinates of their own. Use CHART.");
				}
				break;
			default:
				break;
		}
		return new Presentation(as, List.of(), title, query, null, null, null, data);
	}

	private static QueryExecutor function(String name, String source, ReadingHelp help) {
		if (source == null || source.isBlank()) {
			throw new IllegalArgumentException("The chart has no " + name + " function. Pass a TL-Script function"
				+ " of one object, e.g. e -> $e.get(`module:Type#attribute`).");
		}
		try {
			return TLScriptExecutor.compileReadOnly(source);
		} catch (TLScriptExecutor.NotReadOnly ex) {
			throw new IllegalArgumentException("The chart's " + name + " function: " + ex.getMessage(), ex);
		} catch (IllegalArgumentException ex) {
			throw new IllegalArgumentException("The chart's " + name + " function does not compile: "
				+ help.withHelp(ex.getMessage()), ex);
		}
	}

	/**
	 * Whether this shows data a query computed rather than objects.
	 */
	public boolean isData() {
		return _data != null;
	}

	/**
	 * How the objects are shown.
	 */
	public PresentAs as() {
		return _as;
	}

	/**
	 * The objects, in the order they are shown; empty for {@link #isData() data}.
	 */
	public List<TLObject> objects() {
		return _objects;
	}

	/**
	 * What the page calls this view, or {@code null} when the agent named nothing.
	 */
	public String title() {
		return _title;
	}

	/**
	 * The expression that found the objects, or {@code null} when they were named by id.
	 */
	public String query() {
		return _query;
	}

	/**
	 * What a chart of objects computes from each of them, or {@code null} for a table, a tree table, a
	 * form, or
	 * {@link #isData() data}.
	 */
	public ChartSpec chart() {
		return _chart;
	}

	/**
	 * The TL-Script function computing the children of an object in a {@link PresentAs#TREE_TABLE
	 * tree table}, as the agent wrote it; {@code null} for every other presentation.
	 */
	public String childrenFunction() {
		return _childrenSource;
	}

	/**
	 * The types of the objects on the levels of a {@link PresentAs#TREE_TABLE tree table}, as the
	 * agent named them; empty when it named none, and for every other presentation.
	 */
	public List<TLClass> types() {
		return _types;
	}

	/**
	 * Computes the children of the given object of a {@link PresentAs#TREE_TABLE tree table}, as they
	 * are now.
	 *
	 * <p>
	 * Evaluated on every call, when the page opens a row, so a row shows the children its object has
	 * now. Only the children the user the tree table was presented for may discover are returned, each
	 * once, in the order the function returned them.
	 * </p>
	 *
	 * @param object
	 *        A row of the tree table.
	 * @return The object's children; empty for every presentation other than a tree table.
	 * @throws IllegalArgumentException
	 *         If the function fails on the object or returns something other than objects; the
	 *         message says what went wrong.
	 */
	public List<TLObject> children(TLObject object) {
		if (_childrenFunction == null) {
			return List.of();
		}
		Object result;
		try {
			result = TLScriptExecutor.evaluateTransient(_childrenFunction, object);
		} catch (TLScriptExecutor.StoredDataChange ex) {
			throw new IllegalArgumentException("The children function, on " + nameOf(object) + ": " + ex.getMessage(),
				ex);
		} catch (RuntimeException ex) {
			throw new IllegalArgumentException("The children function failed on " + nameOf(object) + ": "
				+ TLScriptExecutor.messageOf(ex), ex);
		}
		String notObjects = notObjects(result);
		if (notObjects != null) {
			throw new IllegalArgumentException("The children function returned " + notObjects + " for "
				+ nameOf(object) + ". Return the child objects.");
		}
		return List.copyOf(new LinkedHashSet<>(_readFilter.discoverable(asObjects(result))));
	}

	/**
	 * How a message to the model names a row: by its id, or a transient object, which has none, by
	 * its type.
	 */
	private static String nameOf(TLObject object) {
		String id = ReadFilter.idOf(object);
		return id != null ? id : "a transient object of " + TLModelUtil.qualifiedName(object.tType());
	}

	/**
	 * What a script result is instead of model objects, or {@code null} if it is model objects: one,
	 * a collection of them, or nothing.
	 */
	static String notObjects(Object result) {
		if (result == null || result instanceof TLObject) {
			return null;
		}
		if (result instanceof Collection<?> many) {
			for (Object element : many) {
				if (element != null && !(element instanceof TLObject)) {
					return "a list containing " + kindOf(element);
				}
			}
			return null;
		}
		return kindOf(result);
	}

	private static String kindOf(Object value) {
		if (value instanceof Number) {
			return "a number";
		}
		if (value instanceof CharSequence) {
			return "a text";
		}
		if (value instanceof java.util.Map) {
			return "a dictionary";
		}
		return "a value of type " + value.getClass().getSimpleName();
	}

	/**
	 * The model objects of a script result {@link #notObjects(Object) that is model objects}.
	 */
	static List<TLObject> asObjects(Object result) {
		if (result == null) {
			return List.of();
		}
		if (result instanceof TLObject object) {
			return List.of(object);
		}
		List<TLObject> objects = new ArrayList<>();
		for (Object element : (Collection<?>) result) {
			if (element != null) {
				objects.add((TLObject) element);
			}
		}
		return objects;
	}

	/**
	 * The chart as Chart.js draws it, or {@code null} for a table or a form of objects.
	 *
	 * <p>
	 * For a chart of objects computed from the objects as they are now, with each object as the
	 * {@code metadata} of its point; for data, the data the query computed.
	 * </p>
	 *
	 * @throws IllegalArgumentException
	 *         If a function of a chart of objects fails; see {@link #points()}.
	 */
	public ChartData chartData() {
		if (_data != null) {
			return _data;
		}
		if (_chart == null) {
			return null;
		}
		List<Point> points = points();
		List<String> labels = new ArrayList<>(points.size());
		List<Number> values = new ArrayList<>(points.size());
		List<TLObject> objects = new ArrayList<>(points.size());
		for (Point point : points) {
			labels.add(point.label());
			values.add(point.value());
			objects.add(point.object());
		}
		return ChartData.ofPoints(_chart.kind(), _title, labels, values, objects);
	}

	/**
	 * Computes the chart's points from the objects as they are now.
	 *
	 * <p>
	 * Evaluated on every call rather than once, so that a page showing the chart again - after the
	 * user went back to it, or after an object changed - shows the values of now.
	 * </p>
	 *
	 * @return One point per object, in the objects' order; empty for a table or a form.
	 * @throws IllegalArgumentException
	 *         If a function fails on an object, or a value is not a number; the message names the
	 *         object's position and what went wrong.
	 */
	public List<Point> points() {
		if (_chart == null) {
			return List.of();
		}
		List<Point> result = new ArrayList<>(_objects.size());
		for (int n = 0; n < _objects.size(); n++) {
			TLObject object = _objects.get(n);
			Object label = apply("label", _labelFunction, object, n);
			Object value = apply("value", _valueFunction, object, n);
			if (value != null && !(value instanceof Number)) {
				throw new IllegalArgumentException("The chart's value function returned '" + value + "' for object "
					+ (n + 1) + ", which is not a number.");
			}
			// A label function may return an object - a status, a customer: it is named by its
			// display label, not by its technical name.
			result.add(new Point(object, ChartData.text(label),
				value == null ? Integer.valueOf(0) : (Number) value));
		}
		return result;
	}

	private static Object apply(String name, QueryExecutor function, TLObject object, int index) {
		try {
			return TLScriptExecutor.evaluate(function, object);
		} catch (RuntimeException ex) {
			throw new IllegalArgumentException("The chart's " + name + " function failed on object " + (index + 1)
				+ ": " + TLScriptExecutor.messageOf(ex), ex);
		}
	}

	@Override
	public String toString() {
		if (_data != null) {
			return _as.name().toLowerCase() + " of data (" + _data.labels().size() + " label(s))";
		}
		return _as.name().toLowerCase() + " of " + _objects.size() + " object(s)";
	}
}
