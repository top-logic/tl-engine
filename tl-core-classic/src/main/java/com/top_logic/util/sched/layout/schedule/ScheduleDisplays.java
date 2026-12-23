/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import java.util.Map;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * The {@link ScheduleDisplay}s configured for the {@link SchedulingAlgorithm}s of the application.
 */
public class ScheduleDisplays {

	/**
	 * Configuration of the {@link ScheduleDisplays}.
	 */
	public interface Config extends ConfigurationItem {

		/** Property name of {@link #getDisplays()}. */
		String DISPLAYS = "displays";

		/**
		 * The displays by the class of the displayed algorithm.
		 * 
		 * <p>
		 * An algorithm without an entry is displayed with the entry of its nearest superclass.
		 * </p>
		 */
		@Name(DISPLAYS)
		@Key(DisplayMapping.SCHEDULE)
		Map<Class<?>, DisplayMapping> getDisplays();

	}

	/**
	 * Entry of {@link Config#getDisplays()}.
	 */
	public interface DisplayMapping extends ConfigurationItem {

		/** Property name of {@link #getSchedule()}. */
		String SCHEDULE = "schedule";

		/** Property name of {@link #getImpl()}. */
		String IMPL = "impl";

		/**
		 * The class of the displayed algorithm.
		 */
		@Name(SCHEDULE)
		@Mandatory
		Class<? extends SchedulingAlgorithm> getSchedule();

		/**
		 * The display for the algorithm.
		 */
		@Name(IMPL)
		@Mandatory
		PolymorphicConfiguration<? extends ScheduleDisplay<?>> getImpl();

	}

	/**
	 * Creates a group displaying the properties of the given {@link SchedulingAlgorithm}.
	 */
	public static FormGroup createUI(SchedulingAlgorithm schedule, String groupName) {
		FormGroup group = new FormGroup(groupName, ResPrefix.legacyClass(SchedulingAlgorithm.class));
		getDisplay(schedule).fillFormGroup(group, schedule);
		return group;
	}

	/**
	 * The {@link ScheduleDisplay} for the given {@link SchedulingAlgorithm}.
	 */
	@SuppressWarnings("unchecked")
	public static ScheduleDisplay<SchedulingAlgorithm> getDisplay(SchedulingAlgorithm schedule) {
		Map<Class<?>, DisplayMapping> displays = ApplicationConfig.getInstance().getConfig(Config.class).getDisplays();
		for (Class<?> type = schedule.getClass(); type != null; type = type.getSuperclass()) {
			DisplayMapping mapping = displays.get(type);
			if (mapping != null) {
				return (ScheduleDisplay<SchedulingAlgorithm>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
					.getInstance(mapping.getImpl());
			}
		}
		return MissingScheduleDisplay.INSTANCE;
	}

}
