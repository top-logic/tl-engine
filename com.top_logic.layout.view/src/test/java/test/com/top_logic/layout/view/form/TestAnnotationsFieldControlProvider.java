/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.configedit.ConfigTypeChoice;
import com.top_logic.layout.configedit.PolymorphicOptions;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnType;
import com.top_logic.model.TLType;
import com.top_logic.model.config.annotation.MainProperties;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.element.config.AttributeConfig;
import com.top_logic.element.config.ClassConfig;
import com.top_logic.element.config.SingletonConfig;
import com.top_logic.element.config.annotation.TLSingletons;
import com.top_logic.element.config.annotation.TLVisibleColumns;
import com.top_logic.element.config.ModuleConfig;
import com.top_logic.element.config.ReferenceConfig;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.form.AnnotationsFieldControlProvider;
import com.top_logic.layout.configedit.I18NConstants;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;
import com.top_logic.element.layout.meta.TLEnumerationFormBuilder;
import com.top_logic.element.layout.meta.TLModuleFormBuilder;
import com.top_logic.element.layout.meta.TLPropertyFormBuilder;
import com.top_logic.element.layout.meta.TLReferenceFormBuilder;
import com.top_logic.element.layout.meta.TLStructuredTypeFormBuilder;
import com.top_logic.element.layout.meta.TLStructuredTypePartFormBuilder;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLModuleDisplayGroup;
import com.top_logic.model.config.TLModuleAnnotation;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.config.FullQualifiedName;
import com.top_logic.model.config.TypeRef;
import com.top_logic.model.config.EnumConfig;
import com.top_logic.model.config.JavaPackage;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link AnnotationsFieldControlProvider} - the annotations of a model element, edited in
 * a container built for them.
 */
public class TestAnnotationsFieldControlProvider extends BasicTestCase {

	/** The type whose annotations are displayed, a real model element with an annotation of its own. */
	private static final String NAMED_PART = "tl.model:TLNamedPart";

	/** The name of the property {@link TLVisibleColumns#getVisibleColumns()}, which declares none. */
	private static final String VISIBLE_COLUMNS_PROPERTY = "visible-columns";

	/** The attribute holding the annotations of a model element. */
	private static final String ANNOTATIONS_ATTRIBUTE = "tl.model:TLModelPart#annotations";

	private ReactContext _context;

