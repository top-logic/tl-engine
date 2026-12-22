/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.gui.config.ApplicationCustomizations;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.Accessor;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.template.ControlProvider;
import com.top_logic.layout.table.CellClassProvider;
import com.top_logic.layout.table.CellRenderer;
import com.top_logic.layout.table.component.TableFilterProvider;
import com.top_logic.layout.table.filter.SimpleDateFilterProvider;
import com.top_logic.layout.table.model.AbstractFieldProvider;
import com.top_logic.layout.table.model.ColumnBaseConfig;
import com.top_logic.layout.table.model.ColumnConfig;
import com.top_logic.layout.table.model.ColumnConfiguration;
import com.top_logic.layout.table.model.ColumnConfigurator;
import com.top_logic.layout.table.model.FieldProvider;
import com.top_logic.layout.table.model.TableConfigUtil;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.layout.table.provider.generic.SuppressExportConfigurator;

/**
 * Test for {@link TLColumnInfo}: the annotation accepts the implementations only the tables of the
 * classic user interface understand without naming their types, the table checks the types.
 */
@SuppressWarnings("javadoc")
public class TestTLColumnInfo extends TestCase {

	/** {@link FieldProvider} configured in the test. */
	public static class TestedFieldProvider extends AbstractFieldProvider {
		@Override
		public FormMember createField(Object rowModel, Accessor accessor, String property) {
			return null;
		}
	}

	/** The implementation types of the properties, a column of a table configuration accepts. */
	private static final Map<String, Class<?>> COLUMN_TYPES = new LinkedHashMap<>();

	static {
		COLUMN_TYPES.put(ColumnBaseConfig.HEAD_CONTROL_PROVIDER, ControlProvider.class);
		COLUMN_TYPES.put(ColumnBaseConfig.CONTROL_PROVIDER, ControlProvider.class);
		COLUMN_TYPES.put(ColumnBaseConfig.EDIT_CONTROL_PROVIDER, ControlProvider.class);
		COLUMN_TYPES.put(ColumnBaseConfig.CELL_RENDERER, CellRenderer.class);
		COLUMN_TYPES.put(ColumnBaseConfig.FIELD_PROVIDER, FieldProvider.class);
		COLUMN_TYPES.put(ColumnBaseConfig.FILTER_PROVIDER, TableFilterProvider.class);
		COLUMN_TYPES.put(ColumnBaseConfig.CSS_CLASS_PROVIDER, CellClassProvider.class);
	}

	private final BufferingProtocol _log = new BufferingProtocol();

	public void testApplyToTable() throws Exception {
		TLColumnInfo info = read("<column-info sortable='true' visibility='hidden'>"
			+ "<fieldProvider class='" + TestedFieldProvider.class.getName() + "'/>"
			+ "<filterProvider class='" + SimpleDateFilterProvider.class.getName() + "'/>"
			+ "<configurators><configurator class='" + SuppressExportConfigurator.class.getName() + "'/></configurators>"
			+ "</column-info>");
		_log.checkErrors();

		ColumnConfiguration column = apply(info);

		_log.checkErrors();
		assertTrue(column.getFieldProvider() instanceof TestedFieldProvider);
		assertTrue(column.getFilterProvider() instanceof SimpleDateFilterProvider);
		assertTrue(column.getClassifiers().contains(ColumnBaseConfig.CLASSIFIER_NO_EXPORT));
	}

	public void testWrongTypeIsReported() {
		try {
			read("<column-info><cellRenderer class='" + TestedFieldProvider.class.getName() + "'/></column-info>");
		} catch (Exception ex) {
			_log.error("Reading failed.", ex);
		}

		String errors = String.valueOf(_log.getErrors());
		assertTrue(errors, errors.contains(TestedFieldProvider.class.getName()));
		assertTrue(errors, errors.contains(ColumnCellRenderer.class.getName()));
	}

	/**
	 * An editor of the annotation offers the same implementations as an editor of a table column.
	 */
	public void testOfferedImplementations() {
		ConfigurationDescriptor column = TypedConfiguration.getConfigurationDescriptor(ColumnConfig.class);
		ConfigurationDescriptor info = TypedConfiguration.getConfigurationDescriptor(TLColumnInfo.class);
		for (String name : COLUMN_TYPES.keySet()) {
			Set<Class<?>> expected = implementations(column.getProperty(name));
			assertFalse(name, expected.isEmpty());
			assertEquals(name, expected, implementations(info.getProperty(name)));
		}
	}

	private static Set<Class<?>> implementations(PropertyDescriptor property) {
		return new HashSet<>(PropertyOptions.implementationOptions(ApplicationCustomizations.getInstance(), property));
	}

	/** A column of a table configuration restricts the types. */
	public void testTypesOfTableColumn() {
		ConfigurationDescriptor column = TypedConfiguration.getConfigurationDescriptor(ColumnConfig.class);
		for (Map.Entry<String, Class<?>> entry : COLUMN_TYPES.entrySet()) {
			PropertyDescriptor property = column.getProperty(entry.getKey());
			assertSame(entry.getKey(), entry.getValue(), property.getInstanceType());
		}
	}

	private ColumnConfiguration apply(TLColumnInfo info) {
		ColumnConfigurator configurator =
			TableConfigUtil.plainColumnConfigurator(new DefaultInstantiationContext(_log), info);
		ColumnConfiguration column = TableConfigurationFactory.table().declareColumn("column");
		configurator.adapt(column);
		return column;
	}

	private TLColumnInfo read(String xml) throws Exception {
		return (TLColumnInfo) new ConfigurationReader(new DefaultInstantiationContext(_log),
			Collections.singletonMap("column-info", TypedConfiguration.getConfigurationDescriptor(TLColumnInfo.class)))
				.setSource(CharacterContents.newContent(xml)).read();
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(TestTLColumnInfo.class,
			TypeIndex.Module.INSTANCE, TableConfigurationFactory.Module.INSTANCE));
	}

}
