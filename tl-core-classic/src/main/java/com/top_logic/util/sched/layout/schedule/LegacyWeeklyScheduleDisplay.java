/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.top_logic.basic.Day;
import com.top_logic.basic.util.NumberUtil;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.util.sched.task.schedule.legacy.LegacyWeeklySchedule;

/**
 * {@link ScheduleDisplay} for a {@link LegacyWeeklySchedule}.
 */
public class LegacyWeeklyScheduleDisplay extends AbstractIntervalScheduleDisplay<LegacyWeeklySchedule> {

	@Override
	protected void addFields(FormGroup group, LegacyWeeklySchedule schedule) {
		group.addMember(FormFactory.newSelectField(NAME_FIELD_DAYMASK, Arrays.asList(Day.values()), FormFactory.MULTIPLE,
			getDays(schedule.getDaymask()), FormFactory.IMMUTABLE));
		addIntervalFields(group, schedule.getDaytype(), schedule.getInterval(), schedule.getHour(), schedule.getMinute(),
			schedule.getStopHour(), schedule.getStopMinute());
	}

	private static List<Day> getDays(int daymask) {
		List<Integer> bitsSet = NumberUtil.getBitsSet(daymask);
		List<Day> result = new ArrayList<>(bitsSet.size());
		Day[] days = Day.values();
		for (int bitSet : bitsSet) {
			result.add(days[bitSet]);
		}
		return result;
	}

}
