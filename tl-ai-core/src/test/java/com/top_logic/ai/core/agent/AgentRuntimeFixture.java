/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.config.InstantiationContext;

/**
 * Starts and stops an {@link AgentService} outside the module system, for a test that builds
 * its configuration by hand - the way the provider tests start {@code LLMProviderService}.
 */
public final class AgentRuntimeFixture {

	private AgentRuntimeFixture() {
		// Static utility.
	}

	/**
	 * Starts a service on the given configuration; the {@code LLMProviderService} it reads is the one started
	 * last, if any.
	 */
	public static AgentService start(InstantiationContext context, AgentService.Config<?> config) {
		AgentService service = new AgentService(context, config);
		service.startUp();
		return service;
	}

	/**
	 * Stops a service {@link #start(InstantiationContext, AgentService.Config) started} here.
	 */
	public static void stop(AgentService service) {
		service.shutDown();
	}
}
