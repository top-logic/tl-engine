/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.gui.layout.table;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.TestControl;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.form.model.SelectField;

/**
 * Tests the form of the {@link ExportModalDialogComponent}.
 */
@SuppressWarnings("javadoc")
public class TestExportModalDialogComponent extends TestControl {

	/** There is no export without an option. */
	public void testOptionRequired() throws Exception {
		ExportModalDialogComponent dialog = new ExportModalDialogComponent(
			new DefaultInstantiationContext(TestExportModalDialogComponent.class),
			TypedConfiguration.newConfigItem(ExportModalDialogComponent.Config.class)) {
			@Override
			public List<String> getDialogOptions() {
				return List.of(NORMAL_EXPORT, "other");
			}
		};

		SelectField options =
			(SelectField) dialog.createFormContext().getField(ExportModalDialogComponent.EXPORT_OPTIONS_FIELD);
		assertTrue(options.isMandatory());
		assertFalse(options.hasError());
		assertEquals(ExportModalDialogComponent.NORMAL_EXPORT, options.getSingleSelection());
	}

	public static Test suite() {
		return TestControl.suite(TestExportModalDialogComponent.class);
	}

}
