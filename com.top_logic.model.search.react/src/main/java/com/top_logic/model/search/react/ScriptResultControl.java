/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.ui.TLIDColumn;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.DelegatingColumn;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.util.TLCollator;

/**
 * Renders a script evaluation result as a table whose columns are derived from the result and
 * rebuilt on every evaluation.
 *
 * <p>
 * The result is split into elements (one per element of a collection/array, a single element for a
 * scalar, none for {@code null}). The columns depend on the element values:
 * </p>
 * <ul>
 * <li>When <em>all</em> elements are {@link TLObject model objects}, the table reuses the platform
 * column auto-configuration ({@link ColumnProviderService}): one column per attribute - the union
 * of the non-hidden attributes across all object types present - with type-appropriate sorting,
 * filtering and cell rendering. The objects are the rows directly.</li>
 * <li>Otherwise (a primitive value is present, or no object attributes exist) a
 * {@link #RESULT_COLUMN result} column shows each element's label, followed by columns for any object
 * attributes, which are the same columns as for a result consisting of objects.</li>
 * </ul>
 *
 * <p>
 * An element without the attribute of a column - a primitive value, or an object of a type not
 * having it - has an empty cell there.
 * </p>
 *
 * <p>
 * Where the objects are of more than one type, either table starts with the label of each element
 * and the {@link TLObject#T_TYPE_ATTR type} of the object, followed by the attributes: the
 * attributes alone do not tell which object a row stands for.
 * </p>
 *
 * <p>
 * The columns identifying an element - the {@link #RESULT_COLUMN result} column and the one showing
 * the name of an object - start out at least {@link #MAIN_COLUMN_WIDTH} pixels wide, since they
 * display names or arbitrary values.
 * </p>
 *
 * <p>
 * A {@link DefaultTableView}'s columns are fixed at construction, so a changed result rebuilds the
 * whole {@link TableViewControl} and swaps it in. This control is the wrapper that performs the
 * swap: a {@link ReactPanelControl} that follows its content - the table fills the height its
 * container offers, bounds its own scroll viewport and keeps its header pinned; in the scrolling
 * column of stacked panes, it shows all its rows - and replaces its single child - the result table - on each evaluation.
 * </p>
 *
 * @implNote The replaced table is disposed synchronously: its cell controls do not listen to the
 *           result channel that triggers the rebuild, so there is no re-entrant teardown.
 */
public class ScriptResultControl extends ReactPanelControl {

	/**
	 * Column id of the column showing the label of each element, for a result holding primitive
	 * values or objects of several types. It is no valid attribute name, since columns showing
	 * attributes are identified by the name of the attribute.
	 */
	public static final String RESULT_COLUMN = "#result";

	/** The minimum default width in pixels of a column that identifies an element of the result. */
	public static final int MAIN_COLUMN_WIDTH = 250;

	/**
	 * One result row of the generic (mixed/primitive) table, wrapping a result element with its
	 * position so duplicate values keep distinct row keys.
	 *
	 * @param index
	 *        The zero-based position of the element in the result, used as the row key.
	 * @param value
	 *        The result element, may be {@code null}.
	 */
	public record ScriptResultRow(int index, Object value) {
		// Marker record; components documented above.
	}

	private final ViewContext _context;

	private ReactControl _currentTable;

	/**
	 * Creates a new {@link ScriptResultControl}.
	 *
	 * @param context
	 *        The view context used to build the result table.
	 * @param dataChannel
	 *        Channel holding the raw evaluation result; a written result rebuilds the table. May be
	 *        {@code null} for a static empty table.
	 */
	public ScriptResultControl(ViewContext context, ViewChannel dataChannel) {
		super(context, null, null, null, null, false, false, false);
		_context = context;

		_currentTable = buildTable(dataChannel == null ? null : dataChannel.get());
		setChild(_currentTable);

		if (dataChannel != null) {
			ChannelListener listener = (sender, oldValue, newValue) -> rebuild(newValue);
			Registration registration = dataChannel.addListener(listener);
			addCleanupAction(registration::dispose);
		}
	}

	private void rebuild(Object value) {
		ReactControl old = _currentTable;
		ReactControl built = buildTable(value);
		_currentTable = built;

		setChild(built);

		if (old != null && old != built) {
			old.cleanupTree();
		}
	}

	/**
	 * Builds the table for the given result: the objects themselves are the rows of a result
	 * consisting of objects, every other result has {@link ScriptResultRow}s. The attributes have the
	 * same columns in both of them.
	 */
	private ReactControl buildTable(Object value) {
		List<Object> elements = elements(value);
		Set<TLStructuredType> types = objectTypes(elements);
		Map<String, TLStructuredTypePart> parts = attributeUnion(types);

		boolean objectsOnly = !parts.isEmpty() && elements.stream().allMatch(ScriptResultControl::isModelObject);
		if (objectsOnly) {
			return table(elements, Function.identity(), Function.identity(), types, parts.values(), types.size() > 1);
		}
		List<Object> rows = new ArrayList<>(elements.size());
		for (int i = 0; i < elements.size(); i++) {
			rows.add(new ScriptResultRow(i, elements.get(i)));
		}
		return table(rows, row -> Integer.valueOf(((ScriptResultRow) row).index()),
			row -> ((ScriptResultRow) row).value(), types, parts.values(), true);
	}

