/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.model.storage;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.TypedDerivedStorage;

/**
 * Computes {@link ProcessExecution#DURATION_IN_MINUTES_ATTR}, how long a {@link ProcessExecution}
 * has been running.
 */
public class ProcessExecutionDurationStorage extends TypedDerivedStorage<ProcessExecution> {

	/**
	 * Creates a {@link ProcessExecutionDurationStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ProcessExecutionDurationStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
		super(context, config, ProcessExecution.class);
	}

	@Override
	protected Object getValue(ProcessExecution object) {
		return object.calculateDurationInMinutes();
	}

}
