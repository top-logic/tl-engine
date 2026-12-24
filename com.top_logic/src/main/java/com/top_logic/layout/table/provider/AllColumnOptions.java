/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.func.Function3;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.util.AllTypesAttributes;
import com.top_logic.model.util.TLModelPartRef;

/**
 * Option provider returning all valid columns for the given {@link TLModelPart}s.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public class AllColumnOptions extends
		Function3<Collection<ColumnOption>, Collection<TLModelPartRef>, Collection<? extends ConfigurationItem>, Object> {

	/**
	 * Singleton {@link AllColumnOptions} instance.
	 */
	public static AllColumnOptions INSTANCE = new AllColumnOptions();

	@Override
	public Collection<ColumnOption> apply(Collection<TLModelPartRef> typeRefs,
			Collection<? extends ConfigurationItem> providers, Object touchOnly) {
		Collection<? extends TLStructuredTypePart> parts = AllTypesAttributes.INSTANCE.apply(typeRefs);

		return createColumnOptions(parts, providers);
	}

	/**
	 * All columns excluding those defined by table configuration plug-ins.
	 */
	public Collection<ColumnOption> apply(Collection<TLModelPartRef> typeRefs) {
		return apply(typeRefs, Collections.emptyList(), null);
	}

	/**
	 * Creates {@link ColumnOption}s for the given type parts.
	 */
	public static Collection<ColumnOption> createColumnOptions(Collection<? extends TLStructuredTypePart> parts) {
		return createColumnOptions(parts, Collections.emptyList());
	}

	/**
	 * Creates {@link ColumnOption}s for the given type parts and table configuration plug-ins.
	 * 
	 * @param providers
	 *        Configurations of table plug-ins. Those defining a column are
	 *        {@link ColumnProviderConfig}s, all others are ignored.
	 */
	public static Collection<ColumnOption> createColumnOptions(Collection<? extends TLStructuredTypePart> parts,
			Collection<? extends ConfigurationItem> providers) {
		Map<String, ColumnOption> columnOptions = new HashMap<>();
		for (TLStructuredTypePart part : parts) {
			columnOptions.putIfAbsent(part.getName(), new TypePartColumn(part));
		}
		for (ConfigurationItem provider : providers) {
			if (provider instanceof ColumnProviderConfig column) {
				columnOptions.putIfAbsent(column.getColumnId(),
					new PseudoColumn(column.getColumnLabel(), column.getColumnId()));
			}
		}
		return columnOptions.values();
	}

}
