/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.parts;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.providers.TableFieldRows;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.overlay.FormObjectOverlay;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.ResPrefix;
import com.top_logic.layout.form.model.TableField;
import com.top_logic.layout.table.TableModel;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLProperty;
import com.top_logic.model.form.implementation.FormEditorContext;
import com.top_logic.model.form.implementation.FormMode;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of the table of a {@link FormTableTemplateProvider} with a column of an attribute with
 * {@link AttributeWithFallbackStorage}: the table sorts and filters by the value its cells display.
 */
@SuppressWarnings("javadoc")
public class TestFormTableInheritedValue extends AbstractConfiguredFunctionTest {

	private static final String MODULE = "TestFormTableInheritedValue";

	private static final String FORM_TABLE_TAG = "formTable";

	private static final String VALUE = "value";

	private static final String STORAGE = "valueStorage";

	private static final String FALLBACK = "valueFallback";

	private TLModule _module;

	private TLClass _type;

	/**
	 * {@link FormTableDefinition.RowsProvider} delivering the objects of the running test.
	 */
	public static class Rows implements FormTableDefinition.RowsProvider {

		static List<TLObject> _rows;

		@Override
		public List<? extends TLObject> getRows(TLObject model) {
			return _rows;
		}
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_module = TLModelUtil.addModule(ModelService.getApplicationModel(), MODULE);
			_type = TLModelUtil.addClass(_module, "Item");
			addProperty(STORAGE);
			addProperty(FALLBACK);
			addProperty(VALUE).setAnnotation(fallbackStorage());
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			for (TLObject row : Rows._rows) {
				row.tDelete();
			}
			_module.tDelete();
			tx.commit();
		}
		Rows._rows = null;
		super.tearDown();
	}

	public void testSortAndFilter() throws Exception {
		TableFieldRows.installLayoutContext();
		TLObject inheriting;
		TLObject first;
		TLObject last;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			inheriting = newItem(null);
			first = newItem("a");
			last = newItem("z");
			tx.commit();
		}
		Rows._rows = List.of(inheriting, last, first);

		TableField table = table();
		assertEquals(List.of(first, inheriting, last), edited(TableFieldRows.sorted(table, VALUE)));
		assertEquals(List.of(inheriting), edited(TableFieldRows.filtered(table, VALUE, "m")));
	}

	/**
	 * The displayed table, with a field in each cell.
	 */
	private TableField table() throws Exception {
		FormTableDefinition config = read(FORM_TABLE_TAG, FormTableDefinition.class,
			"<" + FORM_TABLE_TAG + attribute(FormTableDefinition.ROWS, Rows.class.getName())
				+ attribute(FormTableDefinition.TYPE, TLModelUtil.qualifiedName(_type)) + "><"
				+ FormTableDefinition.COLUMNS + "><" + FormTableDefinition.AttributeColumn.TAG_NAME
				+ attribute(FormTableDefinition.AttributeColumn.NAME_ATTRIBUTE, VALUE) + "/></"
				+ FormTableDefinition.COLUMNS + "></" + FORM_TABLE_TAG + ">");
		AttributeFormContext form = new AttributeFormContext(ResPrefix.forTest(MODULE));
		instance(config).createTemplate(new FormEditorContext.Builder()
			.formMode(FormMode.EDIT)
			.formType(_type)
			.concreteType(_type)
			.model(Rows._rows.get(0))
			.formContext(form)
			.contentGroup(form)
			.build());
		TableField table = (TableField) form.getMember(config.getFormFieldName());
		TableModel model = table.getTableModel();
		for (Object row : model.getAllRows()) {
			assertNotNull("The cell creates its field.", model.getValueAt(row, VALUE));
			assertNotNull(((FormObjectOverlay) row).getField(_type.getPart(VALUE)));
		}
		return table;
	}

	private TLObject newItem(String value) {
		TLObject result = ModelService.getInstance().getFactory().createObject(_type);
		result.tUpdateByName(FALLBACK, "m");
		result.tUpdateByName(STORAGE, value);
		return result;
	}

	private TLProperty addProperty(String name) {
		return TLModelUtil.addProperty(_type, name, TLModelUtil.findType("tl.core:String"));
	}

	private static TLStorage fallbackStorage() {
		AttributeWithFallbackStorage.Config<?> storage =
			TypedConfiguration.newConfigItem(AttributeWithFallbackStorage.Config.class);
		storage.update(storage.descriptor().getProperty(AttributeWithFallbackStorage.Config.STORAGE_ATTRIBUTE),
			STORAGE);
		storage.update(storage.descriptor().getProperty(AttributeWithFallbackStorage.Config.FALLBACK_ATTRIBUTE),
			FALLBACK);
		TLStorage result = TypedConfiguration.newConfigItem(TLStorage.class);
		result.setImplementation(storage);
		return result;
	}

	private static List<TLObject> edited(List<?> rows) {
		return rows.stream().map(row -> ((FormObjectOverlay) row).getEditedObject()).toList();
	}

	/**
	 * The table does not depend on the database, so the default one is enough.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestFormTableInheritedValue.class,
				getModules(TableFieldRows.MODULES)));
	}

}
