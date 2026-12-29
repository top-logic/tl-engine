/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.reporting.chart.gantt.component;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.reporting.chart.gantt.component.form.AbstractContextDatesDependency;
import com.top_logic.reporting.chart.gantt.model.GanttChartConstants;
import com.top_logic.reporting.view.component.property.FilterProperty;

/**
 * Tests the scaling option of the {@link GanttChartFilterComponent}.
 */
@SuppressWarnings("javadoc")
public class TestGanttChartFilterComponent extends TestControl {

	private FilterProperty _scaling;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		GanttChartFilterComponent filter = new GanttChartFilterComponent(
			new DefaultInstantiationContext(TestGanttChartFilterComponent.class),
			TypedConfiguration.newConfigItem(GanttChartFilterComponent.Config.class)) {
			@Override
			protected AbstractContextDatesDependency createContextDatesDependency(FormContext context) {
				return null;
			}

			@Override
			protected List<? extends Wrapper> getCommitteeList() {
				return List.of();
			}

			@Override
			protected boolean supportsInternalModel(Object object) {
				return true;
			}
		};
		_scaling = filter.createNewProperties().stream()
			.filter(property -> GanttChartConstants.PROPERTY_SCALING_OPTION.equals(property.getName()))
			.findFirst().orElseThrow();
	}

	@Override
	protected void tearDown() throws Exception {
		_scaling = null;
		super.tearDown();
	}

	/** There is no chart without a scaling. */
	public void testScalingRequired() {
		SelectField field = (SelectField) _scaling.getFormMember();
		assertTrue(field.isMandatory());
		assertFalse(field.hasError());
		assertEquals(GanttChartConstants.SCALING_OPTION_AUTO, field.getSingleSelection());
	}

	/** Loading settings that lack the scaling selects the initial scaling. */
	public void testLoadSettingsWithoutScaling() {
		SelectField field = (SelectField) _scaling.getFormMember();
		field.setAsSingleSelection(GanttChartConstants.SCALING_OPTION_MANUAL);

		_scaling.saveValueToConfiguration("stored");
		_scaling.loadConfiguredValue("missing");
		assertEquals(GanttChartConstants.SCALING_OPTION_AUTO, field.getSingleSelection());
		assertFalse(field.hasError());

		_scaling.loadConfiguredValue("stored");
		assertEquals(GanttChartConstants.SCALING_OPTION_MANUAL, field.getSingleSelection());
	}

	public static Test suite() {
		return TestControl.suite(TestGanttChartFilterComponent.class);
	}

}
