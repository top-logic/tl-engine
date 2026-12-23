/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.layout.schedule;

import static com.top_logic.layout.form.template.model.Templates.*;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.template.HTMLTemplateFragment;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.values.edit.Labels;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.model.form.ReactiveFormCSS;
import com.top_logic.model.form.definition.Columns;
import com.top_logic.util.Resources;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Base class for a {@link ScheduleDisplay} that shows the kind of the {@link SchedulingAlgorithm} and
 * its properties in a list of fields.
 * 
 * @param <S>
 *        The type of displayed algorithms.
 */
public abstract class AbstractScheduleDisplay<S extends SchedulingAlgorithm> implements ScheduleDisplay<S> {

	/**
	 * The name of the {@link FormField} presenting the class of the {@link SchedulingAlgorithm}.
	 */
	public static final String NAME_FIELD_CLASS = "class";

	/**
	 * The name of the {@link FormField} presenting the "strategy".
	 * <p>
	 * "Strategy" means: <code>i18n(schedulingAlgorithm.getClass())</code> (pseudo code)<br/>
	 * In comparison to the direct class name, it should be understandable to the average user.
	 * </p>
	 */
	public static final String NAME_FIELD_STRATEGY = "strategy";

	/**
	 * The CSS class on the outermost HTML tag written by the {@link #createTemplate(FormGroup)
	 * template}.
	 */
	public static final String CSS_CLASS = "schedulingAlgorithm";

	@Override
	public void fillFormGroup(FormGroup group, S schedule) {
		Class<?> type = schedule.getClass();
		group.addMember(FormFactory.newStringField(NAME_FIELD_CLASS, type.getName(), FormFactory.IMMUTABLE));
		String translatedName = Resources.getInstance().getString(ResKey.forClass(type));
		group.addMember(FormFactory.newStringField(NAME_FIELD_STRATEGY, translatedName, FormFactory.IMMUTABLE));

		addFields(group, schedule);

		template(group,
			contentBox(div(
				css(Columns.TWO.appendColsCSSto(ReactiveFormCSS.RF_COLUMNS_LAYOUT + " " + CSS_CLASS)),
				createTemplate(group))));
	}

	/**
	 * Adds the fields displaying the properties of the given {@link SchedulingAlgorithm}.
	 */
	protected abstract void addFields(FormGroup group, S schedule);

	/**
	 * Creates the {@link HTMLTemplateFragment} to display the given group.
	 * 
	 * <p>
	 * By default, the kind of the algorithm is displayed first, followed by all other fields in the
	 * order they were added.
	 * </p>
	 */
	protected HTMLTemplateFragment createTemplate(FormGroup group) {
		List<HTMLTemplateFragment> fields = new ArrayList<>();
		fields.add(fieldBox(NAME_FIELD_STRATEGY));
		fields.add(fieldBox(NAME_FIELD_CLASS));
		for (Iterator<? extends FormMember> members = group.getMembers(); members.hasNext();) {
			String name = members.next().getName();
			if (!NAME_FIELD_STRATEGY.equals(name) && !NAME_FIELD_CLASS.equals(name)) {
				fields.add(fieldBox(name));
			}
		}
		return fragment(fields);
	}

	/**
	 * The format to display a time of day.
	 */
	protected static DateFormat timeOfDayFormat() {
		return HTMLFormatter.getInstance().getShortTimeFormat();
	}

	/**
	 * Transfers the label and tooltip of a configuration property to the given member.
	 * 
	 * @param configItem
	 *        {@link ConfigurationItem} type.
	 * @param propertyName
	 *        Name of the property.
	 * @param member
	 *        Member to update label and tooltip.
	 */
	protected static <M extends FormMember> M transferPropertyLabel(Class<? extends ConfigurationItem> configItem,
			String propertyName, M member) {
		PropertyDescriptor property =
			TypedConfiguration.getConfigurationDescriptor(configItem).getProperty(propertyName);
		ResKey label = Labels.propertyLabelKey(property);
		member.setLabel(label);
		member.setTooltip(label.tooltipOptional());
		return member;
	}

}
