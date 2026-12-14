/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage.mappings;

import com.top_logic.base.security.util.Secret;
import com.top_logic.model.access.StorageMapping;

/**
 * {@link StorageMapping} delivering the stored string as a {@link Secret}.
 *
 * <p>
 * The string is stored as it is. An empty stored string is no value.
 * </p>
 */
public class SecretMapping implements StorageMapping<Secret> {

	/**
	 * Singleton {@link SecretMapping} instance.
	 */
	public static final SecretMapping INSTANCE = new SecretMapping();

	private SecretMapping() {
		// Singleton constructor.
	}

	@Override
	public Class<Secret> getApplicationType() {
		return Secret.class;
	}

	@Override
	public Secret getBusinessObject(Object storageValue) {
		String value = (String) storageValue;
		if (value == null || value.isEmpty()) {
			return null;
		}
		return new Secret(value);
	}

	@Override
	public Object getStorageObject(Object businessObject) {
		if (businessObject == null) {
			return null;
		}
		return ((Secret) businessObject).getValue();
	}

	@Override
	public boolean isCompatible(Object businessObject) {
		return businessObject == null || businessObject instanceof Secret;
	}

}
