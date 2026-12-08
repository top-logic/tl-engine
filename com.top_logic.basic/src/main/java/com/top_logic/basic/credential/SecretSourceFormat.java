/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.credential;

import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.basic.config.annotation.Format;

/**
 * {@link Format} of a configuration property holding a {@link SecretSource}, that rejects a secret
 * given as value in the configuration.
 *
 * <p>
 * The configuration holds no secret: a {@link SecretSource} is always given as element, a
 * {@link NamedSecretSource} (the default implementation of {@link SecretSource}) as element
 * without <code>class</code> attribute naming the secret in the secret storage of the installation,
 * all other sources with their <code>class</code>. An attribute value or a text content of the
 * property element, also an empty one, is a configuration error. The error names the property and
 * the expected form, but never the configured value.
 * </p>
 *
 * <p>
 * When writing, every {@link SecretSource} is written as element.
 * </p>
 *
 * @see SecretSource
 */
public class SecretSourceFormat
		extends AbstractConfigurationValueProvider<PolymorphicConfiguration<? extends SecretSource>> {

	/**
	 * Singleton {@link SecretSourceFormat} instance.
	 */
	public static final SecretSourceFormat INSTANCE = new SecretSourceFormat();

	private SecretSourceFormat() {
		super(PolymorphicConfiguration.class);
	}

	/**
	 * Whether the given property holds the configuration of a {@link SecretSource}.
	 *
	 * <p>
	 * The configured value of such a property must never be reported, e.g. in an error message.
	 * </p>
	 */
	public static boolean isSecretSource(PropertyDescriptor property) {
		Class<?> instanceType = property.getInstanceType();
		return property.kind() == PropertyKind.ITEM && instanceType != null
			&& SecretSource.class.isAssignableFrom(instanceType);
	}

	@Override
	protected PolymorphicConfiguration<? extends SecretSource> getValueEmpty(String propertyName)
			throws ConfigurationException {
		throw errorValueInConfiguration(propertyName);
	}

	@Override
	protected PolymorphicConfiguration<? extends SecretSource> getValueNonEmpty(String propertyName,
			CharSequence propertyValue) throws ConfigurationException {
		throw errorValueInConfiguration(propertyName);
	}

	private static ConfigurationException errorValueInConfiguration(String propertyName) {
		// The value is not part of the error, it is the secret.
		return new ConfigurationException(
			I18NConstants.ERROR_SECRET_VALUE_IN_CONFIGURATION__PROPERTY.fill(propertyName), propertyName, null);
	}

	@Override
	protected String getSpecificationNonNull(PolymorphicConfiguration<? extends SecretSource> configValue) {
		throw new UnsupportedOperationException("A secret source is written as element.");
	}

	@Override
	public boolean isLegalValue(Object value) {
		// Every secret source is written as element.
		return false;
	}

}
