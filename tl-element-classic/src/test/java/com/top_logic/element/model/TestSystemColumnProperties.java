/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.config.AttributeConfig;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.layout.meta.TLPropertyEditModel;
import com.top_logic.element.layout.meta.TLPropertyFormBuilder;
import com.top_logic.element.layout.meta.TLStructuredTypePartApplyHandler;
import com.top_logic.element.layout.meta.TLStructuredTypePartCreateHandler;
import com.top_logic.element.layout.meta.TLStructuredTypePartEditModel;
import com.top_logic.element.layout.meta.TLStructuredTypePartModel;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.kbbased.storage.I18NConstants;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.model.diff.apply.ApplyModelPatch;
import com.top_logic.element.model.diff.config.CreateStructuredTypePart;
import com.top_logic.element.model.diff.config.DiffElement;
import com.top_logic.element.model.diff.config.RenamePart;
import com.top_logic.element.model.diff.config.UpdatePartType;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.component.AbstractCreateCommandHandler;
import com.top_logic.layout.form.declarative.DeclarativeApplyHandler;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.config.annotation.TableName;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.execution.ExecutabilityRuleManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test that the model refuses a property that stores its values in a system column of each object,
 * and reports such a property of an existing model.
 */
@SuppressWarnings("javadoc")
public class TestSystemColumnProperties extends TestWithModelExtension {

	private static final String MODULE = TestSystemColumnProperties.class.getName();

	private static final String SYSTEM_COLUMN = "created";

	private static final String STRING = "tl.core:String";

	private static final String I18N_STRING = "tl.model.i18n:I18NString";

	private static final String APPLICATION_TABLE = "StructuredElement";

	private static final String APPLICATION_COLUMN = "name";

	private static final String LINK_TABLE = "hasWrapperAttValue";

	private static final String OBJECT_COLUMN = "tType";

	private TLModule _module;

