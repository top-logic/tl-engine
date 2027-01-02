/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.layout.view.table.ComputedContentColumn;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLNamed;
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
 * attributes with their type-derived display. These columns are sortable and text-filterable.</li>
 * </ul>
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

	private ReactControl buildTable(Object value) {
		List<Object> elements = elements(value);
		if (!elements.isEmpty() && elements.stream().allMatch(ScriptResultControl::isModelObject)) {
			ReactControl objectTable = buildObjectTable(elements);
			if (objectTable != null) {
				return objectTable;
			}
		}
		return buildGenericTable(elements);
	}

	/**
	 * Builds a table for an all-object result, reusing {@link ColumnProviderService} for type-aware
	 * sortable/filterable columns (the union of non-hidden attributes across all types present).
	 * Objects of several types are introduced by their label and type, see
	 * {@link #hasSeveralTypes(List)}. Returns {@code null} when no columns could be derived, so the
	 * caller falls back to the generic table.
	 */
	private ReactControl buildObjectTable(List<Object> elements) {
		Map<String, TLStructuredTypePart> parts = attributeUnion(elements);
		if (parts.isEmpty()) {
			return null;
		}
		ColumnProviderService columnService = ColumnProviderService.getInstance();
		List<Column<Object, ?>> columns = new ArrayList<>(parts.size() + 1);
		if (hasSeveralTypes(elements)) {
			columns.add(resultColumn(ColumnProviderService::label));
		}
		Set<TLStructuredType> types = objectTypes(elements);
		for (TLStructuredTypePart part : parts.values()) {
			String name = part.getName();
			columns.add(widenMainColumn(types,
				columnService.createColumn(name, ColumnDeclarations.attributeLabel(types, name),
					ColumnType.of(part), row -> ColumnProviderService.attributeValue(row, name))));
		}
		ListRowSource<Object> source = new ListRowSource<>(elements, columns);
		DefaultTableView<Object> view = DefaultTableView.create(columns, source);
		return new TableViewControl<>(_context, view, false);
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
	 * Whether the objects among the given elements are of more than one type, so that the table
	 * shows the label and the type of each of them in front of their attributes.
	 */
	private static boolean hasSeveralTypes(List<Object> elements) {
		return objectTypes(elements).size() > 1;
	}

	/**
	 * Builds the fallback table for a result containing primitive values: a label {@code result}
	 * column followed by columns for any object attributes with their type-derived display, all
	 * sortable and text-filterable by display label.
	 */
	private ReactControl buildGenericTable(List<Object> elements) {
		List<ScriptResultRow> rows = new ArrayList<>(elements.size());
		for (int i = 0; i < elements.size(); i++) {
			rows.add(new ScriptResultRow(i, elements.get(i)));
		}

		List<Column<ScriptResultRow, ?>> columns = new ArrayList<>();
		columns.add(resultColumn(row -> ColumnProviderService.label(row.value())));
		Set<TLStructuredType> types = objectTypes(elements);
		for (TLStructuredTypePart part : attributeUnion(elements).values()) {
			columns.add(widenMainColumn(types,
				attributeColumn(part, ColumnDeclarations.attributeLabel(types, part.getName()))));
		}

		ListRowSource<ScriptResultRow> source =
			new ListRowSource<>(rows, columns, row -> Integer.valueOf(row.index()));
		DefaultTableView<ScriptResultRow> view = DefaultTableView.create(columns, source);
		return new TableViewControl<>(_context, view, false);
	}

	/**
	 * The union of the non-hidden attributes across the types of all object elements, in
	 * first-seen order and deduplicated by attribute name. Where the objects are of
	 * {@link #hasSeveralTypes(List) several types}, the {@link TLObject#T_TYPE_ATTR attribute holding
	 * the type} comes first.
	 */
	private static Map<String, TLStructuredTypePart> attributeUnion(List<Object> elements) {
		Map<String, TLStructuredTypePart> parts = new LinkedHashMap<>();
		Set<TLStructuredType> types = objectTypes(elements);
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
	 * A column showing an object attribute with its type-derived display for the element owning
	 * it (see {@link ColumnProviderService#displayContent(ColumnType, Object, Object)}), sorted and
	 * text-filtered by the value's display label. The value is empty for elements that are not
	 * {@link TLObject}s or whose type lacks the attribute. An attribute the user may not read on an
	 * element is shown by the placeholder of {@link ColumnProviderService#UNREADABLE} and sorted
	 * after every value. An attribute showing {@link ColumnProviderService#isComputedContent(ColumnType)
	 * content computed per element} is neither sorted, filtered, searched nor grouped by.
	 */
	private static Column<ScriptResultRow, Object> attributeColumn(TLStructuredTypePart part, ResKey label) {
		String name = part.getName();
		ColumnType type = ColumnType.of(part);
		DefaultColumn.Builder<ScriptResultRow, Object> builder = DefaultColumn
			.<ScriptResultRow, Object> builder(name, row -> ColumnProviderService.attributeValue(row.value(), name))
			.label(label)
			.renderer(value -> ColumnProviderService.displayContent(type, value))
			.rowRenderer((row, value) -> ColumnProviderService.displayContent(type, owner(row), value));
		if (ColumnProviderService.getInstance().isComputedContent(type)) {
			// The content exists only once computed for a row: nothing to filter, sort or search by.
			return new ComputedContentColumn<>(builder.build());
		}
		return builder
			.sort(ColumnProviderService.cellSort(
				() -> Comparator.comparing(ColumnProviderService::label, TLCollator.newCachingInstance())))
			.filter(new TextColumnFilter<>(ColumnProviderService::label))
			.build();
	}

	/**
	 * The object owning the attribute values of the given row: the element of the result, where it
	 * is an object.
	 */
	private static Object owner(ScriptResultRow row) {
		return isModelObject(row.value()) ? row.value() : null;
	}

	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		_currentTable = null;
	}
}
