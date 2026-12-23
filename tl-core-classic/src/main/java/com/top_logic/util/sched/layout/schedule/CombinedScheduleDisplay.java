/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import static com.top_logic.layout.form.template.model.Templates.*;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey1;
import com.top_logic.html.template.HTMLTemplateFragment;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.table.LayoutConfigKey;
import com.top_logic.util.sched.task.schedule.I18NConstants;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithmCombinator;

/**
 * {@link ScheduleDisplay} for a {@link SchedulingAlgorithmCombinator}.
 */
public class CombinedScheduleDisplay implements ScheduleDisplay<SchedulingAlgorithmCombinator> {

	/**
	 * The name stem for the {@link FormGroup}s of the children.
	 * <p>
	 * The index of the child will be appended to it. (Therefore "stem")
	 * </p>
	 */
	public static final String NAME_STEM_FORM_GROUP_CHILD = "child_";

	@Override
	public void fillFormGroup(FormGroup group, SchedulingAlgorithmCombinator schedule) {
		int index = 0;
		List<HTMLTemplateFragment> fragments = new ArrayList<>();
		for (SchedulingAlgorithm child : schedule.getChildren()) {
			FormGroup childGroup = createChildFormGroup(child, index++);
			group.addMember(childGroup);
			fragments.add(
				fieldsetBoxDirect(
					label(childGroup.getName()),
					member(childGroup.getName()),
					LayoutConfigKey.field(childGroup)));
		}
		template(group, fragment(fragments));
	}

	/**
	 * Create the {@link FormGroup} for the given child {@link SchedulingAlgorithm}.
	 * 
	 * @param child
	 *        Is never null.
	 * @param index
	 *        The index of the child.
	 * @return The {@link FormGroup} displaying the child with a label containing its index. Never
	 *         null.
	 */
	protected FormGroup createChildFormGroup(SchedulingAlgorithm child, int index) {
		FormGroup childGroup = ScheduleDisplays.createUI(child, NAME_STEM_FORM_GROUP_CHILD + index);
		ResKey1 labelKey = I18NConstants.COMBINATOR_CHILD_TITLE__INDEX;
		childGroup.setLabel(labelKey.fill(index + 1));
		return childGroup;
	}

}
