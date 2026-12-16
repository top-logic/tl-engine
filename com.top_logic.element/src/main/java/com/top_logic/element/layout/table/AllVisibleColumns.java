/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.table;

import java.util.Collection;
import java.util.Collections;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.func.Function0;
import com.top_logic.element.config.annotation.TLVisibleColumns;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.table.provider.AllColumnOptions;
import com.top_logic.layout.table.provider.ColumnOption;
import com.top_logic.model.config.TypeRef;
import com.top_logic.model.util.TLModelPartRef;

/**
 * Provides the column options for a type given by its form model.
 * 
 * @see TLVisibleColumns
 * 
 * @author <a href="mailto:sfo@top-logic.com">sfo</a>
 */
public class AllVisibleColumns extends Function0<Collection<ColumnOption>> {

	TLModelPartRef _ref;

	/**
	 * Creates a {@link AllVisibleColumns}.
	 *
	 * <p>
	 * The type is read from the form model, where it is a {@link TypeRef} naming one. A form model
	 * that is not - a configuration displayed apart from the type it belongs to - names no type,
	 * and no options are offered.
	 * </p>
	 */
	@CalledByReflection
	public AllVisibleColumns(DeclarativeFormOptions options) {
		ConfigurationItem formModel = options.get(DeclarativeFormBuilder.FORM_MODEL);
		String typeSpec = formModel instanceof TypeRef typeRef ? typeRef.getTypeSpec() : null;

		_ref = StringServices.isEmpty(typeSpec) ? null : TLModelPartRef.ref(typeSpec);
	}

	@Override
	public Collection<ColumnOption> apply() {
		if (_ref == null) {
			return Collections.emptyList();
		}
		return AllColumnOptions.INSTANCE.apply(Collections.singleton(_ref));
	}

}
