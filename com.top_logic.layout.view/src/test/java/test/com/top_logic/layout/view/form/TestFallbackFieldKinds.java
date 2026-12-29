/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.kbbased.storage.mappings.BooleanMapping;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactDatePickerControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactNumberInputControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.state.CheckboxState;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.FormFieldState;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.AttributeModeTracker;
import com.top_logic.layout.view.form.FallbackPlaceholder;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.TLDynamicVisibility;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.providers.OptionsByExpression;
import com.top_logic.model.util.Pointer;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * Tests {@link FallbackPlaceholder} for the kinds of input other than a text field: the inherited
 * value is shown while the field holds no explicit value, follows the attribute it is read from,
 * an entered value is kept explicitly, and the reset of the field container removes it again.
 *
 * <p>
 * Each attribute {@code x} with a fallback keeps its explicit value in {@code customX} and takes
 * its fallback from {@code defaultX}, a stored attribute edited in the same form.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestFallbackFieldKinds extends AbstractTicketFormTest {

	private static final String STAGE = "stage";

	private static final String STAGES = "stages";

	private static final String PARENT = "parent";

	private static final String COUNT = "count";

	private static final String DUE = "due";

	/** A boolean attribute storing its explicit value as tristate. */
	private static final String URGENT = "urgent";

	/** A boolean attribute storing its explicit value as boolean, which is never empty. */
	private static final String ARCHIVED = "archived";

	/**
	 * A boolean attribute of a more general type, which stores its explicit value as boolean. The type
	 * of the ticket overrides the storage attribute as tristate.
	 */
	private static final String PINNED = "pinned";

	/**
	 * A text attribute of a more general type. The type of the ticket overrides the storage attribute
	 * with an attribute that has a fallback itself.
	 */
	private static final String NOTE = "note";

	/** An attribute keeping its explicit value in {@link #SECOND}. */
	private static final String FIRST = "first";

	/** An attribute keeping its explicit value in {@link #FIRST}. */
	private static final String SECOND = "second";

	/** Name of the property {@link TLDynamicVisibility#getModeSelector()}. */
	private static final String MODE_SELECTOR = "mode-selector";

	private static final String CUSTOM = "custom";

	private static final String DEFAULT = "default";

	/** The options expression offering nothing. */
	private static final String NO_OPTIONS = "x -> []";

	private static final String CSS_EXPLICIT = "tl-info";

	private static final String CSS_FALLBACK = "tl-debug";

	private TLEnumeration _stageType;

	private TLClassifier _open;

	private TLClassifier _closed;

	@Override
	protected void addAttributes(TLModule module, TLPrimitive text) {
		try {
			_stageType = TLModelUtil.addEnumeration(module, "Stage");
			_open = TLModelUtil.addClassifier(_stageType, "open");
			_closed = TLModelUtil.addClassifier(_stageType, "closed");
			addWithFallback(STAGE, _stageType, false);
			addWithFallback(STAGES, _stageType, true);
			addWithFallback(PARENT, _ticketType, false);
			// The objects of a type of a transient model are not found by a query; the field offers no
			// options of its own and shows the value it holds.
			_ticketType.getPart(PARENT).setAnnotation(noOptions());
			_ticketType.getPart(fallback(PARENT)).setAnnotation(noOptions());
			addWithFallback(COUNT,
				TLModelUtil.addDatatype(module, module, "Count", Kind.INT, directMapping(Long.class)), false);
			addWithFallback(DUE,
				TLModelUtil.addDatatype(module, module, "Day", Kind.DATE, directMapping(Date.class)), false);
			TLPrimitive flag = TLModelUtil.addDatatype(module, module, "Flag", Kind.BOOLEAN, BooleanMapping.INSTANCE);
			TLPrimitive tristate =
				TLModelUtil.addDatatype(module, module, "Tristate", Kind.TRISTATE, directMapping(Boolean.class));
			addWithFallback(URGENT, flag, tristate, false);
			addWithFallback(ARCHIVED, flag, false);

			TLClass general = TLModelUtil.addClass(module, "General");
			general.setAbstract(true);
			_ticketType.getGeneralizations().add(general);
			addWithFallback(general, PINNED, flag, flag, false);
			general.getPart(custom(PINNED)).setAbstract(true);
			TLModelUtil.addProperty(_ticketType, custom(PINNED), tristate);
			addWithFallback(general, NOTE, text, text, false);
			general.getPart(NOTE).setAnnotation(modeByStorage());
			general.getPart(custom(NOTE)).setAbstract(true);
			addWithFallback(custom(NOTE), text, false);
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * Adds the attribute of the given name with a fallback, its storage attribute and its fallback
	 * attribute, all of the given type.
	 */
	private void addWithFallback(String name, TLType type, boolean multiple) {
		addWithFallback(name, type, type, multiple);
	}

	private void addWithFallback(String name, TLType type, TLType storageType, boolean multiple) {
		addWithFallback(_ticketType, name, type, storageType, multiple);
	}

	/**
	 * Adds to the given owner the attribute of the given name with a fallback and its fallback
	 * attribute, both of the given type, and its storage attribute of the given storage type.
	 */
	private static void addWithFallback(TLClass owner, String name, TLType type, TLType storageType,
			boolean multiple) {
		TLModelUtil.addProperty(owner, custom(name), storageType).setMultiple(multiple);
		TLModelUtil.addProperty(owner, fallback(name), type).setMultiple(multiple);
		TLStructuredTypePart part = TLModelUtil.addProperty(owner, name, type);
		part.setMultiple(multiple);
		part.setAnnotation(fallbackStorage(custom(name), fallback(name)));
		initStorage(part);
	}

	/** Initializes the storage of the given part, which a part of a transient model does not. */
	private static void initStorage(TLStructuredTypePart part) {
		((StorageImplementation) part.getStorageImplementation()).init(part);
	}

	/**
	 * A select of a classifier shows the label of the inherited classifier where it holds none, and
	 * follows a change of it; a chosen classifier is stored explicitly, the reset falls back again.
	 */
	public void testSelect() {
		_ticket.tUpdateByName(fallback(STAGE), _open);
		AttributeFieldControl field = field(STAGE);
		AttributeFieldControl source = field(fallback(STAGE));
		_form.enterEditMode();

		ReactDropdownSelectControl select = (ReactDropdownSelectControl) field.getInnerControl();
		assertEquals(select.formatValue(_open), emptyLabel(field));
		assertNotNull(emptyLabel(field));
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());
		assertNull("Nothing to reset without an explicit value.", resetLabel(field));

		model(source).setValue(List.of(_closed));
		assertEquals("The placeholder follows the inherited classifier.",
			select.formatValue(_closed), emptyLabel(field));

		model(field).setValue(List.of(_open));
		assertEquals(CSS_EXPLICIT, field.getChromeControl().getCssClass());
		assertNotNull("An explicit value is offered to be reset.", resetLabel(field));

		// The classifiers of a transient model cannot be stored, so the edits are checked in the
		// form's buffer.
		assertEquals(_open, _form.getOverlay().tValueByName(custom(STAGE)));

		reset(field);
		assertNull(selection(field));
		assertEquals(select.formatValue(_closed), emptyLabel(field));
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());
		assertNull("The reset leaves no explicit value.", _form.getOverlay().tValueByName(custom(STAGE)));
		assertEquals(_closed, _form.getOverlay().tValueByName(STAGE));
	}

	/**
	 * A select of another object shows the label of the inherited object where it holds none.
	 */
	public void testReferenceSelect() {
		IdentifiedObject epic = newTicket("Epic", "open");
		IdentifiedObject story = newTicket("Story", "open");
		_ticket.tUpdateByName(fallback(PARENT), epic);
		AttributeFieldControl field = field(PARENT);
		AttributeFieldControl source = field(fallback(PARENT));
		_form.enterEditMode();

		ReactFormFieldControl select = (ReactFormFieldControl) field.getInnerControl();
		assertEquals(select.formatValue(epic), emptyLabel(field));

		model(source).setValue(List.of(story));
		assertEquals(select.formatValue(story), emptyLabel(field));

		model(field).setValue(List.of(epic));
		assertEquals(CSS_EXPLICIT, field.getChromeControl().getCssClass());
		reset(field);
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());
		assertEquals(select.formatValue(story), emptyLabel(field));
	}

	/**
	 * A select of several classifiers shows the inherited classifiers while its explicit value is
	 * empty; clearing the selection falls back again.
	 */
	public void testMultiSelect() {
		_ticket.tUpdateByName(fallback(STAGES), List.of(_open, _closed));
		AttributeFieldControl field = field(STAGES);
		_form.enterEditMode();

		ReactFormFieldControl select = (ReactFormFieldControl) field.getInnerControl();
		assertEquals(select.formatValue(_ticket.tValueByName(fallback(STAGES))), emptyLabel(field));
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());

		model(field).setValue(List.of(_closed));
		assertEquals(CSS_EXPLICIT, field.getChromeControl().getCssClass());

		model(field).setValue(List.of());
		assertEquals("An empty selection is no explicit value.", CSS_FALLBACK, field.getChromeControl().getCssClass());
		assertNull(resetLabel(field));

		assertEquals(Set.of(_open, _closed), Set.copyOf((Collection<?>) _form.getOverlay().tValueByName(STAGES)));
	}

	/**
	 * A number field shows the inherited number in the field's format.
	 */
	public void testNumber() {
		_ticket.tUpdateByName(fallback(COUNT), 1200L);
		AttributeFieldControl field = field(COUNT);
		AttributeFieldControl source = field(fallback(COUNT));
		_form.enterEditMode();

		ReactNumberInputControl input = (ReactNumberInputControl) field.getInnerControl();
		assertEquals(input.getFormat().format(1200L), placeholder(field));

		model(source).setValue(7L);
		assertEquals(input.getFormat().format(7L), placeholder(field));

		model(field).setValue(3L);
		reset(field);
		assertNull(model(field).getValue());
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());
	}

	/**
	 * A date field shows the inherited date in the field's format.
	 */
	public void testDate() {
		Date day = new Date(1780000000000L);
		_ticket.tUpdateByName(fallback(DUE), day);
		AttributeFieldControl field = field(DUE);
		_form.enterEditMode();

		ReactDatePickerControl input = (ReactDatePickerControl) field.getInnerControl();
		assertNotNull(placeholder(field));
		assertEquals(input.formatValue(day), placeholder(field));
		assertNull(model(field).getValue());
	}

	/**
	 * A boolean field is tri-state, its third state standing for the inherited value, which it
	 * describes; the reset returns to that state.
	 */
	public void testBoolean() {
		_ticket.tUpdateByName(fallback(URGENT), Boolean.TRUE);
		AttributeFieldControl field = field(URGENT);
		_form.enterEditMode();

		ReactCheckboxControl box = (ReactCheckboxControl) field.getInnerControl();
		assertEquals(Boolean.TRUE, box.scriptingScalarState().get(CheckboxState.TRI_STATE__PROP));
		assertNull(model(field).getValue());
		assertEquals(Resources.getInstance().getString(
			I18NConstants.VALUE_INHERITED__VALUE.fill(MetaLabelProvider.INSTANCE.getLabel(Boolean.TRUE))),
			placeholder(field));

		model(field).setValue(Boolean.FALSE);
		assertEquals(CSS_EXPLICIT, field.getChromeControl().getCssClass());
		assertNotNull(resetLabel(field));

		reset(field);
		assertNull(model(field).getValue());
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());

		_form.executeSave();
		assertNull(_ticket.tValueByName(custom(URGENT)));
		assertEquals(Boolean.TRUE, _ticket.tValueByName(URGENT));

		_form.enterEditMode();
		model(field).setValue(Boolean.FALSE);
		_form.executeSave();
		assertEquals(Boolean.FALSE, _ticket.tValueByName(custom(URGENT)));
		assertEquals(Boolean.FALSE, _ticket.tValueByName(URGENT));

		_form.enterEditMode();
		assertEquals(Boolean.FALSE, model(field).getValue());
		assertNotNull(resetLabel(field));
		reset(field);
		_form.executeSave();
		assertNull(_ticket.tValueByName(custom(URGENT)));
		assertEquals(Boolean.TRUE, _ticket.tValueByName(URGENT));
	}

	/**
	 * The storage attribute as the type of the edited object defines it decides whether a field shows
	 * an inherited value.
	 */
	public void testBooleanStorageOfType() {
		_ticket.tUpdateByName(fallback(PINNED), Boolean.TRUE);
		AttributeFieldControl field = field(PINNED);
		_form.enterEditMode();

		ReactCheckboxControl box = (ReactCheckboxControl) field.getInnerControl();
		assertEquals(Boolean.TRUE, box.scriptingScalarState().get(CheckboxState.TRI_STATE__PROP));
		assertNull(model(field).getValue());
		assertNotNull(placeholder(field));
		assertEquals(CSS_FALLBACK, field.getChromeControl().getCssClass());

		model(field).setValue(Boolean.FALSE);
		assertEquals(CSS_EXPLICIT, field.getChromeControl().getCssClass());
		reset(field);
		assertNull(model(field).getValue());

		_form.executeSave();
		assertEquals(Boolean.TRUE, _ticket.tValueByName(PINNED));
	}

	/**
	 * An overlay buffers an explicit value where the storage attribute of the type of the edited
	 * object keeps it.
	 */
	public void testStorageAttributeWithFallback() {
		_ticket.tUpdateByName(fallback(NOTE), "inherited");
		TLStructuredTypePart note = _ticketType.getPart(NOTE);
		TLObjectOverlay overlay = TLObjectOverlay.newOverlay(_ticket);
		List<String> changes = new ArrayList<>();
		overlay.addValueChangeListener((source, part, oldValue, newValue) -> changes.add(part.getName()));
		assertEquals("inherited", overlay.tValue(note));

		overlay.tUpdate(note, "own");
		assertEquals("own", overlay.tValue(note));
		assertTrue(overlay.isChanged(note));
		assertEquals(Set.of(custom(custom(NOTE)), custom(NOTE), NOTE), Set.copyOf(changes));

		overlay.revert(note);
		assertEquals("inherited", overlay.tValue(note));
		assertFalse(overlay.isChanged(note));
		assertFalse(overlay.isDirty());

		overlay.tUpdate(note, "own");
		overlay.apply();
		assertEquals("own", _ticket.tValue(note));
		assertEquals("own", _ticket.tValueByName(custom(custom(NOTE))));
	}

	/**
	 * An attribute with fallback is modified while its explicit value differs from the one of the
	 * edited object.
	 */
	public void testModified() {
		_ticket.tUpdateByName(fallback(COUNT), 1200L);
		_ticket.tUpdateByName(custom(COUNT), 3L);
		checkModified(COUNT, custom(COUNT), 3L, 7L);
	}

	/**
	 * Like {@link #testModified()} for an attribute whose storage attribute has a fallback itself.
	 */
	public void testModifiedStorageAttributeWithFallback() {
		_ticket.tUpdateByName(fallback(NOTE), "inherited");
		_ticket.tUpdateByName(custom(custom(NOTE)), "own");
		checkModified(NOTE, custom(custom(NOTE)), "own", "other");
	}

	private void checkModified(String attribute, String storageAttribute, Object stored, Object entered) {
		TLStructuredTypePart part = _ticketType.getPart(attribute);
		TLStructuredTypePart storage = _ticketType.getPart(storageAttribute);
		TLObjectOverlay overlay = TLObjectOverlay.newOverlay(_ticket);
		assertFalse(overlay.isModified(part));

		overlay.tUpdate(part, entered);
		assertTrue(overlay.isModified(part));
		assertTrue(overlay.isModified(storage));

		overlay.tUpdate(part, stored);
		assertTrue("The value is buffered.", overlay.isChanged(part));
		assertFalse("The original value is no modification.", overlay.isModified(part));

		overlay.tUpdate(part, null);
		assertTrue("Without explicit value, the fallback applies.", overlay.isModified(part));

		overlay.revert(part);
		assertFalse(overlay.isModified(part));
	}

	/**
	 * An input in a field does not change the mode of the field, also where the mode depends on the
	 * storage attribute of its storage attribute.
	 */
	public void testOwnInputInStorageAttributeWithFallback() {
		_form.enterEditMode();
		TLObjectOverlay overlay = _form.getOverlay();
		AtomicInteger notified = new AtomicInteger();
		AttributeModeTracker tracker = new AttributeModeTracker(_form, notified::incrementAndGet);
		tracker.attach(_ticketType.getPart(NOTE));
		tracker.computeMode(overlay, true, false);

		overlay.tUpdateByName(NOTE, "own");
		assertEquals(0, notified.get());

		overlay.tUpdateByName(TITLE, "other");
		assertEquals("The mode depends on the title.", 1, notified.get());
		tracker.detach();
	}

	/**
	 * Attributes storing their explicit values in each other do not keep an overlay from announcing
	 * the changes of the other attributes.
	 */
	public void testStorageAttributesReferringToEachOther() {
		TLStructuredTypePart first = addStoredIn(FIRST, SECOND);
		TLStructuredTypePart second = addStoredIn(SECOND, FIRST);
		initStorage(first);
		initStorage(second);
		TLObjectOverlay overlay = TLObjectOverlay.newOverlay(_ticket);
		List<String> changes = new ArrayList<>();
		overlay.addValueChangeListener((source, part, oldValue, newValue) -> changes.add(part.getName()));

		overlay.tUpdateByName(TITLE, "other");
		assertEquals(List.of(TITLE), changes);
	}

	/** Adds a text attribute with a fallback that keeps its explicit value in the given attribute. */
	private TLStructuredTypePart addStoredIn(String name, String storageAttribute) {
		TLStructuredTypePart result =
			TLModelUtil.addProperty(_ticketType, name, _ticketType.getPart(TITLE).getType());
		result.setAnnotation(fallbackStorage(storageAttribute, STATUS));
		return result;
	}

	/**
	 * A boolean attribute with a boolean storage has an explicit value in each stored object. Its
	 * field is a plain checkbox that shows no inherited value and offers no reset.
	 */
	public void testBooleanStorageNeverEmpty() {
		_ticket.tUpdateByName(fallback(ARCHIVED), Boolean.TRUE);
		_ticket.tUpdateByName(custom(ARCHIVED), Boolean.FALSE);
		AttributeFieldControl field = field(ARCHIVED);
		_form.enterEditMode();

		ReactCheckboxControl box = (ReactCheckboxControl) field.getInnerControl();
		assertNotSame(Boolean.TRUE, box.scriptingScalarState().get(CheckboxState.TRI_STATE__PROP));
		assertEquals(Boolean.FALSE, model(field).getValue());
		assertNull(placeholder(field));
		assertNull(resetLabel(field));
		assertEquals(CSS_EXPLICIT, field.getChromeControl().getCssClass());

		model(field).setValue(Boolean.TRUE);
		assertNull(resetLabel(field));

		_form.executeSave();
		assertEquals(Boolean.TRUE, _ticket.tValueByName(custom(ARCHIVED)));
		assertEquals(Boolean.TRUE, _ticket.tValueByName(ARCHIVED));
	}

	/**
	 * In a form, the value of a boolean attribute with a boolean storage is the value that is going to
	 * be stored, also while nothing is entered: the fallback never applies to the stored object.
	 */
	public void testValueOfStorageNeverEmpty() {
		_ticket.tUpdateByName(fallback(ARCHIVED), Boolean.TRUE);
		_ticket.tUpdateByName(fallback(URGENT), Boolean.TRUE);
		AttributeFieldControl field = field(ARCHIVED);
		_form.enterEditMode();
		assertEquals(Boolean.FALSE, _form.getOverlay().tValueByName(ARCHIVED));
		assertEquals(Boolean.TRUE, _form.getOverlay().tValueByName(URGENT));

		model(field).setValue(Boolean.TRUE);
		assertEquals(Boolean.TRUE, _form.getOverlay().tValueByName(ARCHIVED));
		model(field).setValue(null);
		assertEquals(Boolean.FALSE, _form.getOverlay().tValueByName(ARCHIVED));
	}

	private static String custom(String name) {
		return CUSTOM + Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}

	private static String fallback(String name) {
		return DEFAULT + Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}

	private static Object placeholder(AttributeFieldControl field) {
		return field.getInnerControl().scriptingScalarState().get(FieldState.PLACEHOLDER__PROP);
	}

	private static Object emptyLabel(AttributeFieldControl field) {
		return field.getInnerControl().scriptingScalarState().get(DropdownSelectState.EMPTY_OPTION_LABEL__PROP);
	}

	private static Object resetLabel(AttributeFieldControl field) {
		return field.getChromeControl().scriptingScalarState().get(FormFieldState.RESET_LABEL__PROP);
	}

	private static Object selection(AttributeFieldControl field) {
		return model(field).getValue();
	}

	private static void reset(AttributeFieldControl field) {
		field.getChromeControl().executeCommand(ReactFormFieldChromeControl.RESET_COMMAND, Map.of());
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static TLOptions noOptions() throws ConfigurationException {
		OptionsByExpression.Config<?> generator = TypedConfiguration.newConfigItem(OptionsByExpression.Config.class);
		generator.update(generator.descriptor().getProperty(OptionsByExpression.Config.FUNCTION),
			ExprFormat.INSTANCE.getValue(OptionsByExpression.Config.FUNCTION, NO_OPTIONS));
		TLOptions result = TypedConfiguration.newConfigItem(TLOptions.class);
		result.setGenerator((PolymorphicConfiguration) generator);
		return result;
	}

	private static TLDynamicVisibility modeByStorage() {
		TLDynamicVisibility annotation = TypedConfiguration.newConfigItem(TLDynamicVisibility.class);
		annotation.update(annotation.descriptor().getProperty(MODE_SELECTOR),
			TypedConfiguration.newConfigItem(ModeByStorage.Config.class));
		return annotation;
	}

	/**
	 * {@link ModeSelector} depending on the attribute that finally stores the explicit value of
	 * {@link #NOTE}, and on the title.
	 */
	public static class ModeByStorage extends AbstractConfiguredInstance<ModeByStorage.Config<?>>
			implements ModeSelector {

		/**
		 * Configuration options for {@link ModeByStorage}.
		 */
		public interface Config<I extends ModeByStorage> extends PolymorphicConfiguration<I> {
			// No options.
		}

		/**
		 * Creates a {@link ModeByStorage} from configuration.
		 */
		public ModeByStorage(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public FormVisibility getMode(TLObject object, TLStructuredTypePart attribute, boolean editMode) {
			return FormVisibility.EDITABLE;
		}

		@Override
		public void traceDependencies(TLObject object, TLStructuredTypePart attribute, boolean editMode,
				Sink<Pointer> trace, OverlayLookup overlays) {
			trace.add(Pointer.create(object, object.tType().getPart(custom(custom(NOTE)))));
			trace.add(Pointer.create(object, object.tType().getPart(TITLE)));
		}
	}

	/**
	 * Runs the test in the system context: an options expression is compiled against the
	 * application model, which reads the knowledge base.
	 */
	@Override
	protected void runTest() throws Throwable {
		ThreadContext.<Void, Throwable, RuntimeException> inSystemContext(TestFallbackFieldKinds.class,
			() -> {
				super.runTest();
				return null;
			});
	}

	private static TLStorage fallbackStorage(String storageAttribute, String fallbackAttribute) {
		AttributeWithFallbackStorage.Config<?> storageConfig =
			TypedConfiguration.newConfigItem(AttributeWithFallbackStorage.Config.class);
		storageConfig.update(storageConfig.descriptor().getProperty(AttributeWithFallbackStorage.Config.STORAGE_ATTRIBUTE),
			storageAttribute);
		storageConfig.update(storageConfig.descriptor().getProperty(AttributeWithFallbackStorage.Config.FALLBACK_ATTRIBUTE),
			fallbackAttribute);

		TLStorage annotation = TypedConfiguration.newConfigItem(TLStorage.class);
		annotation.setImplementation(storageConfig);
		return annotation;
	}

	/**
	 * Test suite requiring a knowledge base for the save, and the {@link FieldControlService}
	 * building the inputs of the fields.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestFallbackFieldKinds.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE));
	}
}
