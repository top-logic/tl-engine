/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.dev.tools.model;

import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.dev.tools.model.I18NConstants;
import com.top_logic.dev.tools.model.LabelFromNameListener;
import com.top_logic.dev.tools.model.ModelEditAction;
import com.top_logic.dev.tools.model.ModelEditAction.Mode;
import com.top_logic.dev.tools.model.ModelPartFunctions;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamedPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.annotate.AttributeValueListener;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.CompatibilityService;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ModelEditAction} creating references of a given kind with an opposite reference,
 * refusing an attribute with the name of a system column, adding and removing generalizations
 * of a class (also by deleting a generalization link), deleting model parts, storing the label
 * of a created model part, reading and storing the label and description of an existing model
 * part, and of the visibility of the reference kind and opposite fields and the label following
 * the name in the dialogs.
 */
@SuppressWarnings("javadoc")
public class TestModelEditAction extends TestCase {

	private static final String NEW_ATTRIBUTE = "tl.devtools:NewAttribute";

	private static final String NEW_MODULE = "tl.devtools:NewModule";

	private static final String NEW_TYPE = "tl.devtools:NewType";

	private static final String NEW_CLASSIFIER = "tl.devtools:NewClassifier";

	private static final String NEW_GENERALIZATION = "tl.devtools:NewGeneralization";

	private static final String GENERALIZATION_LINK = "tl.devtools:Generalization";

	private static final String SPECIALIZATION = "specialization";

	private static final String REFERENCE_KIND = "tl.devtools:ReferenceKind";

	private static final String NAME = "name";

	private static final String TYPE = "type";

	private static final String KIND = "referenceKind";

	private static final String OPPOSITE = "opposite";

	private static final String LABEL = "label";

	/** The English label entered in a dialog. */
	private static final String EXAMPLE_EN = "Example";

	/** The German label entered in a dialog. */
	private static final String EXAMPLE_DE = "Beispiel";

	/** The English description entered in the detail panel. */
	private static final String DESCRIPTION_EN = "<p>An example.</p>";

	/** The German description entered in the detail panel. */
	private static final String DESCRIPTION_DE = "<p>Ein Beispiel.</p>";

	private static final String GENERALIZATION = "generalization";

	private static final String KIND_NORMAL = "normal";

	private static final String KIND_COMPOSITION = "composition";

	private static final String KIND_AGGREGATION = "aggregation";

	/** Name of the channel holding the container of the action. */
	private static final String CONTAINER = "container";

	private static final String TEST_MODULE = "test.devtools.edit";

	private static final String REF = "ref";

	private static final String BACK = "back";

	public void testCreateNormalReference() {
		inTestModule((owner, target, enumeration) -> {
			TLReference reference = createReference(owner, target, KIND_NORMAL, null);
			assertFalse(reference.isComposite());
			assertFalse(reference.getEnd().isAggregate());
			assertFalse(ownerEnd(reference).isAggregate());
			assertTrue(reference.getEnd().canNavigate());
			assertNull(ownerEnd(reference).getReference());
		});
	}

	public void testCreateComposition() {
		inTestModule((owner, target, enumeration) -> {
			TLReference reference = createReference(owner, target, KIND_COMPOSITION, null);
			assertTrue(reference.getEnd().isComposite());
			assertTrue(ownerEnd(reference).isAggregate());
			assertFalse(ownerEnd(reference).isMultiple());
		});
	}

	public void testCreateAggregation() {
		inTestModule((owner, target, enumeration) -> {
			TLReference reference = createReference(owner, target, KIND_AGGREGATION, null);
			assertFalse(reference.getEnd().isComposite());
			assertFalse(reference.getEnd().isAggregate());
			assertTrue(ownerEnd(reference).isAggregate());
			assertTrue(ownerEnd(reference).isMultiple());
		});
	}

	public void testCreateOpposite() {
		inTestModule((owner, target, enumeration) -> {
			TLReference reference = createReference(owner, target, KIND_NORMAL, BACK);
			TLReference back = (TLReference) target.getPart(BACK);
			assertNotNull(back);
			assertSame(ownerEnd(reference), back.getEnd());
			assertTrue(back.getEnd().canNavigate());
			assertSame(owner, back.getType());
			assertSame(back.getEnd(), TLModelUtil.getOtherEnd(reference.getEnd()));
		});
	}

