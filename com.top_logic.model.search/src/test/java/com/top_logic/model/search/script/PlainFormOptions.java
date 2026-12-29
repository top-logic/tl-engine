/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.script;

import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.config.customization.NoCustomizations;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.form.values.edit.initializer.InitializerIndex;

/**
 * {@link DeclarativeFormOptions} of a property edited in a form without customizations.
 */
public class PlainFormOptions extends InitializerIndex implements DeclarativeFormOptions {

	private final PropertyDescriptor _property;

	/**
	 * Creates {@link PlainFormOptions} for the given property.
	 */
	public PlainFormOptions(PropertyDescriptor property) {
		_property = property;
	}

	@Override
	public PropertyDescriptor getProperty() {
		return _property;
	}

	@Override
	public AnnotationCustomizations getCustomizations() {
		return NoCustomizations.INSTANCE;
	}

}
