/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.TLID;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.element.model.migration.model.refactor.LinkToColumnMove.Link;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;

/**
 * The columns that store a {@link Link} in the table of one of its objects.
 */
public final class LinkColumns implements ValuesToColumnsMove.Target {

	private final List<DBAttribute> _columns = new ArrayList<>();

	private final List<Function<Link, Object>> _values = new ArrayList<>();

	private LinkColumns(MOReference reference) {
		addReference(reference);
	}

	/**
	 * The columns with the target of a single reference.
	 *
	 * @param table
	 *        The table of the source object.
	 * @param reference
	 *        The name of the attribute with the target.
	 */
	public static LinkColumns ofTarget(MOStructure table, String reference) {
		return new LinkColumns((MOReference) table.getAttribute(reference));
	}

	/**
	 * The columns with the container of a part.
	 *
	 * @param table
	 *        The table of the part.
	 * @param container
	 *        The name of the attribute with the {@link TLObject#tContainer() container}.
	 * @param reference
	 *        The name of the attribute with the composition, or <code>null</code>.
	 * @param order
	 *        The name of the attribute with the position in the container, or <code>null</code>.
	 */
	public static LinkColumns ofContainer(MOStructure table, String container, String reference, String order) {
		return ofContainer(table, container, reference, Link::definition, order, Link::order);
	}

	/**
	 * The columns with the container of a part, for links that may belong to another reference than
	 * the composition.
	 *
	 * <p>
	 * A link without a position gets the position <code>0</code>.
	 * </p>
	 *
	 * @param table
	 *        The table of the part.
	 * @param container
	 *        The name of the attribute with the {@link TLObject#tContainer() container}.
	 * @param reference
	 *        The name of the attribute with the composition, or <code>null</code>.
	 * @param composition
	 *        The identifier of the {@link TLReference#getDefinition() definition} of the composition.
	 * @param order
	 *        The name of the attribute with the position in the container, or <code>null</code>.
	 */
	public static LinkColumns ofContainer(MOStructure table, String container, String reference, TLID composition,
			String order) {
		return ofContainer(table, container, reference, link -> composition, order,
			link -> link.order() == null ? Integer.valueOf(0) : link.order());
	}

	private static LinkColumns ofContainer(MOStructure table, String container, String reference,
			Function<Link, Object> composition, String order, Function<Link, Object> position) {
		LinkColumns result = ofTarget(table, container);
		if (reference != null) {
			result.add(((MOReference) table.getAttribute(reference)).getColumn(ReferencePart.name), composition);
		}
		if (order != null) {
			MOAttribute attribute = table.getAttribute(order);
			result.add(attribute.getDbMapping()[0], position);
		}
		return result;
	}

	private void addReference(MOReference reference) {
		add(reference.getColumn(ReferencePart.type), Link::type);
		add(reference.getColumn(ReferencePart.name), Link::id);
		add(reference.getColumn(ReferencePart.revision), Link::revision);
		add(reference.getColumn(ReferencePart.branch), Link::branch);
	}

	private void add(DBAttribute column, Function<Link, Object> value) {
		if (column != null) {
			_columns.add(column);
			_values.add(value);
		}
	}

	@Override
	public DBAttribute[] getColumns() {
		return _columns.toArray(DBAttribute[]::new);
	}

	@Override
	public Object[] getColumnValues(Object value) throws SQLException {
		return _values.stream().map(column -> column.apply((Link) value)).toArray();
	}

}
