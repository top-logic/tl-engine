/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ComponentTestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.basic.Command;
import com.top_logic.layout.form.FormHandler;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.SimpleComponent;

/**
 * Test for {@link LayoutConfigKey}.
 * 
 * <p>
 * The keys are the names, under which the settings of a user are stored in the personal
 * configuration. A key that changes makes the settings stored under it unreachable. Therefore, the
 * test compares with literal values.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestLayoutConfigKey extends TestCase {

	/** Component that owns a form. */
	public static class OwnerComponent extends SimpleComponent implements FormHandler {
		public OwnerComponent(InstantiationContext context, Config config) throws Exception {
			super(context, config);
		}

		@Override
		public FormContext getFormContext() {
			return null;
		}

		@Override
		public boolean hasFormContext() {
			return false;
		}

		@Override
		public Command getApplyClosure() {
			return null;
		}

		@Override
		public Command getDiscardClosure() {
			return null;
		}
	}

	private static final String LAYOUT = "folder/file.layout.xml";

	private FormContext _form;

	private FormMember _field;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_form = new FormContext("form", ResPrefix.forTest("test"));
		FormGroup group = new FormGroup("group", ResPrefix.forTest("test"));
		_field = FormFactory.newStringField("field");
		group.addMember(_field);
		_form.addMember(group);
	}

	public void testComponentKeys() throws Exception {
		OwnerComponent component = component(ComponentName.newName(LAYOUT, "table"));

		assertEquals("folder/file.layout.xml#table", LayoutConfigKey.component(component).get());
		assertEquals("folder/file.layout.xml#table.filter", LayoutConfigKey.part(component, ".filter").get());
		assertEquals("folder/file.layout.xml#tablelayoutSize", LayoutConfigKey.componentSize(component).get());
		assertEquals("folder/file.layout.xml#tablewindowSize", LayoutConfigKey.windowSize(component).get());
		assertEquals("folder/file.layout.xml#tablelayoutSize.part",
			ConfigKey.derived(LayoutConfigKey.componentSize(component), ".part").get());
	}

	public void testLocalComponentName() throws Exception {
		assertEquals("table", LayoutConfigKey.component(component(ComponentName.newName("table"))).get());
	}

	public void testSyntheticNameIsNotPersonalized() throws Exception {
		OwnerComponent component = component(ComponentName.newName("__1"));

		assertSame(ConfigKey.none(), LayoutConfigKey.component(component));
		assertSame(ConfigKey.none(), LayoutConfigKey.part(component, "part"));
		_form.setOwningModel(component);
		assertNull(LayoutConfigKey.field(_field).get());
	}

	public void testFieldKeyWithoutComponent() {
		assertEquals("form.group.field", LayoutConfigKey.field(_field).get());
		assertEquals("custom", LayoutConfigKey.field(member -> "custom", _field).get());
	}

	public void testFieldKeyWithComponent() throws Exception {
		_form.setOwningModel(component(ComponentName.newName(LAYOUT, "editor")));

		assertEquals("folder/file.layout.xml#editor.form.group.field", LayoutConfigKey.field(_field).get());
		assertEquals("folder/file.layout.xml#editor.custom",
			LayoutConfigKey.field(member -> "custom", _field).get());
	}

	public void testDetachedField() {
		assertNull(LayoutConfigKey.field(FormFactory.newStringField("detached")).get());
	}

	public void testPreventPersonalization() throws Exception {
		OwnerComponent component = component(ComponentName.newName(LAYOUT, "table"));
		ConfigKey.setPreventPersonalization(component);
		assertSame(ConfigKey.none(), LayoutConfigKey.component(component));
		assertSame(ConfigKey.none(), LayoutConfigKey.componentSize(component));

		ConfigKey.setPreventPersonalization(_field);
		assertNull(LayoutConfigKey.field(_field).get());
	}

	private static OwnerComponent component(ComponentName name) throws Exception {
		SimpleComponent.Config config = ComponentTestUtils.newSimpleComponentConfig("header", "content");
		config.setName(name);
		return new OwnerComponent(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestLayoutConfigKey.class, ThemeFactory.Module.INSTANCE));
	}

}