	/** The dialogs opened in {@link #_context}. */
	private RecordingDialogManager _dialogs;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		_dialogs = new RecordingDialogManager();
		queue.setDialogManager(_dialogs);
		_context = new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test"));
	}

	/** One concrete module annotation to edit - the base interface cannot be instantiated. */
	private static TLModuleAnnotation someAnnotation() {
		return TypedConfiguration.newConfigItem(JavaPackage.class);
	}

	private ModuleConfig container() {
		return TypedConfiguration.newConfigItem(ModuleConfig.class);
	}

	/** The text of the given key in the default locale, as a button shows it. */
	private static String label(ResKey key) {
		return Resources.getInstance().getString(key);
	}

	/** The first button anywhere below the given control carrying the given label. */
	private ReactButtonControl buttonLabelled(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button
			&& label.equals(button.scriptingScalarState().get("label"))) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = buttonLabelled(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** The button offering the types of annotation to add. */
	private static ReactDropdownSelectControl addButton(ReactControl editor) {
		for (ReactControl child : editor.displayedChildren()) {
			if (ConfigTypeChoice.CHOOSE_BUTTON_NAME.equals(child.scriptingName())) {
				return (ReactDropdownSelectControl) child;
			}
			ReactDropdownSelectControl found = addButton(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/**
	 * Picks the first type the given button offers, as the client does: it opens the list and
	 * sends the id of the option as the new value.
	 */
	static void pickFirst(ReactDropdownSelectControl add) {
		add.executeClientCommand(ReactDropdownSelectControl.CMD_LOAD_OPTIONS, Collections.emptyMap());
		Object first = ((SelectFieldModel) add.getFieldModel()).getOptions().get(0);
		add.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, List.of(add.objectIdentities().idOf(first))));
	}

	/**
	 * The admissible annotation types come from the container's own property, so the "+" has
	 * something to create - {@link TLAnnotation} itself could never be instantiated.
	 */
	public void testTheContainerSuppliesTheAdmissibleTypes() {
		ModuleConfig container = container();
		FieldModel model = new AbstractFieldModel(new ArrayList<>());

		ReactControl editor = AnnotationsFieldControlProvider.createControl(_context, model, () -> container);
		ReactDropdownSelectControl add = addButton(editor);
		assertNotNull("An annotation list must offer a way to add one.", add);

		// Without options this would ask the collection for an element of its declared type, which
		// is the abstract TLModuleAnnotation - nothing TypedConfiguration can instantiate.
		TopLogicException result = CommandFailures.outcome(() -> pickFirst(add));

		assertNull("Adding an annotation must not fail: " + result, result);
	}

	/** Nothing is handed to the field while the editor is merely being built. */
	public void testBuildingAloneChangesNothing() {
		List<TLAnnotation> values = new ArrayList<>();
		FieldModel model = new AbstractFieldModel(values);

		AnnotationsFieldControlProvider.createControl(_context, model, this::container);

		assertSame("An untouched form must not look edited.", values, model.getValue());
	}

	/** The container holds copies of what the element has, so the element is left alone. */
	public void testTheAnnotationsAreCopiedIntoTheContainer() {
		TLModuleAnnotation original = someAnnotation();
		List<TLAnnotation> values = new ArrayList<>(List.of(original));
		FieldModel model = new AbstractFieldModel(values);
		ModuleConfig container = container();

		AnnotationsFieldControlProvider.createControl(_context, model, () -> container);

		assertEquals("The container must have taken the annotation over.", 1, container.getAnnotations().size());
		assertNotSame("...as a copy, not as the element's own object.",
			original, container.getAnnotations().iterator().next());
	}

	/**
	 * An annotation whose mandatory value was never filled in must keep the surrounding form from
	 * being saved - the marker on the field is a rule, not decoration.
	 */
	public void testAnIncompleteAnnotationKeepsTheFormFromBeingSaved() {
		TLModuleDisplayGroup incomplete = TypedConfiguration.newConfigItem(TLModuleDisplayGroup.class);
		AbstractFieldModel model = new AbstractFieldModel(new ArrayList<>(List.of(incomplete)));

		AnnotationsFieldControlProvider.createControl(_context, model, this::container);

		// What the surrounding form does before it asks whether it may be saved.
		model.setRevealed(true);
		assertTrue("A mandatory annotation value left empty must be reported at the edited field.",
			model.hasError());
	}

	/** ...and an annotation that is complete leaves the form saveable. */
	public void testACompleteAnnotationLeavesTheFormSaveable() {
		TLModuleDisplayGroup complete = TypedConfiguration.newConfigItem(TLModuleDisplayGroup.class);
		complete.setValue("some.group");
		AbstractFieldModel model = new AbstractFieldModel(new ArrayList<>(List.of(complete)));

		AnnotationsFieldControlProvider.createControl(_context, model, this::container);

		model.setRevealed(true);
		assertFalse("Nothing is wrong with this annotation.", model.hasError());
	}

	/**
	 * Every configuration the provider builds surroundings from can actually be built, and carries
	 * the {@code annotations} property that is then edited.
	 *
	 * <p>
	 * The pairs below are the ones {@code CONTAINERS} names. Restated here because that table is
	 * reached only through a model element, which a unit test has none of - and its entries are
	 * legacy's own {@code EditModel} interfaces, chosen because option functions navigate to them:
	 * an entry that cannot be instantiated, or that turns out not to hold annotations at all, takes
	 * out the whole field with "Error during instantiation", which is exactly the failure this
	 * mapping exists to avoid.
	 * </p>
	 */
	public void testEveryContainerCanBeBuiltAndHoldsAnnotations() {
		assertHoldsAnnotations(TLModuleFormBuilder.EditModel.class);
		assertHoldsAnnotations(EnumConfig.ClassifierConfig.class);
		assertHoldsAnnotations(TLEnumerationFormBuilder.EditModel.class);
		assertHoldsAnnotations(TLStructuredTypeFormBuilder.EditModel.class);
		// For an attribute the annotations sit in the nested part model, not in the form model.
		assertHoldsAnnotations(TLPropertyFormBuilder.PropertyModel.class);
		assertHoldsAnnotations(TLReferenceFormBuilder.ReferenceModel.class);

		// ...and the form model an attribute's annotations hang below must accept that part model.
		TLStructuredTypePartFormBuilder.EditModel formModel =
			TypedConfiguration.newConfigItem(TLStructuredTypePartFormBuilder.EditModel.class);
		formModel.setPartModel(TypedConfiguration.newConfigItem(TLPropertyFormBuilder.PropertyModel.class));
		assertNotNull("The part model must be reachable from the form model.", formModel.getPartModel());
	}

	/**
	 * Every container can also be told where its element sits in the model.
	 *
	 * <p>
	 * Separate from {@link #testEveryContainerCanBeBuiltAndHoldsAnnotations()} because being
	 * buildable says nothing about being writable: an attribute's form model <em>derives</em> both
	 * of these properties from the part model nested in it, and writing one there throws "Derived
	 * property ... cannot be set" - taking down the whole field, which is what a container is built
	 * for in the first place.
	 * </p>
	 */
	public void testEveryContainerCanBeToldWhereItsElementSits() {
		assertFillable(TLModuleFormBuilder.EditModel.class, null);
		assertFillable(EnumConfig.ClassifierConfig.class, null);
		assertFillable(TLEnumerationFormBuilder.EditModel.class, null);
		assertFillable(TLStructuredTypeFormBuilder.EditModel.class, null);
		assertFillable(TLPropertyFormBuilder.EditModel.class, TLPropertyFormBuilder.PropertyModel.class);
		assertFillable(TLReferenceFormBuilder.EditModel.class, TLReferenceFormBuilder.ReferenceModel.class);
	}

	/**
	 * Fills the given container pair the way the provider does, and checks that what an option
	 * function reads is answered afterwards.
	 *
	 * @param partType
	 *        The nested part model holding the annotations, or {@code null} where the form model
	 *        holds them itself.
	 */
	private void assertFillable(Class<? extends ConfigurationItem> formType,
			Class<? extends ConfigurationItem> partType) {
		ConfigurationItem formModel = TypedConfiguration.newConfigItem(formType);
		ConfigurationItem annotations =
			partType == null ? formModel : TypedConfiguration.newConfigItem(partType);
		if (partType != null) {
			((TLStructuredTypePartFormBuilder.EditModel) formModel)
				.setPartModel((TLStructuredTypePartFormBuilder.PartModel) annotations);
		}

		AnnotationsFieldControlProvider.fill(formModel, annotations, "my.module:MyType", "my.module:MyType");

		// Not every container declares these - a module has no qualified name of this shape, and no
		// option function asks it for one. Where a container does declare them, they must answer
		// afterwards, including where the form model only derives them from the part model.
		if (formModel instanceof FullQualifiedName named) {
			assertEquals("The form model must answer what PartNamesOptionProvider asks it for: "
				+ formType.getName(), "my.module:MyType", named.getFullQualifiedName());
		}
		if (formModel instanceof TypeRef typed) {
			assertEquals("...and its target type: " + formType.getName(),
				"my.module:MyType", typed.getTypeSpec());
		}
	}

	private void assertHoldsAnnotations(Class<? extends ConfigurationItem> configType) {
		ConfigurationItem container = TypedConfiguration.newConfigItem(configType);
		assertNotNull("Must be instantiable: " + configType.getName(), container);
		assertNotNull("Must hold annotations: " + configType.getName(),
			container.descriptor().getProperty(AnnotatedConfig.ANNOTATIONS));
	}

	/** An element with no annotations yet starts with an empty container. */
	public void testAnUnannotatedElement() {
		ModuleConfig container = container();

		AnnotationsFieldControlProvider.createControl(_context, new AbstractFieldModel(null), () -> container);

		assertEquals(0, container.getAnnotations().size());
	}

	/**
	 * A value the field is given from elsewhere rebuilds the editor.
	 *
	 * <p>
	 * A field control is not rebuilt when the form is shown a different object - the field model is
	 * rebound instead. An editor that read the annotations once would go on showing the previous
	 * element's.
	 * </p>
	 */
	public void testAValueFromOutsideRebuildsTheEditor() {
		List<ModuleConfig> built = new ArrayList<>();
		FieldModel model = new AbstractFieldModel(new ArrayList<>());

		AnnotationsFieldControlProvider.createControl(_context, model, () -> {
			ModuleConfig fresh = container();
			built.add(fresh);
			return fresh;
		});
		assertEquals("Built once to begin with.", 1, built.size());

		model.setValue(new ArrayList<>(List.of(someAnnotation())));

		assertEquals("The editor must have been built afresh.", 2, built.size());
		assertEquals("...over what the field holds now.", 1, built.get(1).getAnnotations().size());
	}

	/**
	 * What the editor itself writes back must not count as a change from outside.
	 *
	 * <p>
	 * Without that distinction, adding an annotation would hand the field a new value, the field
	 * would report a change, and the editor would rebuild itself out from under the user - losing
	 * the entry just added.
	 * </p>
	 */
	public void testTheEditorsOwnResultDoesNotRebuild() {
		List<ModuleConfig> built = new ArrayList<>();
		FieldModel model = new AbstractFieldModel(new ArrayList<>());

		ReactControl holder = AnnotationsFieldControlProvider.createControl(_context, model, () -> {
			ModuleConfig fresh = container();
			built.add(fresh);
			return fresh;
		});
		ReactDropdownSelectControl add = addButton(holder);
		assertNotNull(add);
		pickFirst(add);

		// A new entry is pending until confirmed, and the container is still empty while it is - so
		// only confirming changes the field's value, which is what could restart the editor.
		ReactButtonControl confirm = buttonLabelled(holder, label(I18NConstants.CONFIRM_ENTRY));
		assertNotNull("A pending entry must offer a Confirm button.", confirm);
		TestFormCommitsPendingEntries.fillMandatoryValues(holder);
		confirm.executeCommand("click", Collections.emptyMap());

		assertEquals("The annotation must have reached the field.",
			1, ((List<?>) model.getValue()).size());
		assertEquals("Its own write-back must not restart it.", 1, built.size());
	}

	/**
	 * Removing the only annotation hands the field the empty list, although the editor is left
	 * without any field that could report the change.
	 */
	public void testRemovingTheLastAnnotationReachesTheField() {
		AbstractFieldModel model = new AbstractFieldModel(new ArrayList<>(List.of(someAnnotation())));

		ReactControl holder = AnnotationsFieldControlProvider.createControl(_context, model, this::container);
		ReactButtonControl remove = buttonLabelled(holder, label(I18NConstants.REMOVE_ENTRY));
		assertNotNull("An annotation must offer a Remove button.", remove);
		remove.executeCommand("click", Collections.emptyMap());

		assertEquals("The removal must have reached the field.", List.of(), model.getValue());
	}

	/**
	 * An annotation whose options reach out of it can be rendered.
	 *
	 * <p>
	 * {@link TLSingletons} holds {@code SingletonConfig}s, whose type is chosen from options built by
	 * a mapping that reads the module's name off the surrounding form model. Without that model - or
	 * with a nameless container - the mapping's constructor fails and the whole field is refused with
	 * "Error during instantiation". This is the case the design warned about: an annotation copied on
	 * its own has nothing to navigate to.
	 * </p>
	 */
	public void testAnAnnotationWhoseOptionsReachOutwards() {
		TLSingletons singletons = TypedConfiguration.newConfigItem(TLSingletons.class);
		// With an entry, as mandatorStructure has: an empty collection builds no field for the
		// entry's type, so nothing would ever ask for the options that need the form model.
		SingletonConfig singleton = TypedConfiguration.newConfigItem(SingletonConfig.class);
		singleton.setName("ROOT");
		singletons.getSingletons().add(singleton);
		List<TLAnnotation> values = new ArrayList<>(List.of(singletons));
		FieldModel model = new AbstractFieldModel(values);
		ModuleConfig container = container();
		container.setName("mandatorStructure");

		ReactControl holder = AnnotationsFieldControlProvider.createControl(_context, model, () -> container);

		assertNotNull(holder);
		assertEquals("The annotation must have been taken over.", 1, container.getAnnotations().size());
	}

	/**
	 * A change of editability rebuilds the editor.
	 *
	 * <p>
	 * {@code AttributeFieldControl} builds the field control first and applies the form's mode
	 * afterwards, so the editor is built while the model still carries its default - editable - and
	 * is told the truth only a moment later. An editor that read the flag once would offer a
	 * read-only form for editing until something else rebuilt it.
	 * </p>
	 */
	public void testEditabilityRebuildsTheEditor() {
		List<ModuleConfig> built = new ArrayList<>();
		AbstractFieldModel model = new AbstractFieldModel(new ArrayList<>());

		AnnotationsFieldControlProvider.createControl(_context, model, () -> {
			ModuleConfig fresh = container();
			built.add(fresh);
			return fresh;
		});
		assertEquals("Built once to begin with.", 1, built.size());

		model.setEditable(false);

		assertEquals("Being told the real mode must build the editor afresh.", 2, built.size());
	}

	/**
	 * The element edited in edit mode is reached through the overlay in front of it.
	 *
	 * <p>
	 * {@code AttributeFieldModel#getObject()} answers "base object or overlay": in view mode the
	 * element itself, in edit mode the overlay buffering the changes. An overlay is no
	 * {@link com.top_logic.model.TLModule}, so asking it directly which container an annotation
	 * needs finds no answer at all - which is what the model editor showed when the panel was
	 * switched to editing.
	 * </p>
	 */
	public void testAnOverlayIsUnwrappedToTheEditedElement() {
		TLObject edited = new TransientObject() {
			// The element behind the overlay; only its identity matters here.
		};
		TLObject overlay = new OverlayDouble(edited);

		assertSame("The overlay must be seen through, not taken for the element.",
			edited, AnnotationsFieldControlProvider.editedObject(overlay));
		assertSame("An element that is no overlay is itself what is edited.",
			edited, AnnotationsFieldControlProvider.editedObject(edited));
	}

	/** A stand-in for the overlay a form puts in front of the object it edits. */
	static class OverlayDouble extends TransientObject implements TLFormObjectBase {

		private final TLObject _edited;

		OverlayDouble(TLObject edited) {
			_edited = edited;
		}

		@Override
		public boolean isCreate() {
			return false;
		}

		@Override
		public TLObject getEditedObject() {
			return _edited;
		}

		// Nothing below is asked for here; only the unwrapping is under test.

		@Override
		public Object defaultValue(TLStructuredTypePart part) {
			return null;
		}

		@Override
		public String getDomain() {
			return null;
		}

		@Override
		public Object getFieldValue(TLStructuredTypePart attribute) {
			return null;
		}

		@Override
		public Object getBaseValue(TLStructuredTypePart attribute) {
			return null;
		}

		@Override
		public FormMember getField(TLStructuredTypePart attribute) {
			return null;
		}
	}

	/**
	 * Every container the provider can build must actually be buildable.
	 *
	 * <p>
	 * One kind working says nothing about the others: they are separate configuration interfaces,
	 * and an abstract one cannot be instantiated at all.
	 * </p>
	 */
	public void testEveryContainerKindCanBeBuilt() {
		for (Class<? extends ConfigurationItem> type : List.of(
			ModuleConfig.class, ClassConfig.class, EnumConfig.class, EnumConfig.ClassifierConfig.class,
			ReferenceConfig.class, AttributeConfig.class)) {
			try {
				ConfigurationItem container = TypedConfiguration.newConfigItem(type);
				assertNotNull(container);
				assertNotNull("A container must carry an annotations property.",
					container.descriptor().getProperty(AnnotatedConfig.ANNOTATIONS));
			} catch (RuntimeException ex) {
				fail("Cannot build the container " + type.getName() + ": " + ex.getMessage());
			}
		}
	}

	/** The annotations are previewed by the names of their kinds, as the editor names its entries. */
	public void testThePreviewNamesTheKindsOfTheAnnotations() {
		AnnotationsFieldControlProvider provider = new AnnotationsFieldControlProvider();
		FieldSpec field = FieldSpec.of(TLAnnotation.class, null);

		assertEquals(PolymorphicOptions.labelFor(JavaPackage.class) + ", "
			+ PolymorphicOptions.labelFor(TLModuleDisplayGroup.class),
			provider.previewText(field, List.of(someAnnotation(), completeDisplayGroup())));
		assertEquals("No annotations, nothing to preview.", "", provider.previewText(field, List.of()));
		assertEquals("", provider.previewText(field, null));
	}

	/** Without annotations there is nothing a dialog could show. */
	public void testNoAnnotationsAreEmpty() {
		AnnotationsFieldControlProvider provider = new AnnotationsFieldControlProvider();
		FieldSpec field = FieldSpec.of(TLAnnotation.class, null);

		assertTrue(provider.isEmpty(field, List.of()));
		assertTrue(provider.isEmpty(field, null));
		assertFalse(provider.isEmpty(field, List.of(someAnnotation())));
	}

	/**
	 * A value displayed without the element holding it gets an editor all the same, in a container
	 * standing for no element in particular.
	 */
	public void testAValueWithoutItsElementIsDisplayed() {
		AbstractFieldModel model = new AbstractFieldModel(new ArrayList<>(List.of(someAnnotation())));
		model.setEditable(false);

		ReactControl editor = new AnnotationsFieldControlProvider()
			.createControl(_context, FieldSpec.of(TLAnnotation.class, null), model);

		assertTrue("The annotation must be shown: " + texts(editor),
			texts(editor).contains(PolymorphicOptions.labelFor(JavaPackage.class)));
	}

	/**
	 * A table cell shows the annotations of a model element by their names, and their full editor,
	 * read-only, in a dialog.
	 */
	public void testACellPreviewsTheAnnotationsAndShowsThemInADialog() {
		ReactCompactFieldControl cell = displayCell(null, List.of(someAnnotation(), completeDisplayGroup()));

		assertEquals(PolymorphicOptions.labelFor(JavaPackage.class) + ", "
			+ PolymorphicOptions.labelFor(TLModuleDisplayGroup.class), cell.getPreviewText());
		assertTrue("Annotations offer a dialog showing them.", cell.isOpenerShown());

		cell.openEditor(_context);

		assertEquals(1, _dialogs._open.size());
		ReactControl dialog = _dialogs._open.peek();
		List<String> texts = texts(dialog);
		assertTrue("The dialog must show the first annotation: " + texts,
			texts.contains(PolymorphicOptions.labelFor(JavaPackage.class)));
		assertTrue("...and the second one: " + texts,
			texts.contains(PolymorphicOptions.labelFor(TLModuleDisplayGroup.class)));
		assertEquals("Both annotations must be shown.", 2, entries(dialog));
		assertNull("A displayed annotation cannot be removed.",
			buttonLabelled(dialog, label(I18NConstants.REMOVE_ENTRY)));
	}

	/** A cell without annotations has nothing to open. */
	public void testACellWithoutAnnotationsOffersNoDialog() {
		ReactCompactFieldControl cell = displayCell(null, List.of());

		assertEquals("", cell.getPreviewText());
		assertFalse("No annotations, nothing to show in a dialog.", cell.isOpenerShown());
	}

	/**
	 * The dialog of a cell shows annotations whose options are computed from the element they
	 * annotate.
	 *
	 * <p>
	 * The default columns of a type are offered from the attributes of the annotated type, which
	 * the option function finds through the form model the annotations are displayed in.
	 * </p>
	 */
	public void testACellShowsAnnotationsWhoseOptionsReachOutwards() {
		TLType owner = TLModelUtil.findType(NAMED_PART);
		MainProperties columns = TypedConfiguration.newConfigItem(MainProperties.class);
		columns.getProperties().add("name");

		ReactCompactFieldControl cell = displayCell(owner, List.of(columns));
		cell.openEditor(_context);

		assertEquals(1, _dialogs._open.size());
		List<String> texts = texts(_dialogs._open.peek());
		assertTrue("The dialog must show the annotation: " + texts,
			texts.contains(PolymorphicOptions.labelFor(MainProperties.class)));
	}

	/**
	 * A cell knowing no element shows annotations whose options are computed from their element
	 * all the same: without the element there are no options, but the values are displayed.
	 */
	public void testACellWithoutElementShowsAnnotationsWhoseOptionsReachOutwards() {
		// Set through the property, as a parsed annotation has it: a value only added to the live
		// collection counts as unset and is not copied along into the editor.
		MainProperties columns = TypedConfiguration.newConfigItem(MainProperties.class);
		columns.update(columns.descriptor().getProperty(MainProperties.PROPERTIES), List.of("name"));
		TLVisibleColumns visible = TypedConfiguration.newConfigItem(TLVisibleColumns.class);
		visible.update(visible.descriptor().getProperty(VISIBLE_COLUMNS_PROPERTY), Set.of("name"));

		ReactCompactFieldControl cell = displayCell(null, List.of(columns, visible));
		cell.openEditor(_context);

		assertEquals(1, _dialogs._open.size());
		ReactControl dialog = _dialogs._open.peek();
		List<String> texts = texts(dialog);
		assertTrue("The dialog must show the default columns: " + texts,
			texts.contains(PolymorphicOptions.labelFor(MainProperties.class)));
		assertTrue("...and the visible columns: " + texts,
			texts.contains(PolymorphicOptions.labelFor(TLVisibleColumns.class)));
		assertEquals("Both annotations must be shown.", 2, entries(dialog));
		assertTrue("The chosen column must still be displayed: " + texts, texts.contains("name"));
	}

	/**
	 * An editable cell previews the annotations as well, and its dialog edits them around the
	 * element of the row, although the dialog edits a copy of the value.
	 */
	public void testAnEditableCellEditsTheAnnotationsInADialog() {
		TLType owner = TLModelUtil.findType(NAMED_PART);
		AttributeFieldModel model = new AttributeFieldModel(owner, annotationsPart());

		ReactControl control = FieldControlService.getInstance().createCellControl(_context, annotationsPart(), model);

		assertTrue("Annotations need more room than a cell offers: " + control.getClass().getName(),
			control instanceof ReactCompactFieldControl);
		ReactCompactFieldControl cell = (ReactCompactFieldControl) control;
		assertTrue("The preview must name the default columns of the type: " + cell.getPreviewText(),
			cell.getPreviewText().contains(PolymorphicOptions.labelFor(MainProperties.class)));

		cell.openEditor(_context);

		assertEquals(1, _dialogs._open.size());
		ReactControl dialog = _dialogs._open.peek();
		assertTrue("The dialog must show the annotation: " + texts(dialog),
			texts(dialog).contains(PolymorphicOptions.labelFor(MainProperties.class)));
		assertNotNull("The dialog edits the annotations.",
			buttonLabelled(dialog, label(I18NConstants.REMOVE_ENTRY)));
	}

	/** The form field at the model element itself shows the editor directly, not a preview. */
	public void testTheFormFieldAtTheElementShowsTheEditor() {
		TLType owner = TLModelUtil.findType(NAMED_PART);
		AttributeFieldModel model = new AttributeFieldModel(owner, annotationsPart());
		model.setEditable(false);

		ReactControl control = FieldControlService.getInstance().createFieldControl(_context, annotationsPart(), model);

		assertFalse("A form has the room for the editor.", control instanceof ReactCompactFieldControl);
		assertTrue("The editor must show the annotation of the element: " + texts(control),
			texts(control).contains(PolymorphicOptions.labelFor(MainProperties.class)));
	}

	/**
	 * The control displaying the given annotations in a table cell of the column showing the
	 * annotations of model elements.
	 *
	 * @param owner
	 *        The element the annotations belong to, {@code null} for none.
	 */
	private ReactCompactFieldControl displayCell(Object owner, List<? extends TLAnnotation> annotations) {
		ReactControl control = FieldControlService.getInstance()
			.createDisplayControl(_context, ColumnType.of(annotationsPart()), owner, new ArrayList<>(annotations));
		assertTrue("Annotations need more room than a cell offers: " + control.getClass().getName(),
			control instanceof ReactCompactFieldControl);
		return (ReactCompactFieldControl) control;
	}

	private static TLStructuredTypePart annotationsPart() {
		return (TLStructuredTypePart) TLModelUtil.resolveModelPart(ANNOTATIONS_ATTRIBUTE);
	}

	private static TLModuleDisplayGroup completeDisplayGroup() {
		TLModuleDisplayGroup result = TypedConfiguration.newConfigItem(TLModuleDisplayGroup.class);
		result.setValue("some.group");
		return result;
	}

	/**
	 * The texts displayed anywhere below the given control: the texts shown as such, and the labels
	 * of the chosen options - an entry whose kind may be chosen among several names it in its type
	 * selector rather than by a text.
	 */
	private static List<String> texts(ReactControl control) {
		List<String> result = new ArrayList<>();
		collectTexts(control, result);
		return result;
	}

	private static void collectTexts(ReactControl control, List<String> result) {
		if (control instanceof ReactTextControl text) {
			result.add(text.getText());
		}
		if (control.scriptingScalarState().get("value") instanceof List<?> chosen) {
			for (Object option : chosen) {
				if (option instanceof Map<?, ?> map && map.get("label") instanceof String label) {
					result.add(label);
				}
			}
		}
		for (ReactControl child : control.displayedChildren()) {
			collectTexts(child, result);
		}
	}

	/** The number of annotations the given editor shows, one group each. */
	private static int entries(ReactControl control) {
		if (control instanceof ReactFormGroupControl) {
			return 1;
		}
		int result = 0;
		for (ReactControl child : control.displayedChildren()) {
			result += entries(child);
		}
		return result;
	}

	/**
	 * A {@link DialogManager} holding a stack of open dialogs.
	 */
	private static final class RecordingDialogManager implements DialogManager {

		final Deque<ReactControl> _open = new ArrayDeque<>();

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_open.push(child);
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			_open.pop();
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			// Not used.
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}
	}

	/**
	 * Suite requiring the services the configuration editor builds its fields with.
	 *
	 * <p>
	 * An option function of an edited property may reach into the model, as the type of a singleton
	 * does, so the model service and the knowledge base it needs are part of the setup. A table cell
	 * resolves its control through the {@link FieldControlService}, and its dialog takes its button
	 * icons from the theme.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestAnnotationsFieldControlProvider.class,
			ServiceTestSetup.createStarterFactoryForModules(
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ModelService.Module.INSTANCE, LabelProviderService.Module.INSTANCE,
				ConfigControlService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
