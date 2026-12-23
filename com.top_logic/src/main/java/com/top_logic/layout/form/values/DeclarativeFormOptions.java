/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values;

import java.util.Collections;
import java.util.List;

import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.form.values.edit.initializer.InitializerProvider;

/**
 * Access interface to various settings for creating an algorithm instance in a declarative form.
 * 
 * <p>
 * Most algorithms annotated to a declarative form property (such as {@link Options#fun()}) can
 * declare a constructor taking a {@link DeclarativeFormOptions} parameter to get access to the
 * context.
 * </p>
 * 
 * <p>
 * Through the {@link TypedAnnotatable} super interface, one can get access to all custom settings
 * implicitly passed to the form creation in the {@link InitializerProvider} (that itself implements
 * {@link TypedAnnotatable}), and to well-known information about the form such as the
 * {@link #FORM_MODEL}.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface DeclarativeFormOptions extends TypedAnnotatable {

	/**
	 * Property that allows access to the edited form model as a whole.
	 */
	Property<ConfigurationItem> FORM_MODEL = TypedAnnotatable.property(ConfigurationItem.class, "formModel");

	/**
	 * Property providing access to a custom object the form was built for, <code>null</code> if the
	 * form has none.
	 */
	Property<Object> CONTEXT = TypedAnnotatable.property(Object.class, "context");

	/**
	 * The property being operated on.
	 */
	PropertyDescriptor getProperty();

	/**
	 * The global {@link AnnotationCustomizations} declared for the form creation.
	 */
	AnnotationCustomizations getCustomizations();

	/**
	 * The configurations enclosing the edited {@link #getProperty() property}, from the inside out.
	 * 
	 * <p>
	 * The first element is the configuration defining the edited property. This allows an algorithm
	 * to find its surroundings also when the property is not edited directly in the
	 * {@link #FORM_MODEL form model}, but in a configuration nested deeply in it.
	 * </p>
	 * 
	 * @return The enclosing configurations, empty if they are not known.
	 */
	default List<ConfigurationItem> getEnclosingModels() {
		return Collections.emptyList();
	}

}
