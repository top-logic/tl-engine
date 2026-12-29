/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.func.Function1;
import com.top_logic.element.config.AttributeConfig;
import com.top_logic.layout.form.model.FieldMode;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.annotate.TLSupportsMultiple;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Configuration display of a {@link TLProperty}.
 */
@DisplayOrder({
	TLPropertyModel.CONFIGURATION_INTERFACE_NAME,
	TLPropertyModel.NAME,
	TLPropertyModel.FULL_QUALIFIED_NAME,
	TLPropertyModel.OVERRIDE,
	TLPropertyModel.TYPE_SPEC,

	TLPropertyModel.MANDATORY,
	TLPropertyModel.MULTIPLE_PROPERTY,
	TLPropertyModel.ORDERED_PROPERTY,
	TLPropertyModel.BAG_PROPERTY,
	TLPropertyModel.ABSTRACT_PROPERTY,

	TLPropertyModel.LABEL,
	TLPropertyModel.DESCRIPTION,

	TLPropertyModel.ANNOTATIONS,
})
@Label("Property model")
public interface TLPropertyModel extends TLStructuredTypePartModel, AttributeConfig {
	// Pure sum interface.

	@Override
	@DynamicMode(fun = MultipleMode.class, args = { @Ref(TYPE_SPEC) })
	boolean isMultiple();

	/**
	 * Function computing, whether the <code>multiple</code> setting is possible.
	 */
	class MultipleMode extends Function1<FieldMode, String> {

		@Override
		public FieldMode apply(String typeRef) {
			if (StringServices.isEmpty(typeRef)) {
				return FieldMode.DISABLED;
			}

			try {
				TLObject typeObj = TLModelUtil.resolveQualifiedName(typeRef);
				if (!(typeObj instanceof TLPrimitive)) {
					return FieldMode.DISABLED;
				}

				TLPrimitive type = (TLPrimitive) typeObj;
				TLSupportsMultiple annotation = type.getAnnotation(TLSupportsMultiple.class);
				if (annotation == null || !annotation.getValue()) {
					return FieldMode.DISABLED;
				}

				return FieldMode.ACTIVE;
			} catch (TopLogicException ex) {
				return FieldMode.DISABLED;
			}
		}

	}
}
