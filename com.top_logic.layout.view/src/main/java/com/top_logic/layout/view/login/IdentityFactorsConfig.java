/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Name;

/**
 * Application-configured list of the {@link IdentityFactor}s that {@link VerifyIdentityAction}
 * offers besides the password and the external sign-ins.
 *
 * <p>
 * A feature module adds a factor of its own through an application configuration fragment of its
 * own, without the view module depending on it:
 * </p>
 *
 * <pre>
 * &lt;config config:interface="com.top_logic.layout.view.login.IdentityFactorsConfig"&gt;
 *     &lt;factors&gt;
 *         &lt;factor name="my-factor" class="my.MyIdentityFactor" image="css:bi bi-key"&gt;
 *             &lt;label&gt;&lt;en&gt;Use my factor&lt;/en&gt;&lt;/label&gt;
 *         &lt;/factor&gt;
 *     &lt;/factors&gt;
 * &lt;/config&gt;
 * </pre>
 *
 * @see #configured()
 */
public interface IdentityFactorsConfig extends ConfigurationItem {

	/** Configuration name for {@link #getFactors()}. */
	String FACTORS = "factors";

	/** Tag name of an entry of {@link #getFactors()}. */
	String FACTOR = "factor";

	/**
	 * The factors offered, in the order their buttons are shown.
	 *
	 * @implNote Keyed by {@link NamedConfiguration#NAME_ATTRIBUTE} so that the fragments of several
	 *           modules merge, and an application addresses a factor by its name.
	 */
	@Key(NamedConfiguration.NAME_ATTRIBUTE)
	@Name(FACTORS)
	@DefaultContainer
	@EntryTag(FACTOR)
	List<IdentityFactor.Config<?>> getFactors();

	/**
	 * The factors listed in the application's {@link IdentityFactorsConfig}, in configuration order.
	 */
	static List<IdentityFactor> configured() {
		IdentityFactorsConfig config = ApplicationConfig.getInstance().getConfig(IdentityFactorsConfig.class);
		DefaultInstantiationContext context = new DefaultInstantiationContext(IdentityFactorsConfig.class);
		List<IdentityFactor> result = new ArrayList<>(config.getFactors().size());
		for (IdentityFactor.Config<?> factorConfig : config.getFactors()) {
			IdentityFactor factor = context.getInstance(factorConfig);
			if (factor != null) {
				result.add(factor);
			}
		}
		return result;
	}

}