	/**
	 * Builds the table displaying the given rows.
	 *
	 * @param rows
	 *        The rows, one for each element of the result.
	 * @param key
	 *        Identifies a row.
	 * @param element
	 *        The element of the result a row stands for.
	 * @param types
	 *        The types of the objects of the result.
	 * @param parts
	 *        The attributes to display.
	 * @param withLabel
	 *        Whether the {@link #RESULT_COLUMN} shows the label of each element.
	 */
	private ReactControl table(List<Object> rows, Function<Object, Object> key, Function<Object, Object> element,
			Set<TLStructuredType> types, Collection<TLStructuredTypePart> parts, boolean withLabel) {
		List<Column<Object, ?>> columns = new ArrayList<>(parts.size() + 1);
		if (withLabel) {
			columns.add(resultColumn(row -> ColumnProviderService.label(element.apply(row))));
		}
		for (TLStructuredTypePart part : parts) {
			columns.add(widenMainColumn(types, attributeColumn(types, part, element)));
		}
		ListRowSource<Object> source = new ListRowSource<>(rows, columns, key);
		return new TableViewControl<>(_context, DefaultTableView.create(columns, source), false);
	}

	/**
	 * The types of the objects among the given elements.
	 */
	private static Set<TLStructuredType> objectTypes(List<Object> elements) {
		Set<TLStructuredType> types = new LinkedHashSet<>();
		for (Object element : elements) {
			if (isModelObject(element)) {
				types.add(((TLObject) element).tType());
			}
		}
		return types;
	}

	/**
	 * The union of the non-hidden attributes across the types of all object elements, in
	 * first-seen order and deduplicated by attribute name. Where the objects are of several types, the
	 * {@link TLObject#T_TYPE_ATTR attribute holding the type} comes first.
	 */
	private static Map<String, TLStructuredTypePart> attributeUnion(Set<TLStructuredType> types) {
		Map<String, TLStructuredTypePart> parts = new LinkedHashMap<>();
		TLStructuredTypePart typePart = types.size() > 1 ? ColumnDeclarations.typePart(types) : null;
		if (typePart != null) {
			parts.put(typePart.getName(), typePart);
		}
		for (TLStructuredType type : types) {
			for (TLStructuredTypePart part : type.getAllParts()) {
				if (!DisplayAnnotations.isHidden(part)) {
					parts.putIfAbsent(part.getName(), part);
				}
			}
		}
		return parts;
	}

	/**
	 * The result value flattened into elements: the members of a {@link Collection} or array, the
	 * single value for any other non-{@code null} value, and none for {@code null}.
	 */
	private static List<Object> elements(Object value) {
		List<Object> elements = new ArrayList<>();
		if (value == null) {
			return elements;
		}
		if (value instanceof Collection<?> collection) {
			elements.addAll(collection);
		} else if (value instanceof Object[] array) {
			elements.addAll(Arrays.asList(array));
		} else {
			elements.add(value);
		}
		return elements;
	}

	private static boolean isModelObject(Object value) {
		return value instanceof TLObject object && object.tType() != null;
	}

	/**
	 * The given attribute column, at least {@link #MAIN_COLUMN_WIDTH} pixels wide where it
	 * {@link #mainAttribute(TLStructuredType) identifies} the objects of one of the given types.
	 */
	private static <R, V> Column<R, V> widenMainColumn(Set<TLStructuredType> types, Column<R, V> column) {
		if (column.defaultWidth() >= MAIN_COLUMN_WIDTH
			|| types.stream().noneMatch(type -> column.name().equals(mainAttribute(type)))) {
			return column;
		}
		return DelegatingColumn.withDefaultWidth(column, MAIN_COLUMN_WIDTH);
	}

	/**
	 * The name of the attribute identifying an object of the given type: the one the type
	 * {@link DisplayAnnotations#getIDColumn(com.top_logic.model.TLType) declares}, by default its
	 * {@link TLNamed#NAME_ATTRIBUTE name}.
	 */
	private static String mainAttribute(TLStructuredType type) {
		TLIDColumn annotation = DisplayAnnotations.getIDColumn(type);
		return annotation == null ? TLNamed.NAME_ATTRIBUTE : annotation.getValue();
	}

	/**
	 * The sortable, text-filterable column showing the label of the element a row stands for.
	 *
	 * @param label
	 *        Computes the label from the row.
	 */
	private static <R> Column<R, String> resultColumn(Function<? super R, String> label) {
		return DefaultColumn.<R, String> builder(RESULT_COLUMN, label)
			.label(I18NConstants.SCRIPT_RESULT_COLUMN)
			.width(MAIN_COLUMN_WIDTH)
			.renderer(CellContent::text)
			.sort(TLCollator::newCachingInstance)
			.filter(new TextColumnFilter<>(text -> text))
			.build();
	}

	/**
	 * The column showing the given attribute of the elements, with the display, the width, the sort
	 * order and the filters the {@link ColumnProviderService} derives from its type. A row whose
	 * element does not {@link AttributeColumn#holdsAttribute(Object, String) hold} the attribute - a
	 * primitive value, or an object of a type without it - has an empty cell.
	 *
	 * @param types
	 *        The types of the objects of the result.
	 * @param element
	 *        The element of the result a row stands for.
	 */
	private static Column<Object, ?> attributeColumn(Set<TLStructuredType> types, TLStructuredTypePart part,
			Function<Object, Object> element) {
		String name = part.getName();
		Column<Object, ?> column = ColumnProviderService.getInstance().createColumn(name,
			ColumnDeclarations.attributeLabel(types, name), ColumnType.of(part).reachedOver(element),
			row -> ColumnProviderService.attributeValue(element.apply(row), name));
		return DelegatingColumn.withCellExistence(column, row -> {
			Object value = element.apply(row);
			return isModelObject(value) && AttributeColumn.holdsAttribute(value, name);
		});
	}

	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		_currentTable = null;
	}
}
