/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FunctionFieldModel;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test that a {@link ReactFieldControlProvider} receives the object owning the edited value as
 * {@link FieldSpec#getOwner()} in a form field just as in a table cell.
 */
public class TestFieldOwner extends TestCase {

	/** The owner the last control was created with. */
	static Object _recordedOwner;

	private ReactContext _context;

	private FieldControlService _controls;

	private TLStructuredTypePart _part;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		FieldControlService.Config config = TypedConfiguration.newConfigItem(FieldControlService.Config.class);
		config.setImplementationClass(FieldControlService.class);
		_controls = (FieldControlService) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);

		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "test.fieldOwner");
		TLClass rowType = TLModelUtil.addClass(module, "Row");
		TLPrimitive text = TLModelUtil.addDatatype(module, module, "Text", Kind.STRING, directMapping());
		_part = TLModelUtil.addProperty(rowType, "title", text);
		TLInputControl annotation = TypedConfiguration.newConfigItem(TLInputControl.class);
		annotation.setImpl(TypedConfiguration.createConfigItemForImplementationClass(OwnerRecorder.class));
		_part.setAnnotation(annotation);
		_recordedOwner = null;
	}

	@Override
	protected void tearDown() throws Exception {
		_recordedOwner = null;
		_controls = null;
		_context = null;
		super.tearDown();
	}

	/** A form field over the attribute of an object hands the object to the provider. */
	public void testFormFieldHandsTheObjectToTheProvider() {
		Object row = "row-1";
		_controls.createFieldControl(_context, _part, model(row));
		assertSame(row, _recordedOwner);

		Object other = "row-2";
		_controls.createFieldControl(_context, _part, model(other));
		assertSame("Each field has the object it is bound to.", other, _recordedOwner);
	}

	/** A table cell editing the attribute of an object hands the same object to the provider. */
	public void testCellHandsTheObjectToTheProvider() {
		Object row = "row-1";
		_controls.createCellControl(_context, _part, model(row));
		assertSame(row, _recordedOwner);
	}

	/** A table cell displaying the value of an object hands the object to the provider. */
	public void testDisplayCellHandsTheObjectToTheProvider() {
		Object row = "row-1";
		_controls.createDisplayControl(_context, ColumnType.of(_part), row, "Title");
		assertSame(row, _recordedOwner);
	}

	/** A field bound to no object has no owner. */
	public void testUnboundFieldHasNoOwner() {
		_recordedOwner = "previous";
		_controls.createFieldControl(_context, _part, new AbstractFieldModel("Title"));
		assertNull(_recordedOwner);
	}

	private static FieldModel model(Object row) {
		return new FunctionFieldModel(row, object -> "Title of " + object, (object, value) -> {
			// Not written in this test.
		});
	}

	private static StorageMapping<?> directMapping() throws ConfigurationException {
		PolymorphicConfiguration<?> config =
			TypedConfiguration.createConfigItemForImplementationClass(DirectMapping.class);
		config.update(config.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), String.class);
		return (StorageMapping<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * A {@link ReactFieldControlProvider} recording the {@link FieldSpec#getOwner() owner} it is
	 * asked for a control with.
	 */
	public static class OwnerRecorder implements ReactFieldControlProvider {

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			_recordedOwner = field.getOwner();
			return new ReactTextControl(context, "");
		}

	}

	/**
	 * Test suite requiring the {@link ColumnProviderService} and the {@link AttributeSettings} the
	 * description of a field consults, and the {@link ThemeFactory} for the icons of a cell.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestFieldOwner.class,
				ColumnProviderService.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
