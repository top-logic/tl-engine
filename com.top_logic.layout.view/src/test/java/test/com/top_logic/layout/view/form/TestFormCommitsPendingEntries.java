/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.locking.handler.NoTokenHandling;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.element.config.ModuleConfig;
import com.top_logic.element.meta.kbbased.storage.mappings.DirectMapping;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AnnotationsFieldControlProvider;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormParticipant;
import com.top_logic.layout.react.control.form.PendingInput;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.TLModuleDisplayGroup;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientTLObjectImpl;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests that saving a {@link FormControl} first confirms the entries a configuration list editor
 * in one of its fields holds unconfirmed, see {@link FormParticipant#commitPendingInput()} and
 * {@link PendingInput}.
 *
 * <p>
 * The field is edited by the annotation editor of the model editor
 * ({@link AnnotationsFieldControlProvider}), where an annotation added with "+" stays pending until
 * it is confirmed.
 * </p>
 */
public class TestFormCommitsPendingEntries extends BasicTestCase {

	/** Name of the attribute holding the edited annotations. */
	private static final String ANNOTATIONS = "annotations";

	/** Label of the button confirming a pending entry. */
	private static String confirmLabel() {
		return Resources.getInstance().getString(com.top_logic.layout.configedit.I18NConstants.CONFIRM_ENTRY);
	}

	private ReactContext _context;

	private TLObject _object;

	private FormControl _form;

	private AttributeFieldControl _field;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		TLModelImpl model = new TLModelImpl();
		TLModule module = TLModelUtil.addModule(model, "test.formCommitsPendingEntries");
		TLPrimitive annotationType =
			TLModelUtil.addDatatype(module, module, "Annotation", Kind.CUSTOM, directMapping(Object.class));
		TLClass type = TLModelUtil.addClass(module, "Annotated");
		TLProperty annotations = TLModelUtil.addProperty(type, ANNOTATIONS, annotationType);
		annotations.setMultiple(true);
		annotations.setOrdered(true);

		_object = new TransientTLObjectImpl(type, null) {
			// Accessible constructor.
		};

		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		_form = new FormControl(_context, _object, "no model", NoTokenHandling.INSTANCE);
		_form.setModelScope(new NoScope());

		PolymorphicConfiguration<? extends ReactFieldControlProvider> control =
			TypedConfiguration.createConfigItemForImplementationClass(ModuleAnnotations.class);
		_field = new AttributeFieldControl(_context, _form, _form, ANNOTATIONS, null, false, null, null, control);
		_field.createChromeControl();
		_form.attach();
	}

	@Override
	protected void tearDown() throws Exception {
		_field = null;
		_form = null;
		_object = null;
		_context = null;

		super.tearDown();
	}

	/**
	 * An entry added but not confirmed is saved with the form, as if it had been confirmed.
	 */
	public void testUnconfirmedEntryIsSaved() {
		_form.enterEditMode();
		addEntry();
		fillMandatoryValues();
		assertNotNull("The new entry must be pending.", button(confirmLabel()));
		assertTrue("A pending entry is not yet part of the value.", storedAnnotations().isEmpty());

		_form.revealAllValidation();
		assertFalse("A pending entry alone must not make the form look invalid: Save confirms it.",
			_form.hasVisibleErrors());

		_form.executeSave();

		assertFalse("The save must have gone through.", _form.isEditMode());
		assertEquals("The pending entry must have been saved.", 1, storedAnnotations().size());
	}

	/**
	 * A type an annotation already has, pending or confirmed, is not offered for a new one: the
	 * annotations are keyed by their type, so its entry could never be confirmed.
	 */
	public void testATypeInUseIsNotOfferedAgain() {
		_form.enterEditMode();
		addEntry(TLModuleDisplayGroup.class);
		assertFalse("A pending entry's type is not offered again.", offeredTypes().contains(TLModuleDisplayGroup.class));
		assertFalse("Other types are still offered.", offeredTypes().isEmpty());

		fillMandatoryValues();
		click(button(confirmLabel()));
		assertFalse("A confirmed entry's type is not offered again.",
			offeredTypes().contains(TLModuleDisplayGroup.class));

		_form.executeSave();
		assertFalse("The save must have gone through.", _form.isEditMode());
		assertEquals(1, storedAnnotations().size());
	}

	/**
	 * An entry lacking a mandatory value cannot be confirmed - confirming checks the whole entry -
	 * so it stays pending and refuses the save.
	 */
	public void testIncompleteEntryStaysPendingAndRefusesTheSave() {
		_form.enterEditMode();
		addEntry(TLModuleDisplayGroup.class);

		TopLogicException refusal = null;
		try {
			_form.executeSave();
		} catch (TopLogicException ex) {
			refusal = ex;
		}

		assertNotNull("The incomplete entry must refuse the save.", refusal);
		assertEquals(com.top_logic.layout.configedit.I18NConstants.ERROR_ENTRY_NOT_TAKEN__REASON.getKey(),
			refusal.getErrorKey().getKey());
		assertTrue(_form.isEditMode());
		assertNotNull("The entry must still be pending.", button(confirmLabel()));
		assertTrue("A pending entry is not part of the field's value.", fieldValue().isEmpty());
		assertTrue("Nothing must have been stored.", storedAnnotations().isEmpty());
	}

	/**
	 * Taking the first type offered for each new entry never leads into a duplicate: only types the
	 * list does not use yet are offered.
	 */
	public void testNewEntriesAreOfferedUnusedTypes() {
		_form.enterEditMode();
		addEntry();
		fillMandatoryValues();
		click(button(confirmLabel()));
		addEntry();
		fillMandatoryValues();

		_form.executeSave();

		assertFalse(_form.isEditMode());
		Collection<?> stored = storedAnnotations();
		assertEquals(2, stored.size());
		List<Class<?>> types = new ArrayList<>();
		for (Object annotation : stored) {
			types.add(((ConfigurationItem) annotation).descriptor().getConfigurationInterface());
		}
		assertFalse("The two annotations must be of different types: " + types,
			types.get(0) == types.get(1));
	}

	/**
	 * Without an unconfirmed entry, saving behaves as before: an untouched form is left without
	 * storing anything.
	 */
	public void testNoPendingEntry() {
		_form.enterEditMode();

		_form.executeSave();

		assertFalse(_form.isEditMode());
		assertTrue(storedAnnotations().isEmpty());
	}

	/**
	 * A confirmed entry is saved as it always was.
	 */
	public void testConfirmedEntryIsSaved() {
		_form.enterEditMode();
		addEntry();
		fillMandatoryValues();
		click(button(confirmLabel()));
		assertNull("Nothing is pending anymore.", button(confirmLabel()));

		_form.executeSave();

		assertFalse(_form.isEditMode());
		assertEquals(1, storedAnnotations().size());
	}

	private Collection<?> storedAnnotations() {
		return (Collection<?>) _object.tValueByName(ANNOTATIONS);
	}

	/** What the form buffers for the attribute, not yet stored. */
	private Collection<?> fieldValue() {
		return (Collection<?>) _form.getOverlay().tValueByName(ANNOTATIONS);
	}

	/** Fills every empty mandatory text value of the edited annotations. */
	private void fillMandatoryValues() {
		fillMandatoryValues(_field.getInnerControl());
	}

	/**
	 * Fills every empty mandatory text field below the given control, as a user completing the new
	 * entries would.
	 */
	static void fillMandatoryValues(ReactControl control) {
		if (control instanceof ReactFormFieldControl input
			&& input.getFieldModel() instanceof ConfigFieldModel field
			&& field.getProperty().isMandatory()
			&& field.getProperty().getType() == String.class
			&& StringServices.isEmpty(field.getValue())) {
			field.setValue("filled");
		}
		for (ReactControl child : control.displayedChildren()) {
			fillMandatoryValues(child);
		}
	}

	/** The button offering the types of annotation to add. */
	private ReactDropdownSelectControl chooser() {
		ReactDropdownSelectControl result = findChooser(_field.getInnerControl());
		assertNotNull("The types to add must be offered.", result);
		return result;
	}

	private static ReactDropdownSelectControl findChooser(ReactControl control) {
		if (ConfigTypeChoice.CHOOSE_BUTTON_NAME.equals(control.scriptingName())) {
			return (ReactDropdownSelectControl) control;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactDropdownSelectControl found = findChooser(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** The types offered for a new annotation. */
	private List<?> offeredTypes() {
		return ((SelectFieldModel) chooser().getFieldModel()).getOptions();
	}

	/** Adds an annotation of the first type offered. */
	private void addEntry() {
		addEntry(offeredTypes().get(0));
	}

	/** Adds an annotation of the given type, as the user picks it in the list of types. */
	private void addEntry(Object type) {
		ReactDropdownSelectControl chooser = chooser();
		chooser.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());
		String id = chooser.objectIdentities().idOf(type);
		assertNotNull("Not offered: " + type, id);
		chooser.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, List.of(id)));
	}

	private static void click(ReactButtonControl button) {
		assertNotNull(button);
		button.executeCommand("click", Collections.emptyMap());
	}

	private ReactButtonControl button(String label) {
		return find(_field.getInnerControl(), label);
	}

	/** The first button below the given control with the given label. */
	private static ReactButtonControl find(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button) {
			String buttonLabel = String.valueOf(button.scriptingScalarState().get("label"));
			if (buttonLabel.equals(label)) {
				return button;
			}
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = find(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * A mapping storing the values as they are.
	 */
	private static StorageMapping<?> directMapping(Class<?> applicationType) throws ConfigurationException {
		PolymorphicConfiguration<?> config =
			TypedConfiguration.createConfigItemForImplementationClass(DirectMapping.class);
		config.update(config.descriptor().getProperty(DirectMapping.Config.APPLICATION_TYPE), applicationType);
		return (StorageMapping<?>) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/**
	 * Edits the field as the annotations of a module, with the editor of
	 * {@link AnnotationsFieldControlProvider}.
	 */
	public static class ModuleAnnotations implements ReactFieldControlProvider {

		@Override
		public boolean editsCollections() {
			return true;
		}

		@Override
		public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
			return AnnotationsFieldControlProvider.createControl(context, model,
				() -> TypedConfiguration.newConfigItem(ModuleConfig.class));
		}
	}

	/**
	 * {@link ModelScope} that delivers no changes.
	 */
	private static class NoScope implements ModelScope {

		@Override
		public Registration addModelListener(ModelListener listener) {
			return Registration.onDispose(() -> removeModelListener(listener));
		}

		@Override
		public Registration addModelListener(TLStructuredType type, ModelListener listener) {
			return Registration.onDispose(() -> removeModelListener(type, listener));
		}

		@Override
		public Registration addModelListener(TLObject object, ModelListener listener) {
			return Registration.onDispose(() -> removeModelListener(object, listener));
		}

		@Deprecated
		@Override
		public boolean removeModelListener(ModelListener listener) {
			return true;
		}

		@Deprecated
		@Override
		public boolean removeModelListener(TLStructuredType type, ModelListener listener) {
			return true;
		}

		@Deprecated
		@Override
		public boolean removeModelListener(TLObject object, ModelListener listener) {
			return true;
		}
	}

	/**
	 * Suite with the services the form builds its field and the configuration editor its entries
	 * with.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFormCommitsPendingEntries.class,
			ServiceTestSetup.createStarterFactoryForModules(
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ModelService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE, FieldControlService.Module.INSTANCE));
	}
}
