/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.element.boundsec.manager.rule.PathNavigation;
import com.top_logic.element.boundsec.manager.rule.config.PathElementConfig;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.export.PreloadOperation;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of attributes with {@link AttributeWithFallbackStorage} whose storage attribute is abstract
 * in the type that defines them, and has another storage in each subtype.
 */
@SuppressWarnings("javadoc")
public class TestFallbackStorageOverride extends TestWithModelExtension {

	private static final String MODULE = TestFallbackStorageOverride.class.getName();

	private static final String TARGET = "Target";

	/** Abstract type defining the attributes with fallback. */
	private static final String BASE = "Base";

	/** Type whose {@link #FLAG} is never empty. */
	private static final String HOLDER = "Holder";

	/** Type whose {@link #FLAG} can be empty and whose {@link #TEXT} has two fallbacks. */
	private static final String OTHER_HOLDER = "OtherHolder";

	private static final List<String> HOLDERS = List.of(HOLDER, OTHER_HOLDER);

	private static final String STORAGE_SUFFIX = "Storage";

	private static final String FALLBACK_SUFFIX = "Fallback";

	private static final String TEXT = "text";

	/** Fallback of the storage attribute of {@link #TEXT} in {@link #OTHER_HOLDER}. */
	private static final String DEEP_FALLBACK = "deepFallback";

	/** Attribute whose storage attribute has a {@link CheckedStorage} in {@link #HOLDER}. */
	private static final String CHECKED = "checked";

	private static final String REF = "ref";

	private static final String FLAG = "flag";

	/** Attribute with the storage attribute of {@link #FLAG} and a computed fallback attribute. */
	private static final String COMPUTED_FLAG = "computedFlag";

	/** Attribute with a computed fallback attribute, that is never empty in any type. */
	private static final String FILLED = "filled";

