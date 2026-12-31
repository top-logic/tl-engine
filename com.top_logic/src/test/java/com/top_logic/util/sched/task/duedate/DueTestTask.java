/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.TLStructuredType;

/**
 * {@link DueDateTask} for {@link DueTestObject}s whose code is set by the test.
 */
public class DueTestTask extends DueDateTask<DueTestObject, DueTestTask.Config> {

	/** Configuration options for {@link DueTestTask}. */
	public interface Config extends DueDateTask.Config<DueTestTask> {

		@Override
		@ClassDefault(DueTestTask.class)
		Class<? extends DueTestTask> getImplementationClass();

		/** @see DueDateTask.Config#getRememberPosition() */
		void setRememberPosition(boolean value);

		/** The table with the objects. */
		@StringDefault(DueTestObject.TABLE)
		String getTable();

		/** @see #getTable() */
		void setTable(String value);

	}

	private final String _table;

	private final List<String> _processed = new CopyOnWriteArrayList<>();

	private final AtomicInteger _calculations = new AtomicInteger();

	private final AtomicInteger _typeQueries = new AtomicInteger();

	private volatile Runnable _beforeObjects = () -> {
		// Nothing to do.
	};

	private volatile BooleanSupplier _hidden = () -> false;

	private volatile Consumer<DueTestObject> _action = object -> object.setDue(null);

	/** Creates a {@link DueTestTask} from configuration. */
	@CalledByReflection
	public DueTestTask(InstantiationContext context, Config config) {
		super(context, config);
		_table = config.getTable();
	}

	/** Sets code to run in each calculation of the objects. */
	public void setBeforeObjects(Runnable code) {
		_beforeObjects = code;
	}

	/** Sets a condition, under which there are no dates. */
	public void setHidden(BooleanSupplier hidden) {
		_hidden = hidden;
	}

	/** @see Config#getTable() */
	public String getTable() {
		return _table;
	}

	/** Sets the action. */
	public void setAction(Consumer<DueTestObject> action) {
		_action = action;
	}

	/** The names of the objects for which the action was called. */
	public List<String> getProcessed() {
		return _processed;
	}

	/** How often the objects were requested. */
	public int getCalculations() {
		return _calculations.get();
	}

	/** How often the types to observe were requested. */
	public int getTypeQueries() {
		return _typeQueries.get();
	}

	@Override
	protected Collection<? extends TLStructuredType> getObservedTypes() {
		_typeQueries.incrementAndGet();
		return List.of(DueTestObject.TYPE);
	}

	@Override
	protected Collection<? extends DueTestObject> getObjects() {
		_beforeObjects.run();
		Collection<DueTestObject> result =
			DueTestObject.all(PersistencyLayer.getKnowledgeBase(), _table);
		_calculations.incrementAndGet();
		return result;
	}

	@Override
	protected Date getDueDate(DueTestObject object) {
		return _hidden.getAsBoolean() ? null : object.getDue();
	}

	@Override
	protected void process(DueTestObject object) {
		_processed.add(object.name());
		_action.accept(object);
	}

}