	public void testCreateCompositionWithOpposite() {
		inTestModule((owner, target, enumeration) -> {
			TLReference reference = createReference(owner, target, KIND_COMPOSITION, BACK);
			TLReference back = (TLReference) target.getPart(BACK);
			assertTrue(reference.isComposite());
			assertFalse(back.isMultiple());
		});
	}

	public void testCompositionToEnumerationRefused() {
		inTestModule((owner, target, enumeration) -> {
			assertRefused(I18NConstants.ERROR_KIND_REQUIRES_CLASS__TYPE,
				() -> createReference(owner, enumeration, KIND_COMPOSITION, null));
			assertNull(owner.getPart(REF));
		});
	}

	public void testOppositeAtEnumerationRefused() {
		inTestModule((owner, target, enumeration) -> {
			assertRefused(I18NConstants.ERROR_REFERENCE_NOT_SUPPORTED__OWNER,
				() -> createReference(owner, enumeration, KIND_NORMAL, BACK));
			assertNull(owner.getPart(REF));
		});
	}

	public void testExistingOppositeRefused() {
		inTestModule((owner, target, enumeration) -> {
			TLModelUtil.addForwardReference(target, BACK, owner);
			int targetParts = target.getLocalParts().size();
			assertRefused(I18NConstants.ERROR_PART_EXISTS__TYPE_NAME,
				() -> createReference(owner, target, KIND_NORMAL, BACK));
			assertNull(owner.getPart(REF));
			assertEquals(targetParts, target.getLocalParts().size());
		});
	}

	public void testSelfOppositeWithSameNameRefused() {
		inTestModule((owner, target, enumeration) -> {
			assertRefused(I18NConstants.ERROR_PART_EXISTS__TYPE_NAME,
				() -> createReference(owner, owner, KIND_NORMAL, REF));
			assertNull(owner.getPart(REF));
		});
	}

	public void testExistingNameRefused() {
		inTestModule((owner, target, enumeration) -> {
			createReference(owner, target, KIND_NORMAL, null);
			assertRefused(I18NConstants.ERROR_PART_EXISTS__TYPE_NAME,
				() -> createReference(owner, target, KIND_NORMAL, null));
		});
	}

