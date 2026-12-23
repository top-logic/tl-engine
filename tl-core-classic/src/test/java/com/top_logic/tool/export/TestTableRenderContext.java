/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.export;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.office.excel.ExcelValue;
import com.top_logic.layout.ReadOnlyAccessor;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.form.control.TextInputControl;
import com.top_logic.layout.form.model.ComplexField;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.security.ProtectedValue;
import com.top_logic.layout.security.ProtectedValueRenderer;
import com.top_logic.layout.table.TableModel;
import com.top_logic.layout.table.model.Column;
import com.top_logic.layout.table.model.ObjectTableModel;
import com.top_logic.layout.table.model.TableConfiguration;
import com.top_logic.layout.table.model.TableConfigurationFactory;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;

/**
 * Test for {@link TableRenderContext}: what the {@link DefaultExcelCellRenderer} writes for the
 * contents of the cells of a {@link TableModel}.
 */
public class TestTableRenderContext extends BasicTestCase {

	private static final Date DATE = new Date(1767225600000L);

	/** Business values are written the same way whether or not a {@link TableModel} is exported. */
	public void testBusinessValues() {
		assertExport("text", "text");
		assertExport(Integer.valueOf(5), Integer.valueOf(5));
		assertExport(DATE, DATE);
		assertExport("", null);
		assertExport("a; b", List.of("a", "b"));
		assertExport("", List.of());
	}

	/** A form field is exported with its value. */
	public void testField() {
		StringField field = FormFactory.newStringField("field");
		field.setValue("content");
		assertEquals("content", export(field));

		ComplexField date = FormFactory.newDateField("date", DATE, false);
		assertEquals(DATE, export(date));

		field.setValue(null);
		assertEquals("", export(field));
	}

	/** A control is exported with the value of its field. */
	public void testControl() {
		StringField field = FormFactory.newStringField("field");
		TextInputControl control = new TextInputControl(field);
		field.setValue("content");
		assertEquals("content", export(control));

		field.setValue(null);
		assertEquals("", export(control));
	}

	/** A value the user must not export stays masked, also one held by a form field. */
	public void testProtectedValue() {
		String blocked = ProtectedValueRenderer.getBlockedText(Resources.getInstance());
		StringField field = FormFactory.newStringField("field");
		field.setValue("secret");

		Set<?> none = Collections.emptySet();
		Set<?> read = Collections.singleton(SimpleBoundCommandGroup.READ);
		Set<?> export = Collections.singleton(SimpleBoundCommandGroup.EXPORT);

		assertExport(blocked, new ProtectedValue(none, "secret"));
		assertExport(blocked, new ProtectedValue(read, "secret"));
		assertExport("secret", new ProtectedValue(export, "secret"));

		assertEquals(blocked, export(new ProtectedValue(none, field)));
		assertEquals(blocked, export(new ProtectedValue(read, field)));
		assertEquals("secret", export(new ProtectedValue(export, field)));
	}

	/** A renderer gets the exported table and column, also through a proxy. */
	public void testTableAccess() {
		TableModel model = table("value");
		Column column = model.getHeader().getColumn("c");
		ExcelCellRenderer renderer = new AbstractExcelCellRenderer() {
			@Override
			public int colSpan(ColumnContext context) {
				return ((TableColumnContext) context).modelColumn() == column ? 2 : 1;
			}

			@Override
			protected ExcelValue renderValue(RenderContext context, Object cellValue, int excelRow, int excelColumn) {
				TableRenderContext table = (TableRenderContext) context;
				return new ExcelValue(excelRow, excelColumn,
					table.modelColumn().getName() + table.model().getRowCount() + cellValue);
			}
		};
		assertEquals(2, renderer.colSpan(TableColumnContext.create(model, column)));

		TableRenderContext context = context(model, column);
		TableRenderContext proxy = new RenderContextProxy() {
			@Override
			protected TableRenderContext impl() {
				return context;
			}
		};
		ExcelCellRenderer rendererProxy = new ExcelCellRendererProxy() {
			@Override
			protected ExcelCellRenderer impl() {
				return renderer;
			}
		};
		assertEquals("c1value", rendererProxy.renderCell(proxy).getValue());
	}

	private static void assertExport(Object expected, Object cellValue) {
		assertEquals(expected, export(cellValue));
		assertEquals(expected, DefaultExcelCellRenderer.INSTANCE.renderCell(new NeutralContext(cellValue)).getValue());
	}

	private static Object export(Object cellValue) {
		TableModel model = table(cellValue);
		return DefaultExcelCellRenderer.INSTANCE.renderCell(context(model, model.getHeader().getColumn("c"))).getValue();
	}

	private static TableRenderContext context(TableModel model, Column column) {
		return new RenderContextImpl(new RowContext(model, 0, 0), null, column, 0);
	}

	private static TableModel table(Object cellValue) {
		TableConfiguration config = TableConfigurationFactory.table();
		config.declareColumn("c").setAccessor(new ReadOnlyAccessor<>() {
			@Override
			public Object getValue(Object row, String property) {
				return cellValue;
			}
		});
		return new ObjectTableModel(new String[] { "c" }, config, List.of("row"));
	}

	private record NeutralContext(Object getCellValue) implements ExcelCellRenderer.RenderContext {
		@Override
		public ResourceProvider resourceProvider() {
			return MetaResourceProvider.INSTANCE;
		}

		@Override
		public int excelColumn() {
			return 0;
		}

		@Override
		public int modelRow() {
			return 0;
		}

		@Override
		public int excelRow() {
			return 0;
		}

		@Override
		public Object getCustomContext() {
			return null;
		}
	}

	/**
	 * Suite of tests.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestTableRenderContext.class, LabelProviderService.Module.INSTANCE,
				TableConfigurationFactory.Module.INSTANCE));
	}

}