	private TLClass _type;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_module = addModule(MODULE);
		_type = addClass(_module, "Holder");
	}

	@Override
	protected void tearDown() throws Exception {
		delete(_module);
		super.tearDown();
	}

	/**
	 * A model upgrade that adds a property with the name of a system column fails, and the
	 * message names the column.
	 */
	public void testUpgradeRefusesSystemColumnProperty() {
		try (Transaction tx = beginTX()) {
			applyCreateProperty(_type, newProperty(SYSTEM_COLUMN, STRING));
			fail("A model upgrade must refuse a property with the name of the system column '" + SYSTEM_COLUMN + "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
		assertNull(_type.getPart(SYSTEM_COLUMN));
	}

	/**
	 * A model upgrade that renames a property to the name of a system column fails.
	 */
	public void testUpgradeRefusesRenameToSystemColumn() {
		try (Transaction tx = beginTX()) {
			TLModelUtil.addProperty(_type, "createdNote", TLModelUtil.findType(STRING));
			tx.commit();
		}
		RenamePart rename = TypedConfiguration.newConfigItem(RenamePart.class);
		rename.setPart(TLModelUtil.qualifiedName(_type) + "#createdNote");
		rename.setNewName(SYSTEM_COLUMN);
		try (Transaction tx = beginTX()) {
			applyPatch(rename);
			fail("A model upgrade must refuse to rename a property to the system column '" + SYSTEM_COLUMN + "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
	}

	/**
	 * A model upgrade that gives a property with the name of a system column a value type without a
	 * storage of its own fails.
	 */
	public void testUpgradeRefusesTypeChangeToSystemColumn() {
		try (Transaction tx = beginTX()) {
			TLModelUtil.addProperty(_type, SYSTEM_COLUMN, TLModelUtil.findType(I18N_STRING));
			tx.commit();
		}
		UpdatePartType typeChange = TypedConfiguration.newConfigItem(UpdatePartType.class);
		typeChange.setPart(TLModelUtil.qualifiedName(_type) + "#" + SYSTEM_COLUMN);
		typeChange.setTypeSpec(STRING);
		try (Transaction tx = beginTX()) {
			applyPatch(typeChange);
			fail("A model upgrade must refuse the value type '" + STRING + "' for the property '" + SYSTEM_COLUMN
				+ "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
	}

	/**
	 * An override that overrides only an abstract property has no storage to copy: it stores its
	 * values in the column of its name, as a property that is no override. A model upgrade refuses
	 * it.
	 */
	public void testUpgradeRefusesOverrideOfAbstractProperty() {
		TLClass specialization = abstractPropertyAndSpecialization(STRING);
		try (Transaction tx = beginTX()) {
			applyCreateProperty(specialization, override(SYSTEM_COLUMN, STRING));
			fail("A model upgrade must refuse an override of the abstract property '" + SYSTEM_COLUMN + "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
	}

	/**
	 * The {@link TLStorage} annotation of an override decides before the storage of its value type.
	 * The value type {@value #I18N_STRING} has a storage of its own, but a primitive storage without
	 * a storage attribute uses the column of the name.
	 */
	public void testUpgradeRefusesOverrideWithPrimitiveStorage() {
		TLClass specialization = abstractPropertyAndSpecialization(I18N_STRING);
		AttributeConfig override = override(SYSTEM_COLUMN, I18N_STRING);
		override.getAnnotations().add(primitiveStorage(null));
		try (Transaction tx = beginTX()) {
			applyCreateProperty(specialization, override);
			fail("A model upgrade must refuse an override with a primitive storage in the system column '"
				+ SYSTEM_COLUMN + "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
	}

	/**
	 * A property that stored its values in a system column before the upgrade does not stop the
	 * upgrade: the model load only reports it.
	 */
	public void testUpgradeKeepsExistingSystemColumnProperty() {
		try (Transaction tx = beginTX()) {
			TLModelUtil.addProperty(_type, SYSTEM_COLUMN, TLModelUtil.findType(STRING));
			tx.commit();
		}
		try (Transaction tx = beginTX()) {
			applyCreateProperty(_type, newProperty("createdNote", STRING));
			assertNotNull(_type.getPart("createdNote"));
		}
	}

	/**
	 * A property of a link type is checked against the columns of its link table: a column of each
	 * object that the link table does not have is no system column there.
	 */
	public void testLinkTableHasItsOwnColumns() throws Exception {
		MOStructure linkTable = (MOStructure) _kb.getMORepository().getMetaObject(LINK_TABLE);
		assertNull(linkTable.getAttributeOrNull(OBJECT_COLUMN));
		TLAssociation association;
		try (Transaction tx = beginTX()) {
			association = TLModelUtil.addAssociation(_module, "Link");
			TableName table = TypedConfiguration.newConfigItem(TableName.class);
			table.setName(LINK_TABLE);
			association.setAnnotation(table);
			tx.commit();
		}
		TLType string = TLModelUtil.findType(STRING);
		assertNull(PrimitiveStorage.systemColumnError(association, OBJECT_COLUMN, string, false, null));
		assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN),
			PrimitiveStorage.systemColumnError(association, SYSTEM_COLUMN, string, false, null));
	}

	/**
	 * A property that names a system column as its explicit storage attribute uses this column on
	 * purpose and is accepted.
	 */
	public void testUpgradeAcceptsExplicitStorageAttribute() {
		try (Transaction tx = beginTX()) {
			AttributeConfig property = newProperty(SYSTEM_COLUMN, STRING);
			property.getAnnotations().add(primitiveStorage(SYSTEM_COLUMN));
			applyCreateProperty(_type, property);
			assertNotNull(_type.getPart(SYSTEM_COLUMN));
		}
	}

	/**
	 * A property with the name of a column that only an application table declares stores its
	 * values in this column and is accepted.
	 */
	public void testApplicationColumnAccepted() throws Exception {
		MOStructure applicationTable = (MOStructure) _kb.getMORepository().getMetaObject(APPLICATION_TABLE);
		assertNotNull(applicationTable.getAttributeOrNull(APPLICATION_COLUMN));
		TLClass type;
		try (Transaction tx = beginTX()) {
			type = TLModelUtil.addClass(_module, "Element");
			TableName table = TypedConfiguration.newConfigItem(TableName.class);
			table.setName(APPLICATION_TABLE);
			type.setAnnotation(table);
			tx.commit();
		}
		try (Transaction tx = beginTX()) {
			applyCreateProperty(type, newProperty(APPLICATION_COLUMN, STRING));
			TLStructuredTypePart property = type.getPart(APPLICATION_COLUMN);
			assertNotNull(property);
			assertEquals(APPLICATION_COLUMN,
				((PrimitiveStorage<?>) property.getStorageImplementation()).getStorageAttribute());
		}
	}

	/**
	 * A property with the name of a system column, whose value type has a storage of its own,
	 * stores no value in the column and is accepted.
	 */
	public void testOwnStorageOfValueTypeAccepted() {
		TLType i18nString = TLModelUtil.findType(I18N_STRING);
		assertNull(PrimitiveStorage.systemColumnError(_type, SYSTEM_COLUMN, i18nString, false, null));
		try (Transaction tx = beginTX()) {
			applyCreateProperty(_type, newProperty(SYSTEM_COLUMN, I18N_STRING));
			assertNotNull(_type.getPart(SYSTEM_COLUMN));
		}
	}

	/**
	 * A model upgrade creates the parts of a type one after the other. The check of a new property
	 * must not initialize its storage: the storage of a property with a fallback refers to parts
	 * that the upgrade creates later.
	 */
	public void testUpgradeCreatesPropertyReferringToLaterParts() {
		AttributeConfig value = newProperty("value", STRING);
		value.getAnnotations().add(fallbackStorage("storage", "fallback"));
		try (Transaction tx = beginTX()) {
			applyCreateProperties(_type, value, newProperty("storage", STRING), newProperty("fallback", STRING));
			assertNotNull(_type.getPart("value"));
			assertNotNull(_type.getPart("fallback"));
		}
	}

	/**
	 * The load of a model that already has a property with the name of a system column reports one
	 * error that names the property and the column. A reference of such a name stores no value in
	 * the column and is not reported. The models of the engine report nothing.
	 */
	public void testLoadReportsSystemColumnProperty() {
		try (Transaction tx = beginTX()) {
			TLType stringType = TLModelUtil.findType(STRING);
			TLModelUtil.addProperty(_type, SYSTEM_COLUMN, stringType);
			TLAssociationEnd end = TLModelUtil.addForwardReferenceEnd(_type, "modified", _type, false);
			TLModelUtil.addReference(_type, "modified", end);

			BufferingProtocol log = new BufferingProtocol();
			DynamicModelService.logSystemColumnProperties(log, ModelService.getApplicationModel());

			List<String> errors = log.getErrors();
			assertEquals(errors.toString(), 1, errors.size());
			String error = errors.get(0);
			assertTrue(error, error.contains("'" + TLModelUtil.qualifiedName(_type) + "#" + SYSTEM_COLUMN + "'"));
			assertTrue(error, error.contains("system column '" + SYSTEM_COLUMN + "'"));
		}
	}

	/**
	 * The editor of the classic model editor refuses a new property with the name of a system
	 * column, unless the form binds the column on purpose with an explicit storage attribute.
	 */
	public void testClassicEditorRefusesSystemColumnProperty() {
		assertEquals(1, editorErrors(SYSTEM_COLUMN).size());
		assertEquals(List.of(), editorErrors("createdAt"));
		assertEquals(List.of(), editorErrors(SYSTEM_COLUMN, primitiveStorage(SYSTEM_COLUMN)));
	}

	/**
	 * The classic model editor refuses an override of an abstract property that stores its values in
	 * a system column. The form checks only the name of a new property.
	 */
	public void testClassicEditorRefusesOverrideOfAbstractProperty() {
		TLClass specialization = abstractPropertyAndSpecialization(STRING);
		TLStructuredTypePartModel override = newPartModel(specialization, SYSTEM_COLUMN);
		override.setOverride(true);
		try (Transaction tx = beginTX()) {
			new ClassicCreateHandler().create(specialization, override);
			fail("The classic model editor must refuse an override of the abstract property '" + SYSTEM_COLUMN
				+ "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
	}

	/**
	 * The classic model editor refuses to remove the explicit storage attribute of a property with
	 * the name of a system column. A property that already stored its values in a system column
	 * keeps its other changes.
	 */
	public void testClassicEditorRefusesRemovedStorageAnnotation() {
		TLProperty bound;
		TLProperty unbound;
		try (Transaction tx = beginTX()) {
			TLType string = TLModelUtil.findType(STRING);
			bound = TLModelUtil.addProperty(_type, SYSTEM_COLUMN, string);
			bound.setAnnotation(primitiveStorage(SYSTEM_COLUMN));
			unbound = TLModelUtil.addProperty(_type, "modifier", string);
			tx.commit();
		}

		TLStructuredTypePartEditModel removeStorage = editModel(bound);
		removeStorage.getPartModel().getAnnotations().removeIf(TLStorage.class::isInstance);
		try (Transaction tx = beginTX()) {
			new ClassicApplyHandler().apply(removeStorage, bound);
			fail("The classic model editor must refuse to remove the explicit storage attribute of '"
				+ SYSTEM_COLUMN + "'.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_SYSTEM_COLUMN_NAME__COLUMN.fill(SYSTEM_COLUMN), ex.getErrorKey());
		}
		assertNotNull(bound.getAnnotation(TLStorage.class));

		TLStructuredTypePartEditModel makeMandatory = editModel(unbound);
		makeMandatory.getPartModel().setMandatory(true);
		try (Transaction tx = beginTX()) {
			new ClassicApplyHandler().apply(makeMandatory, unbound);
			tx.commit();
		}
		assertTrue(unbound.isMandatory());
	}

	private List<String> editorErrors(String name, TLStorage... annotations) {
		TLStructuredTypePartModel part = newPartModel(_type, name);
		for (TLStorage annotation : annotations) {
			part.getAnnotations().add(annotation);
		}

		BufferingProtocol log = new BufferingProtocol();
		new ConstraintChecker().check(log, part.getEditModel());
		return log.getErrors();
	}

	private static TLStructuredTypePartModel newPartModel(TLStructuredType contextType, String name) {
		TLPropertyEditModel editModel =
			TypedConfiguration.newConfigItem(TLPropertyEditModel.class);
		editModel.setCreating(true);
		editModel.setContextType(contextType);
		TLStructuredTypePartModel part = editModel.getPartModel();
		part.setName(name);
		part.setTypeSpec(STRING);
		return part;
	}

	private static TLStructuredTypePartEditModel editModel(TLProperty property) {
		TLPropertyEditModel editModel =
			TypedConfiguration.newConfigItem(TLPropertyEditModel.class);
		editModel.setContextType(property.getOwner());
		TLPropertyFormBuilder.initWithProperty(editModel, property);
		return editModel;
	}

	/**
	 * Makes the test type abstract with the abstract property {@link #SYSTEM_COLUMN}, and creates a
	 * specialization of it.
	 */
	private TLClass abstractPropertyAndSpecialization(String typeSpec) {
		try (Transaction tx = beginTX()) {
			_type.setAbstract(true);
			TLModelUtil.addProperty(_type, SYSTEM_COLUMN, TLModelUtil.findType(typeSpec)).setAbstract(true);
			TLClass specialization = TLModelUtil.addClass(_module, "Specialization");
			specialization.getGeneralizations().add(_type);
			tx.commit();
			return specialization;
		}
	}

	private static AttributeConfig override(String name, String typeSpec) {
		AttributeConfig override = newProperty(name, typeSpec);
		override.setOverride(true);
		return override;
	}

	private static AttributeConfig newProperty(String name, String typeSpec) {
		AttributeConfig property = TypedConfiguration.newConfigItem(AttributeConfig.class);
		property.setName(name);
		property.setTypeSpec(typeSpec);
		return property;
	}

	private static void applyCreateProperty(TLClass type, AttributeConfig property) {
		applyCreateProperties(type, property);
	}

	private static void applyCreateProperties(TLClass type, AttributeConfig... properties) {
		List<DiffElement> patch = new ArrayList<>();
		for (AttributeConfig property : properties) {
			CreateStructuredTypePart create = TypedConfiguration.newConfigItem(CreateStructuredTypePart.class);
			create.setType(TLModelUtil.qualifiedName(type));
			create.setPart(property);
			patch.add(create);
		}
		applyPatch(patch.toArray(DiffElement[]::new));
	}

	private static void applyPatch(DiffElement... patch) {
		ApplyModelPatch.applyPatch(new BufferingProtocol(), ModelService.getApplicationModel(),
			ModelService.getInstance().getFactory(), List.of(patch));
	}

	private static TLStorage fallbackStorage(String storageAttribute, String fallbackAttribute) {
		AttributeWithFallbackStorage.Config<?> storage =
			TypedConfiguration.newConfigItem(AttributeWithFallbackStorage.Config.class);
		storage.update(storage.descriptor().getProperty(AttributeWithFallbackStorage.Config.STORAGE_ATTRIBUTE),
			storageAttribute);
		storage.update(storage.descriptor().getProperty(AttributeWithFallbackStorage.Config.FALLBACK_ATTRIBUTE),
			fallbackAttribute);
		TLStorage annotation = TypedConfiguration.newConfigItem(TLStorage.class);
		annotation.setImplementation(storage);
		return annotation;
	}

	/**
	 * A primitive storage in the given column, or in the column of the name of the property for
	 * <code>null</code>.
	 */
	private static TLStorage primitiveStorage(String storageAttribute) {
		PrimitiveStorage.Config<?> storage = TypedConfiguration.newConfigItem(PrimitiveStorage.Config.class);
		storage.setStorageAttribute(storageAttribute);
		TLStorage annotation = TypedConfiguration.newConfigItem(TLStorage.class);
		annotation.setImplementation(storage);
		return annotation;
	}

	/**
	 * Access to the step of the classic model editor that creates an attribute.
	 */
	private static final class ClassicCreateHandler extends TLStructuredTypePartCreateHandler {

		ClassicCreateHandler() {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				TypedConfiguration.newConfigItem(AbstractCreateCommandHandler.Config.class));
		}

		TLStructuredTypePart create(TLStructuredType owner, TLStructuredTypePartModel partModel) {
			return createAttribute(owner, partModel);
		}

	}

	/**
	 * Access to the step of the classic model editor that stores the changes of an attribute.
	 */
	private static final class ClassicApplyHandler extends TLStructuredTypePartApplyHandler {

		ClassicApplyHandler() {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				TypedConfiguration.newConfigItem(DeclarativeApplyHandler.Config.class));
		}

		void apply(TLStructuredTypePartEditModel editModel, TLStructuredTypePart part) {
			storeValues(null, editModel, part);
		}

	}

	public static Test suite() {
		// The classic create handler needs the executability rules.
		return suite(ServiceTestSetup.createSetup(new TestSuite(TestSystemColumnProperties.class),
			ExecutabilityRuleManager.Module.INSTANCE));
	}
}