	public void testSystemColumnNameRefused() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input =
				TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(NEW_ATTRIBUTE));
			input.tUpdateByName(NAME, "created");
			input.tUpdateByName(TYPE, TLModelUtil.findType("tl.core:String"));
			assertRefused(
				com.top_logic.element.meta.kbbased.storage.I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN,
				() -> execute(Mode.CREATE_ATTRIBUTE, owner, input));
			assertNull(owner.getPart("created"));
		});
	}

	public void testAddAndRemoveGeneralization() {
		inTestModule((owner, target, enumeration) -> {
			assertSame(owner, addGeneralization(owner, target));
			assertEquals(List.of(target), owner.getGeneralizations());

			// Adding again does not duplicate.
			addGeneralization(owner, target);
			assertEquals(List.of(target), owner.getGeneralizations());

			assertSame(owner, execute(Mode.REMOVE_GENERALIZATION, owner, target));
			assertTrue(owner.getGeneralizations().isEmpty());
		});
	}

	public void testDeleteGeneralizationLink() {
		inTestModule((owner, target, enumeration) -> {
			TLClass other = TLModelUtil.addClass(owner.getModule(), "Other");
			addGeneralization(owner, target);
			addGeneralization(owner, other);

			assertSame("The specialization is what the link belonged to.", owner,
				execute(Mode.DELETE, null, generalizationLink(owner, target)));
			assertEquals(List.of(other), owner.getGeneralizations());
			assertNotNull("Only the link is removed, not the generalized class.",
				owner.getModule().getType("Target"));
		});
	}

	public void testDeleteReturnsWhatTheDeletedPartBelongedTo() {
		inTestModule((owner, target, enumeration) -> {
			TLModule module = owner.getModule();
			TLProperty property = TLModelUtil.addProperty(owner, "prop", TLModelUtil.findType("tl.core:String"));
			TLClassifier classifier = TLModelUtil.addClassifier(enumeration, "first");

			assertSame("The owner of an attribute.", owner, execute(Mode.DELETE, null, property));
			assertSame("The enumeration of a classifier.", enumeration, execute(Mode.DELETE, null, classifier));
			assertSame("The module of a type.", module, execute(Mode.DELETE, null, target));
			assertNull("Nothing for a module.", execute(Mode.DELETE, null, module));
		});
	}

	public void testCyclicGeneralizationRefused() {
		inTestModule((owner, target, enumeration) -> {
			addGeneralization(owner, target);
			assertRefused(I18NConstants.ERROR_CYCLIC_GENERALIZATION__CLASS_GENERALIZATION,
				() -> addGeneralization(target, owner));
			assertTrue(target.getGeneralizations().isEmpty());
		});
	}

	public void testTransitiveCyclicGeneralizationRefused() {
		inTestModule((owner, target, enumeration) -> {
			TLClass middle = TLModelUtil.addClass(owner.getModule(), "Middle");
			addGeneralization(owner, middle);
			addGeneralization(middle, target);
			assertRefused(I18NConstants.ERROR_CYCLIC_GENERALIZATION__CLASS_GENERALIZATION,
				() -> addGeneralization(target, owner));
			assertTrue(target.getGeneralizations().isEmpty());
		});
	}

	public void testSelfGeneralizationRefused() {
		inTestModule((owner, target, enumeration) -> {
			assertRefused(I18NConstants.ERROR_CYCLIC_GENERALIZATION__CLASS_GENERALIZATION,
				() -> addGeneralization(owner, owner));
			assertTrue(owner.getGeneralizations().isEmpty());
		});
	}

	public void testFinalGeneralizationRefused() {
		inTestModule((owner, target, enumeration) -> {
			target.setFinal(true);
			assertRefused(I18NConstants.ERROR_FINAL_GENERALIZATION__CLASS,
				() -> addGeneralization(owner, target));
			assertTrue(owner.getGeneralizations().isEmpty());
		});
	}

	public void testCreateModuleStoresLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLModule module = (TLModule) execute(Mode.CREATE_MODULE, null,
				input(NEW_MODULE, "test.devtools.labelled", example()));
			assertLabel(module, EXAMPLE_EN, EXAMPLE_DE);
		});
	}

	public void testCreateModuleStoresDerivedLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLModule module = (TLModule) execute(Mode.CREATE_MODULE, null,
				input(NEW_MODULE, "test.devtools.derivedModule", null));
			assertLabel(module, "Derived module", "Derived module");
		});
	}

	public void testCreateTypeStoresLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLType type = (TLType) execute(Mode.CREATE_TYPE, owner.getModule(),
				input(NEW_TYPE, "LabelledType", example()));
			assertLabel(type, EXAMPLE_EN, EXAMPLE_DE);
		});
	}

	public void testCreateTypeStoresDerivedLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLType type = (TLType) execute(Mode.CREATE_TYPE, owner.getModule(),
				input(NEW_TYPE, "DerivedType", emptyLabel()));
			assertLabel(type, "Derived type", "Derived type");
		});
	}

	public void testCreateAttributeStoresLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input = input(NEW_ATTRIBUTE, "labelledAttribute", example());
			input.tUpdateByName(TYPE, TLModelUtil.findType("tl.core:String"));
			TLStructuredTypePart attribute = (TLStructuredTypePart) execute(Mode.CREATE_ATTRIBUTE, owner, input);
			assertLabel(attribute, EXAMPLE_EN, EXAMPLE_DE);
		});
	}

	public void testCreateAttributeStoresDerivedLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input = input(NEW_ATTRIBUTE, "derivedAttribute", null);
			input.tUpdateByName(TYPE, TLModelUtil.findType("tl.core:String"));
			TLStructuredTypePart attribute = (TLStructuredTypePart) execute(Mode.CREATE_ATTRIBUTE, owner, input);
			assertLabel(attribute, "Derived attribute", "Derived attribute");
		});
	}

	public void testCreateReferenceStoresLabelAndDerivedOppositeLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input = newAttribute(target, KIND_NORMAL, "backReference");
			input.tUpdateByName(LABEL, example());
			TLReference reference = (TLReference) execute(Mode.CREATE_ATTRIBUTE, owner, input);
			assertLabel(reference, EXAMPLE_EN, EXAMPLE_DE);
			assertLabel(target.getPart("backReference"), "Back reference", "Back reference");
		});
	}

	public void testCreateClassifierStoresLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLClassifier classifier = (TLClassifier) execute(Mode.CREATE_CLASSIFIER, enumeration,
				input(NEW_CLASSIFIER, "labelledClassifier", example()));
			assertLabel(classifier, EXAMPLE_EN, EXAMPLE_DE);
		});
	}

	public void testCreateClassifierStoresDerivedLabel() {
		inTestModule((owner, target, enumeration) -> {
			TLClassifier classifier = (TLClassifier) execute(Mode.CREATE_CLASSIFIER, enumeration,
				input(NEW_CLASSIFIER, "derivedClassifier", null));
			assertLabel(classifier, "Derived classifier", "Derived classifier");
		});
	}

	/**
	 * The texts shown in the detail panel of each kind of model part are those stored for it, and
	 * an edited copy is stored as its label and description.
	 */
	public void testUpdateI18N() {
		inTestModule((owner, target, enumeration) -> {
			TLModule module = owner.getModule();
			TLProperty property = TLModelUtil.addProperty(owner, "prop", TLModelUtil.findType("tl.core:String"));
			TLReference reference = createReference(owner, target, KIND_NORMAL, null);
			TLClassifier classifier = TLModelUtil.addClassifier(enumeration, "first");
			for (TLNamedPart part : List.of(module, owner, enumeration, property, reference, classifier)) {
				Internationalized i18n = i18n(part);
				i18n.setLabel(example());
				i18n.setDescription(new DefaultHtmlResKey(description()));

				assertSame(part, execute(Mode.UPDATE_I18N, part, i18n));
				assertLabel(part, EXAMPLE_EN, EXAMPLE_DE);
				assertDescription(part, DESCRIPTION_EN, DESCRIPTION_DE);

				Internationalized reloaded = i18n(part);
				assertTranslations(part.getName(), reloaded.getLabel(), EXAMPLE_EN, EXAMPLE_DE);
				assertTranslations(part.getName(), ((DefaultHtmlResKey) reloaded.getDescription()).content(),
					DESCRIPTION_EN, DESCRIPTION_DE);

				// Clearing the description removes it from the resources.
				reloaded.setDescription(new DefaultHtmlResKey(emptyLabel()));
				execute(Mode.UPDATE_I18N, part, reloaded);
				assertDescription(part, null, null);
				assertLabel(part, EXAMPLE_EN, EXAMPLE_DE);
			}
		});
	}

	private static Internationalized i18n(Object part) {
		return ModelPartFunctions.i18n(InputValues.of(List.of(ModelPartFunctions.PART), part));
	}

	/**
	 * The texts of a part read for its detail panel are the stored ones in each language, without
	 * the label derived from the name in a language without a text.
	 */
	public void testLoadI18NWithoutFallback() {
		inTestModule((owner, target, enumeration) -> {
			TLType type = (TLType) execute(Mode.CREATE_TYPE, owner.getModule(),
				input(NEW_TYPE, "PartlyLabelled", ResKey.builder().add(Locale.GERMAN, EXAMPLE_DE).build()));
			Internationalized i18n = i18n(type);
			assertTranslations(type.getName(), i18n.getLabel(), null, EXAMPLE_DE);
			assertTranslations(type.getName(), ((DefaultHtmlResKey) i18n.getDescription()).content(), null, null);
			assertNull("Not a model part.", i18n("no part"));
		});
	}

	/**
	 * The label of each dialog follows the entered name until another label is entered, see
	 * {@link LabelFromNameListener}.
	 */
	public void testLabelFollowsName() {
		inTestModule((owner, target, enumeration) -> {
			for (String type : List.of(NEW_MODULE, NEW_TYPE, NEW_ATTRIBUTE, NEW_CLASSIFIER)) {
				TLObjectOverlay dialog = new TLObjectOverlay(input(type, null, null));

				enterName(dialog, "orderDate");
				assertTexts(type, dialog, "Order date", "Order date");

				enterName(dialog, "deliveryDate");
				assertTexts(type, dialog, "Delivery date", "Delivery date");

				dialog.tUpdateByName(LABEL, example());
				enterName(dialog, "shippingDate");
				assertTexts(type, dialog, EXAMPLE_EN, EXAMPLE_DE);

				dialog.tUpdateByName(LABEL, emptyLabel());
				enterName(dialog, "orderDate");
				assertTexts(type, dialog, "Order date", "Order date");
			}
		});
	}

	/**
	 * Enters the given name into the given dialog object and informs the listeners of the name
	 * attribute, as the form does.
	 */
	private static void enterName(TLObject dialog, String name) {
		TLStructuredTypePart part = dialog.tType().getPartOrFail(NAME);
		Object oldValue = dialog.tValue(part);
		dialog.tUpdate(part, name);
		List<? extends AttributeValueListener> listeners = AttributeOperations.getValueListeners(part);
		assertFalse("The name of a dialog fills its label.", listeners.isEmpty());
		for (AttributeValueListener listener : listeners) {
			listener.valueChanged((TLObjectOverlay) dialog, part, oldValue, name);
		}
	}

	private static void assertTexts(String type, TLObject dialog, String en, String de) {
		ResKey label = (ResKey) dialog.tValueByName(LABEL);
		assertNotNull(type, label);
		assertEquals(type, en, ResKeyUtil.translateWithoutFallback(Locale.ENGLISH, label));
		assertEquals(type, de, ResKeyUtil.translateWithoutFallback(Locale.GERMAN, label));
	}

	/**
	 * Asserts the texts stored in the application resources for the description of the given
	 * part.
	 */
	private static void assertDescription(TLModelPart part, String en, String de) {
		assertTranslations(part.toString(), labelKey(part).tooltip(), en, de);
	}

	private static void assertTranslations(String message, ResKey key, String en, String de) {
		assertEquals(message, en, ResKeyUtil.translateWithoutFallback(Locale.ENGLISH, key));
		assertEquals(message, de, ResKeyUtil.translateWithoutFallback(Locale.GERMAN, key));
	}

	/**
	 * Asserts the texts stored in the application resources for the label of the given part.
	 */
	private static void assertLabel(TLModelPart part, String en, String de) {
		ResKey key = labelKey(part);
		assertEquals(en, ResKeyUtil.translateWithoutFallback(Locale.ENGLISH, key));
		assertEquals(de, ResKeyUtil.translateWithoutFallback(Locale.GERMAN, key));
	}

	/**
	 * The resource key of the label of the given part, without the fallback to its name.
	 */
	private static ResKey labelKey(TLModelPart part) {
		if (part instanceof TLModule module) {
			return TLModelNamingConvention.modelPartNameKey(module.getName());
		}
		if (part instanceof TLType type) {
			return TLModelNamingConvention.getCanonicalTypeLabelKey(type);
		}
		return TLModelNamingConvention.resourceKey((TLTypePart) part);
	}

	/** The label entered in a dialog in English and German. */
	private static ResKey example() {
		return ResKey.builder().add(Locale.ENGLISH, EXAMPLE_EN).add(Locale.GERMAN, EXAMPLE_DE).build();
	}

	/** The description entered in English and German. */
	private static ResKey description() {
		return ResKey.builder().add(Locale.ENGLISH, DESCRIPTION_EN).add(Locale.GERMAN, DESCRIPTION_DE).build();
	}

	/** A label field the user cleared. */
	private static ResKey emptyLabel() {
		return ResKey.builder().add(Locale.ENGLISH, "").add(Locale.GERMAN, "").build();
	}

	/**
	 * A new input object of the given dialog type with the given name and label.
	 */
	private static TLObject input(String type, String name, ResKey label) {
		TLObject input = TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(type));
		input.tUpdateByName(NAME, name);
		input.tUpdateByName(LABEL, label);
		return input;
	}

	public void testReferenceFieldsShownForClass() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input = newAttribute(target, KIND_NORMAL, null);
			assertEquals(FormVisibility.DEFAULT, mode(input, KIND));
			assertEquals(FormVisibility.DEFAULT, mode(input, OPPOSITE));
		});
	}

	public void testReferenceFieldsHiddenForEnumeration() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input = newAttribute(enumeration, KIND_NORMAL, null);
			assertEquals(FormVisibility.HIDDEN, mode(input, KIND));
			assertEquals(FormVisibility.HIDDEN, mode(input, OPPOSITE));
		});
	}

	public void testReferenceFieldsHiddenWithoutType() {
		inTestModule((owner, target, enumeration) -> {
			TLObject input = newAttribute(null, KIND_NORMAL, "");
			assertEquals(FormVisibility.HIDDEN, mode(input, KIND));
			assertEquals(FormVisibility.HIDDEN, mode(input, OPPOSITE));
		});
	}

	public void testReferenceFieldsWithValueStayVisible() {
		inTestModule((owner, target, enumeration) -> {
			// A value entered for a class stays visible, so it can be reset.
			TLObject input = newAttribute(enumeration, KIND_COMPOSITION, BACK);
			assertEquals(FormVisibility.DEFAULT, mode(input, KIND));
			assertEquals(FormVisibility.DEFAULT, mode(input, OPPOSITE));
		});
	}

	private static FormVisibility mode(TLObject input, String attribute) {
		TLStructuredTypePart part = input.tType().getPartOrFail(attribute);
		ModeSelector selector = DynamicVisibility.modeSelector(part);
		assertNotNull(selector);
		return selector.getMode(input, part, true);
	}

	private static TLAssociationEnd ownerEnd(TLReference reference) {
		return TLModelUtil.getOtherEnd(reference.getEnd());
	}

	private static void assertRefused(Object expected, Runnable change) {
		try {
			change.run();
			fail("Change must be refused with " + expected + ".");
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey().plain());
		}
	}

	private static TLReference createReference(TLClass owner, Object target, String kind, String opposite) {
		return (TLReference) execute(Mode.CREATE_ATTRIBUTE, owner, newAttribute(target, kind, opposite));
	}

	private static TLObject newAttribute(Object target, String kind, String opposite) {
		TLObject input = TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(NEW_ATTRIBUTE));
		input.tUpdateByName(NAME, REF);
		input.tUpdateByName(TYPE, target);
		input.tUpdateByName(KIND,
			((TLEnumeration) TLModelUtil.findType(REFERENCE_KIND)).getClassifier(kind));
		input.tUpdateByName(OPPOSITE, opposite);
		return input;
	}

	private static Object addGeneralization(TLClass specialization, TLClass generalization) {
		TLObject input =
			TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(NEW_GENERALIZATION));
		input.tUpdateByName(GENERALIZATION, generalization);
		return execute(Mode.ADD_GENERALIZATION, specialization, input);
	}

	private static TLObject generalizationLink(TLClass specialization, TLClass generalization) {
		TLObject link =
			TransientObjectFactory.INSTANCE.createObject((TLClass) TLModelUtil.findType(GENERALIZATION_LINK));
		link.tUpdateByName(SPECIALIZATION, specialization);
		link.tUpdateByName(GENERALIZATION, generalization);
		return link;
	}

	private static Object execute(Mode mode, Object container, Object input) {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(ModelEditAction.Config.class);
		ModelEditAction.Config config = TypedConfiguration.newConfigItem(ModelEditAction.Config.class);
		config.update(descriptor.getProperty(ModelEditAction.Config.MODE), mode);
		config.update(descriptor.getProperty(ModelEditAction.Config.CONTAINER), CONTAINER);
		ModelEditAction action = new ModelEditAction(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);

		ViewContext context = new DefaultViewContext(null);
		DefaultViewChannel channel = new DefaultViewChannel(CONTAINER);
		context.registerChannel(CONTAINER, channel);
		channel.set(container);
		return action.execute(context, input);
	}

	private interface ModuleTest {
		void run(TLClass owner, TLClass target, TLEnumeration enumeration);
	}

	/**
	 * Runs the given test with two classes and an enumeration of a fresh module in a transaction
	 * that is rolled back afterwards.
	 */
	private static void inTestModule(ModuleTest test) {
		ThreadContext.inSystemContext(TestModelEditAction.class, () -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				TLModule module = TLModelUtil.addModule(ModelService.getApplicationModel(), TEST_MODULE);
				test.run(TLModelUtil.addClass(module, "Owner"), TLModelUtil.addClass(module, "Target"),
					TLModelUtil.addEnumeration(module, "Choice"));
				tx.rollback();
			}
		});
	}

	/**
	 * Test suite starting the model with the developer tools types.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestModelEditAction.class,
			ServiceTestSetup.createStarterFactoryForModules(
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				CompatibilityService.Module.INSTANCE, AttributeSettings.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE, ModelService.Module.INSTANCE));
	}
}
