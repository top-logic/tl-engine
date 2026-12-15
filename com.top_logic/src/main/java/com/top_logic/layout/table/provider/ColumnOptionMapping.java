/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.form.values.edit.OptionMapping;

/**
 * {@link OptionMapping} for {@link ColumnOption options} providing the technical name.
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public class ColumnOptionMapping implements OptionMapping {

	@Override
	public Object toSelection(Object option) {
		if (option instanceof ColumnOption) {
			return ((ColumnOption) option).getTechnicalName();
		}

		return null;
	}

	/**
	 * The option offered for the given technical name.
	 *
	 * <p>
	 * Where no options are offered at all - the columns cannot be computed, since the configuration
	 * is displayed apart from the type it belongs to - a stored name is given an option of its own,
	 * labelled with the name, so that the stored value is displayed and stored again unchanged.
	 * Where options are offered, a name none of them stands for has no option.
	 * </p>
	 */
	@Override
	public Object asOption(Iterable<?> allOptions, Object selection) {
		if (!allOptions.iterator().hasNext() && selection instanceof String technicalName) {
			return new PseudoColumn(ResKey.text(technicalName), technicalName);
		}
		return OptionMapping.super.asOption(allOptions, selection);
	}

}
