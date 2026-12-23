/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.util;

import java.util.List;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.util.Utils;
import com.top_logic.layout.basic.SimpleConstantControl;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.SelectFieldUtils;
import com.top_logic.layout.table.CellObject;

/**
 * {@link Mapping} mapping view related objects to their business objects.
 * 
 * <p>
 * The business object of a {@link FormField} is the value it displays: its
 * {@link FormField#getValue() value}, or its {@link FormField#getPlaceholder() placeholder} (e.g.
 * the value an attribute inherits) while the field is empty. A table using this mapping as sort key
 * sorts and filters by the displayed value.
 * </p>
 *
 * @see FormFieldValueMapping
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class BusinessModelMapping implements Mapping<Object, Object> {

	/**
	 * Singleton {@link BusinessModelMapping} instance.
	 */
	public static final BusinessModelMapping INSTANCE = new BusinessModelMapping();

	/**
	 * Creates a {@link BusinessModelMapping}.
	 */
	protected BusinessModelMapping() {
		// Singleton constructor.
	}
	
	@Override
	public Object map(Object input) {
		if (input instanceof SelectField) {
			SelectField select = (SelectField) input;
			if (select.isMultiple()) {
				List<?> selection = SelectFieldUtils.getSelectionListSorted(select);
				return selection.isEmpty() ? SelectFieldUtils.getPlaceholderListSorted(select) : selection;
			} else {
				Object selection = select.getSingleSelection();
				return selection == null
					? CollectionUtil.getFirst(SelectFieldUtils.getPlaceholderListSorted(select))
					: selection;
			}
		}
		else if (input instanceof FormField) {
			FormField field = (FormField) input;
			Object value = field.getValue();
			return Utils.isEmpty(value) && field.getPlaceholder() != null ? field.getPlaceholder() : value;
        }
        else if (input instanceof FormMember) {
			return ((FormMember) input).get(FormMember.BUSINESS_MODEL_PROPERTY);
        }
        else if (input instanceof CellObject) {
        	return ((CellObject) input).getValue();
        }
        else if (input instanceof SimpleConstantControl<?>) {
            return ((SimpleConstantControl<?>) input).getModel();
        }
        else {
            return input;
        }
	}

}
