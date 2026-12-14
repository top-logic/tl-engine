/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.script.ScriptConversion;
import com.top_logic.basic.config.script.ValueConverter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * {@link ValueConverter} resolving the configured references to the types of the possible security
 * objects of a {@link SecurityObjectProvider}.
 *
 * <p>
 * The value is a collection of {@link TLModelPartRef}s, each naming a class of the application
 * model. Without a reference, every object may be the security object: the result is the general
 * object type.
 * </p>
 *
 * @see ScriptConversion
 * @see SecurityObjectProvider#getPossibleSecurityObjectTypes()
 */
public final class ToSecurityObjectTypes implements ValueConverter {

	/** Singleton {@link ToSecurityObjectTypes} instance. */
	public static final ToSecurityObjectTypes INSTANCE = new ToSecurityObjectTypes();

	private ToSecurityObjectTypes() {
		// Singleton constructor.
	}

	@Override
	public Set<TLClass> fromScript(Object configuredValue) {
		try {
			return resolve((Collection<?>) configuredValue);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	/**
	 * Resolves the given references to classes of the application model.
	 *
	 * @param references
	 *        The {@link TLModelPartRef}s of the classes, may be <code>null</code>.
	 * @return The referenced classes, the general object type, if there is no reference.
	 * @throws ConfigurationException
	 *         If a reference does not name a class.
	 */
	public static Set<TLClass> resolve(Collection<?> references) throws ConfigurationException {
		TLModel applicationModel = ModelService.getApplicationModel();
		if (references == null || references.isEmpty()) {
			return Collections.singleton(TLModelUtil.tlObjectType(applicationModel));
		}
		Set<TLClass> result = new HashSet<>();
		for (Object reference : references) {
			result.add(((TLModelPartRef) reference).resolveClass(applicationModel));
		}
		return result;
	}

}
