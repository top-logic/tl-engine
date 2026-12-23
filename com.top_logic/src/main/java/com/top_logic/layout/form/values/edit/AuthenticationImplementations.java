/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.credential.Authentication;
import com.top_logic.basic.credential.AuthenticationConfig;
import com.top_logic.basic.credential.NoCredentials;
import com.top_logic.basic.func.Function0;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.form.values.ImplOptionMapping;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.edit.annotation.Options;

/**
 * Option provider for a list of {@link Authentication}s, e.g. the
 * {@link AuthenticationConfig#getAuthentication() authentication} of a consumer of an external
 * service.
 *
 * <p>
 * Offers the implementation classes the property offers without {@link Options} annotation, see
 * {@link PropertyOptions#implementationOptions(AnnotationCustomizations, PropertyDescriptor)}, except
 * {@link NoCredentials}: an entry adds an authentication, and an empty list already sends the
 * requests without one. The default of a new entry is the
 * {@link PropertyOptions#implementationClassDefault(AnnotationCustomizations, PropertyDescriptor)
 * implementation class default} of the property.
 * </p>
 *
 * <pre>
 * &#64;Options(fun = AuthenticationImplementations.class)
 * List&lt;PolymorphicConfiguration&lt;? extends Authentication&gt;&gt; getAuthentication();
 * </pre>
 *
 * @see Options#fun()
 */
public class AuthenticationImplementations extends Function0<OptionModel<Class<?>>>
		implements OptionMappingProvider {

	private final AnnotationCustomizations _customizations;

	private final PropertyDescriptor _property;

	/**
	 * Creates {@link AuthenticationImplementations} for the property of the given options.
	 */
	@CalledByReflection
	public AuthenticationImplementations(DeclarativeFormOptions options) {
		_customizations = options.getCustomizations();
		_property = options.getProperty();
	}

	@Override
	public OptionModel<Class<?>> apply() {
		List<Class<?>> options = PropertyOptions.implementationOptions(_customizations, _property);
		options.remove(NoCredentials.class);
		return PropertyOptions.withDefault(options, PropertyOptions.implementationClassDefault(_customizations, _property));
	}

	@Override
	public OptionMapping getOptionMapping() {
		return ImplOptionMapping.INSTANCE;
	}

}
