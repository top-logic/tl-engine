/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.admin.component;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.layout.form.values.edit.annotation.Inline;

/**
 * Form model for editing the configuration of a service.
 */
public interface ServiceEditModel extends ConfigurationItem {

	/**
	 * Configuration of a {@link BasicRuntimeModule}.
	 * 
	 * @see ApplicationConfig#getServiceConfiguration(Class)
	 * 
	 * @return Configuration of the given service class.
	 */
	@Inline
	ServiceConfiguration<?> getServiceConfiguration();

	/**
	 * @see #getServiceConfiguration()
	 */
	void setServiceConfiguration(ServiceConfiguration<?> serviceConfiguration);

}
