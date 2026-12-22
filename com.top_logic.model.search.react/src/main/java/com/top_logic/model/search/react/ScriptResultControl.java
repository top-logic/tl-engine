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
import com.top_logic.layout.provider.MetaLabelProvider;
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
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.table.CellContent;
import com.top_logic.table.Column;
import com.top_logic.table.RowSource;
import com.top_logic.table.SortSpec;
import com.top_logic.table.filter.TextColumnFilter;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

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
 * <li>Otherwise (a primitive value is present, or no object attributes exist) a {@code result}
 * column shows each element's label, followed by columns for any object attributes with their
 * type-derived display. These columns are sortable and text-filterable.</li>
 * </ul>
 *
 * <p>
 * Where the objects are of more than one type, either table offers the
 * {@link TLObject#T_TYPE_ATTR type} of the object in its column selection, hidden until the user
 * selects it.
 * </p>
 *
 * <p>
 * A {@link DefaultTableView}'s columns are fixed at construction, so a changed result rebuilds the
 * whole {@link TableViewControl} and swaps it in. This control is the wrapper that performs the
 * swap: a {@link ReactPanelControl} that {@link #setFill(Boolean) fills} its container (as the
 * panel of {@code <full-page>} does, so the table bounds its own scroll viewport and keeps its
 * header pinned) and replaces its single child - the result table - on each evaluation.
 * </p>
 *
 * @implNote The replaced table is disposed synchronously: its cell controls do not listen to the
 *           result channel that triggers the rebuild, so there is no re-entrant teardown.
 */
public class ScriptResultControl extends ReactPanelControl {

	/** Column id of the label column shown for primitive (non-object) results. */
	private static final String RESULT_COLUMN = "result";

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
		setFill(Boolean.TRUE);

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
	 * Returns {@code null} when no columns could be derived, so the caller falls back to the generic
	 * table.
	 */
	private ReactControl buildObjectTable(List<Object> elements) {
		Map<String, TLStructuredTypePart> parts = attributeUnion(elements);
		if (parts.isEmpty()) {
			return null;
		}
		ColumnProviderService columnService = ColumnProviderService.getInstance();
		List<Column<Object, ?>> columns = new ArrayList<>(parts.size());
		for (TLStructuredTypePart part : parts.values()) {
			columns.add(objectColumn(columnService, part));
		}
		TLStructuredTypePart typePart = offeredTypePart(elements, parts);
		if (typePart != null) {
			columns.add(objectColumn(columnService, typePart));
		}
		ListRowSource<Object> source = new ListRowSource<>(elements, columns);
		return new TableViewControl<>(_context, createView(columns, source, typePart), false);
	}

	private static Column<Object, ?> objectColumn(ColumnProviderService columnService, TLStructuredTypePart part) {
		String name = part.getName();
		return columnService.createColumn(name, TLModelNamingConvention.getTypePartLabelKey(part),
			ColumnType.of(part), row -> ColumnProviderService.attributeValue(row, name));
	}

	/**
	 * The view displaying the given columns, the one of the given attribute only once the user
	 * selects it.
	 *
	 * @param offered
	 *        The attribute whose column starts out hidden, {@code null} for none.
	 */
	private static <R> DefaultTableView<R> createView(List<Column<R, ?>> columns, RowSource<R> source,
			TLStructuredTypePart offered) {
		return DefaultTableView.create(columns, source, null, null, SortSpec.NONE,
			offered == null ? Set.of() : Set.of(offered.getName()));
	}

	/**
	 * The attribute holding the type of the objects, if a column for it is to be offered: the objects
	 * among the given elements are of more than one type and none of the displayed attributes is that
	 * attribute already. Otherwise {@code null}.
	 */
	private static TLStructuredTypePart offeredTypePart(List<Object> elements,
			Map<String, TLStructuredTypePart> displayed) {
		if (displayed.containsKey(TLObject.T_TYPE_ATTR)) {
			return null;
		}
		Set<TLStructuredType> types = new LinkedHashSet<>();
		for (Object element : elements) {
			if (isModelObject(element)) {
				types.add(((TLObject) element).tType());
			}
		}
		return types.size() > 1 ? ColumnDeclarations.typePart(types) : null;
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
		columns.add(textColumn(RESULT_COLUMN, I18NConstants.SCRIPT_RESULT_COLUMN, row -> label(row.value())));
		Map<String, TLStructuredTypePart> parts = attributeUnion(elements);
		for (TLStructuredTypePart part : parts.values()) {
			columns.add(attributeColumn(part));
		}
		TLStructuredTypePart typePart = offeredTypePart(elements, parts);
		if (typePart != null) {
			columns.add(attributeColumn(typePart));
		}

		ListRowSource<ScriptResultRow> source =
			new ListRowSource<>(rows, columns, row -> Integer.valueOf(row.index()));
		return new TableViewControl<>(_context, createView(columns, source, typePart), false);
	}

	/**
	 * The union of the non-hidden attributes across the types of all object elements, in
	 * first-seen order and deduplicated by attribute name.
	 */
	private static Map<String, TLStructuredTypePart> attributeUnion(List<Object> elements) {
		Map<String, TLStructuredTypePart> parts = new LinkedHashMap<>();
		for (Object element : elements) {
			if (isModelObject(element)) {
				for (TLStructuredTypePart part : ((TLObject) element).tType().getAllParts()) {
					if (!DisplayAnnotations.isHidden(part)) {
						parts.putIfAbsent(part.getName(), part);
					}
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

	/** A sortable, text-filterable column rendering a {@link String} value of a row. */
	private static Column<ScriptResultRow, String> textColumn(String id, ResKey label,
			Function<? super ScriptResultRow, String> value) {
		return DefaultColumn.<ScriptResultRow, String> builder(id, value)
			.label(label)
			.renderer(CellContent::text)
			.sort(() -> Comparator.<String> naturalOrder())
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
	private static Column<ScriptResultRow, Object> attributeColumn(TLStructuredTypePart part) {
		String name = part.getName();
		ColumnType type = ColumnType.of(part);
		DefaultColumn.Builder<ScriptResultRow, Object> builder = DefaultColumn
			.<ScriptResultRow, Object> builder(name, row -> ColumnProviderService.attributeValue(row.value(), name))
			.label(TLModelNamingConvention.getTypePartLabelKey(part))
			.renderer(value -> ColumnProviderService.displayContent(type, value))
			.rowRenderer((row, value) -> ColumnProviderService.displayContent(type, owner(row), value));
		if (ColumnProviderService.getInstance().isComputedContent(type)) {
			// The content exists only once computed for a row: nothing to filter, sort or search by.
			return new ComputedContentColumn<>(builder.build());
		}
		return builder
			.sort(ColumnProviderService.cellSort(() -> Comparator.comparing(ColumnProviderService::label)))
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

	/**
	 * The label of the given value, or the empty string for {@code null}.
	 */
	private static String label(Object value) {
		return value == null ? "" : MetaLabelProvider.INSTANCE.getLabel(value);
	}

	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		_currentTable = null;
	}
}
