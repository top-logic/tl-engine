/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;

import test.com.top_logic.util.sched.model.TaskTestUtil;

/**
 * {@link DueDateTask} without objects, for tests of the administration of its position.
 */
public class EmptyDueDateTask extends DueDateTask<TLObject, EmptyDueDateTask.Config> {

	/** Configuration options for {@link EmptyDueDateTask}. */
	public interface Config extends DueDateTask.Config<EmptyDueDateTask> {

		@Override
		@ClassDefault(EmptyDueDateTask.class)
		Class<? extends EmptyDueDateTask> getImplementationClass();

		/** @see DueDateTask.Config#getRememberPosition() */
		void setRememberPosition(boolean value);

	}

	/** Creates an {@link EmptyDueDateTask} from configuration. */
	@CalledByReflection
	public EmptyDueDateTask(InstantiationContext context, Config config) {
		super(context, config);
	}

	/** Creates an {@link EmptyDueDateTask}. */
	public static EmptyDueDateTask create(String name, boolean rememberPosition) {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		config.setName(name);
		config.setRememberPosition(rememberPosition);
		return TaskTestUtil.createInstance(config);
	}

	@Override
	protected Collection<? extends TLStructuredType> getObservedTypes() {
		return List.of();
	}

	@Override
	protected Collection<? extends TLObject> getObjects() {
		return List.of();
	}

	@Override
	protected Date getDueDate(TLObject object) {
		return null;
	}

	@Override
	protected void process(TLObject object) {
		// Never called.
	}

}