	private final List<TLObject> _created = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		CheckedStorage.CHECKED.clear();
		MarkedStorage.PRELOADED.clear();
	}

	@Override
	protected void tearDown() throws Exception {
		delete(_created.toArray(TLObject[]::new));
		_created.clear();
		super.tearDown();
	}

	public void testSet() {
		for (String type : HOLDERS) {
			TLObject object = create(type);
			TLStructuredTypePart text = part(BASE, TEXT);
			inTransaction(() -> object.tUpdateByName(TEXT + FALLBACK_SUFFIX, "inherited"));
			assertEquals("inherited", object.tValue(text));

			inTransaction(() -> object.tUpdate(text, "own"));
			assertEquals("own", object.tValue(text));
			assertEquals("own", object.tValueByName(TEXT + STORAGE_SUFFIX));

			inTransaction(() -> object.tUpdate(text, null));
			assertEquals("inherited", object.tValue(text));
		}
	}

	public void testSetExplicitValue() {
		for (String type : HOLDERS) {
			TLObject object = create(type);
			TLStructuredTypePart text = part(BASE, TEXT);
			inTransaction(() -> storage(TEXT).setExplicitValue(object, text, "own"));
			assertEquals("own", storage(TEXT).getExplicitValue(object, text));
		}
	}

	/**
	 * The storage attribute of a type can have a fallback of its own.
	 */
	public void testStorageAttributeWithFallback() {
		TLObject object = create(OTHER_HOLDER);
		inTransaction(() -> object.tUpdateByName(DEEP_FALLBACK, "deep"));
		assertEquals("deep", object.tValueByName(TEXT));
	}

	public void testAdd() {
		TLStructuredTypePart ref = part(BASE, REF);
		for (String type : HOLDERS) {
			TLObject object = create(type);
			TLObject a = create(TARGET);
			inTransaction(() -> AttributeOperations.addAttributeValue(object, ref, a));
			assertEquals(Set.of(a), object.tValue(ref));
			assertEquals(Set.of(a), object.tValueByName(REF + STORAGE_SUFFIX));
			assertEquals(Set.of(object), a.tReferers((TLReference) ref));
		}
	}

	public void testRemove() {
		TLStructuredTypePart ref = part(BASE, REF);
		for (String type : HOLDERS) {
			TLObject object = create(type);
			TLObject a = create(TARGET);
			TLObject b = create(TARGET);
			inTransaction(() -> object.tUpdateByName(REF + STORAGE_SUFFIX, Set.of(a, b)));
			inTransaction(() -> AttributeOperations.removeAttributeValue(object, ref, a));
			assertEquals(Set.of(b), object.tValue(ref));
		}
	}

	/**
	 * Storing an edited form writes the storage attribute of the type of the edited object.
	 */
	public void testUpdate() {
		for (String type : HOLDERS) {
			TLObject object = create(type);
			AttributeUpdate update = update(type, object, TEXT);
			update.updateValue("own");
			inTransaction(() -> AttributeOperations.getStorageImplementation(part(BASE, TEXT)).update(update));
			assertEquals("own", object.tValueByName(TEXT));
		}
	}

	/**
	 * An edited value is checked by the storage that the storage attribute has in the type of the
	 * edited or created object.
	 */
	public void testCheckUpdate() {
		AttributeUpdate edit = update(HOLDER, create(HOLDER), CHECKED);
		AttributeUpdate create = update(HOLDER, null, CHECKED);
		AttributeUpdate other = update(OTHER_HOLDER, create(OTHER_HOLDER), CHECKED);
		for (AttributeUpdate update : List.of(edit, create, other)) {
			AttributeOperations.getStorageImplementation(part(BASE, CHECKED)).checkUpdate(update);
		}
		assertEquals(List.of(edit, create), CheckedStorage.CHECKED);
	}

	public void testCanInherit() {
		assertTrue("Applies to objects of one type.", storage(FLAG).canInherit());
		assertFalse(storage(FLAG).canInherit(type(HOLDER)));
		assertTrue(storage(FLAG).canInherit(type(OTHER_HOLDER)));

		assertFalse("Applies to no object.", storage(FILLED).canInherit());
	}

	/**
	 * The fallback value applies in the type whose storage attribute can be empty only.
	 */
	public void testValueOfEmptyFlag() {
		TLObject holder = create(HOLDER);
		TLObject other = create(OTHER_HOLDER);
		inTransaction(() -> {
			holder.tUpdateByName(FLAG + FALLBACK_SUFFIX, true);
			other.tUpdateByName(FLAG + FALLBACK_SUFFIX, true);
		});
		assertEquals(false, holder.tValueByName(FLAG));
		assertEquals(true, other.tValueByName(FLAG));

		inTransaction(() -> other.tUpdateByName(FLAG + STORAGE_SUFFIX, false));
		assertEquals(false, other.tValueByName(FLAG));
	}

	/**
	 * The fallback attribute is preloaded for the objects it can apply to.
	 */
	public void testPreload() {
		TLObject holder = create(HOLDER);
		TLObject other = create(OTHER_HOLDER);
		try (PreloadContext context = new PreloadContext()) {
			MetaElementUtil.preloadAttribute(context, List.of(holder, other), part(BASE, FLAG));
		}
		assertEquals(List.of(other), MarkedStorage.PRELOADED);
	}

	/**
	 * Changes of a computed fallback attribute matter, if it applies in at least one type.
	 */
	public void testDetectableChanges() {
		assertNull(problem(FLAG));
		assertNotNull(problem(COMPUTED_FLAG));
		assertNull(problem(FILLED));
	}

	/**
	 * A role rule can navigate the reference and follows the changes of the attributes that supply
	 * its value in each type.
	 */
	public void testRoleRuleParts() {
		assertEquals(List.of(), PathNavigation.untrackableParts(part(BASE, REF)));

		PathElementConfig config = TypedConfiguration.newConfigItem(PathElementConfig.class);
		config.setAttribute(TLModelPartRef.ref(part(BASE, REF)));
		PathNavigation navigation = new PathNavigation(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
		assertEquals(
			Set.of(part(BASE, REF), part(HOLDER, REF + STORAGE_SUFFIX), part(OTHER_HOLDER, REF + STORAGE_SUFFIX),
				part(BASE, REF + FALLBACK_SUFFIX)),
			Set.copyOf(navigation.getRelevantParts()));
	}

	/**
	 * The load of the model reports each type in which a fallback does not apply.
	 */
	public void testLoadReportsStorageNeverEmpty() {
		BufferingProtocol log = new BufferingProtocol();
		DynamicModelService.logAttributesWithoutInheritance(log, ModelService.getApplicationModel());
		assertEquals(List.of(), log.getErrors());
		List<String> warnings = log.getInfos();
		assertEquals(warnings.toString(), 4, warnings.size());
		assertReported(warnings, FLAG, HOLDER, FLAG);
		assertReported(warnings, COMPUTED_FLAG, HOLDER, FLAG);
		assertReported(warnings, FILLED, HOLDER, FILLED);
		assertReported(warnings, FILLED, OTHER_HOLDER, FILLED);
	}

	private static void assertReported(List<String> warnings, String attribute, String type, String storage) {
		String attributeName = "'" + TLModelUtil.qualifiedName(part(BASE, attribute)) + "'";
		String storageName = "'" + TLModelUtil.qualifiedName(part(type, storage + STORAGE_SUFFIX)) + "'";
		assertTrue(warnings.toString(),
			warnings.stream().anyMatch(w -> w.contains(attributeName) && w.contains(storageName)));
	}

	private static String problem(String attribute) {
		return TypedConfiguration.newConfigItem(TLChangeHandlers.class).checkTarget(part(BASE, attribute));
	}

	/**
	 * The edit of an attribute in a form.
	 *
	 * @param object
	 *        The edited object, <code>null</code> to create one.
	 */
	private static AttributeUpdate update(String type, TLObject object, String attribute) {
		TLFormObject overlay = (TLFormObject) Proxy.newProxyInstance(TLFormObject.class.getClassLoader(),
			new Class<?>[] { TLFormObject.class }, (proxy, method, args) -> switch (method.getName()) {
				case "tType" -> type(type);
				case "getEditedObject" -> object;
				default -> throw new UnsupportedOperationException(method.getName());
			});
		return new AttributeUpdate(overlay, part(BASE, attribute)) {
			{
				setType(UpdateType.TYPE_EDIT);
			}
		};
	}

	private static StorageWithFallback storage(String attribute) {
		return (StorageWithFallback) part(BASE, attribute).getStorageImplementation();
	}

	private void inTransaction(Runnable change) {
		try (Transaction tx = beginTX()) {
			change.run();
			tx.commit();
		}
	}

	private TLObject create(String typeName) {
		try (Transaction tx = beginTX()) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(typeName));
			_created.add(result);
			tx.commit();
			return result;
		}
	}

	private static TLStructuredTypePart part(String typeName, String name) {
		return type(typeName).getPartOrFail(name);
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	/**
	 * {@link PrimitiveStorage} that records the checked updates.
	 */
	public static class CheckedStorage extends PrimitiveStorage<PrimitiveStorage.Config<?>> {

		static final List<AttributeUpdate> CHECKED = new ArrayList<>();

		/**
		 * Creates a {@link CheckedStorage} from configuration.
		 */
		@CalledByReflection
		public CheckedStorage(InstantiationContext context, PrimitiveStorage.Config<?> config) {
			super(context, config);
		}

		@Override
		public void checkUpdate(AttributeUpdate update) {
			CHECKED.add(update);
		}
	}

	/**
	 * {@link PrimitiveStorage} that records the preloaded objects.
	 */
	public static class MarkedStorage extends PrimitiveStorage<PrimitiveStorage.Config<?>> {

		static final List<Object> PRELOADED = new ArrayList<>();

		/**
		 * Creates a {@link MarkedStorage} from configuration.
		 */
		@CalledByReflection
		public MarkedStorage(InstantiationContext context, PrimitiveStorage.Config<?> config) {
			super(context, config);
		}

		@Override
		public PreloadContribution getPreload() {
			return new PreloadOperation() {
				@Override
				public void prepare(PreloadContext context, Collection<?> baseObjects) {
					PRELOADED.addAll(baseObjects);
				}
			};
		}
	}

	/**
	 * Storage of an attribute whose values are not stored in the database.
	 */
	public static class ComputedStorage extends AbstractDerivedStorage<AbstractDerivedStorage.Config<?>> {

		/**
		 * Creates a {@link ComputedStorage} from configuration.
		 */
		@CalledByReflection
		public ComputedStorage(InstantiationContext context, AbstractDerivedStorage.Config<?> config) {
			super(context, config);
		}

		@Override
		public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
			return Boolean.TRUE;
		}
	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestFallbackStorageOverride.class));
	}

}
