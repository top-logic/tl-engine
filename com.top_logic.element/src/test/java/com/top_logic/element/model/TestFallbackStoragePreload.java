/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.LoggingDataSourceProxy.StatementAnalyzer;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributePreload;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.kbbased.storage.AbstractDerivedStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.ReverseStorage;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.FlexAttributeFetch;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.export.PreloadOperation;
import com.top_logic.model.export.Preloader;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test of the preload of attributes with {@link AttributeWithFallbackStorage}, and of attributes that
 * have another storage in a subtype.
 *
 * <p>
 * The tests access objects in an old revision, which are not in the cache unless they are loaded
 * there.
 * </p>
 *
 * @see StorageImplementation#getPreload()
 * @see StorageImplementation#getReversePreload()
 */
@SuppressWarnings("javadoc")
public class TestFallbackStoragePreload extends TestWithModelExtension {

	private static final String MODULE = TestFallbackStoragePreload.class.getName();

	private static final String TARGET = "Target";

	private static final String ITEM = "Item";

	/** Type with the attributes of {@link #ITEM} that {@link #BASE} defines, but other storages. */
	private static final String OTHER_ITEM = "OtherItem";

	/** Abstract type of {@link #ITEM} and {@link #OTHER_ITEM}. */
	private static final String BASE = "Base";

	private static final String STORAGE_SUFFIX = "Storage";

	private static final String FALLBACK_SUFFIX = "Fallback";

	private static final String SINGLE = "single";

	private static final String MULTI = "multi";

	/** Reference whose storage attribute is abstract in the type defining it. */
	private static final String OVERRIDDEN = "overridden";

	/** Reference whose fallback attribute is {@link #SINGLE}. */
	private static final String CHAIN = "chain";

	/** Inverse reference of {@link #SINGLE}. */
	private static final String SINGLE_REFERERS = "singleReferers";

	/** Reference whose fallback attribute is its own inverse reference. */
	private static final String LOOP = "loop";

	/** Inverse reference of {@link #LOOP}. */
	private static final String LOOP_INVERSE = "loopInverse";

	/**
	 * Abstract reference that is a reference with fallback in {@link #ITEM} and a stored reference in
	 * {@link #OTHER_ITEM}.
	 */
	private static final String MIXED = "mixed";

	/** Inverse reference of {@link #MIXED}. */
	private static final String MIXED_REFERERS = "mixedReferers";

	/** Reference with fallback in {@link #BASE}, whose storage attribute each subtype defines. */
	private static final String SPLIT = "split";

	/** Attribute with a {@link MarkedStorage}, that {@link #OTHER_ITEM} computes. */
	private static final String STORED = "stored";

	/** Reference of {@link #COLUMN_BASE} that all subtypes store in the same column. */
	private static final String COLUMN = "column";

	private static final String COLUMN_BASE = "ColumnBase";

	private static final String COLUMN_TARGET = "ColumnTarget";

	private static final String COLUMN_ITEM = "ColumnItem";

	private static final String OTHER_COLUMN_ITEM = "OtherColumnItem";

	private static final String TEXT = "text";

	/** Attribute whose fallback attribute is {@link #CYCLE_B}. */
	private static final String CYCLE_A = "cycleA";

	/** Attribute whose fallback attribute is {@link #CYCLE_A}. */
	private static final String CYCLE_B = "cycleB";

	/** Attribute with a storage attribute that is never empty. */
	private static final String FILLED = "filled";

	/** Attribute with the fallback attribute of {@link #FILLED}, but a storage attribute that can be empty. */
	private static final String FLAG = "flag";

	private final List<TLObject> _created = new ArrayList<>();

	private TLObject _explicit;

	private TLObject _inherited;

	/** Instance of {@link #OTHER_ITEM}. */
	private TLObject _other;

	private TLObject _otherTarget;

	private TLObject _explicitTarget;

	private TLObject _inheritedTarget;

	private Revision _revision;

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = beginTX()) {
			for (TLObject obj : _created) {
				obj.tDelete();
			}
			tx.commit();
		}
		_created.clear();
		super.tearDown();
	}

	public void testSingle() {
		createReferences(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, false);
		checkPreload(SINGLE, false);
	}

	public void testSingleReverse() {
		createReferences(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, false);
		checkReversePreload(SINGLE);
	}

	public void testMulti() {
		createReferences(MULTI + STORAGE_SUFFIX, MULTI + FALLBACK_SUFFIX, true);
		checkPreload(MULTI, true);
	}

	public void testMultiReverse() {
		createReferences(MULTI + STORAGE_SUFFIX, MULTI + FALLBACK_SUFFIX, true);
		checkReversePreload(MULTI);
	}

	/**
	 * The storage attribute is preloaded with the storage it has in the type of the reference.
	 */
	public void testOverriddenStorageAttribute() {
		createReferences(OVERRIDDEN + STORAGE_SUFFIX, OVERRIDDEN + FALLBACK_SUFFIX, false);
		checkPreload(OVERRIDDEN, false);
	}

	public void testOverriddenStorageAttributeReverse() {
		createReferences(OVERRIDDEN + STORAGE_SUFFIX, OVERRIDDEN + FALLBACK_SUFFIX, false);
		checkReversePreload(OVERRIDDEN);
	}

	/**
	 * A fallback attribute with a fallback of its own is preloaded with its fallback.
	 */
	public void testChain() {
		createReferences(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, false);
		checkPreload(CHAIN, false);
	}

	public void testChainReverse() {
		createReferences(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, false);
		checkReversePreload(CHAIN);
	}

	/**
	 * The inverse of a reference with fallback is preloaded with the objects referring to an object
	 * through their explicit or inherited value.
	 */
	public void testInverseReference() {
		createReferences(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, false);
		TLStructuredTypePart inverse = part(TARGET, SINGLE_REFERERS);
		assertTrue(inverse.getStorageImplementation() instanceof ReverseStorage<?>);

		TLObject explicitTarget = inRevision(_explicitTarget);
		TLObject inheritedTarget = inRevision(_inheritedTarget);
		assertNotCached(_explicit);
		assertNotCached(_inherited);
		try (PreloadContext context = new PreloadContext()) {
			MetaElementUtil.preloadAttribute(context, Set.of(explicitTarget, inheritedTarget), inverse);
			assertEquals(Set.of(assertCached(_explicit)), explicitTarget.tValue(inverse));
			assertEquals(Set.of(assertCached(_inherited)), inheritedTarget.tValue(inverse));
		}
	}

	/**
	 * The preload ends for attributes that are fallback or inverse of each other.
	 */
	public void testCycle() {
		assertEquals(Set.of(FlexAttributeFetch.INSTANCE), Set.copyOf(operations(preload(ITEM, CYCLE_A))));
		assertEquals(Set.of(FlexAttributeFetch.INSTANCE), Set.copyOf(operations(preload(ITEM, CYCLE_B))));

		for (String name : List.of(LOOP, LOOP_INVERSE)) {
			StorageImplementation storage = AttributeOperations.getStorageImplementation(part(ITEM, name));
			assertFalse(operations(storage.getPreload()).isEmpty());
			assertFalse(operations(storage.getReversePreload()).isEmpty());
		}
	}

	/**
	 * Reading the preloaded values of an attribute stored in its own database rows causes no query.
	 */
	public void testText() {
		TLObject explicit;
		TLObject inherited;
		TLObject notPreloaded;
		try (Transaction tx = beginTX()) {
			explicit = create(ITEM);
			explicit.tUpdateByName(TEXT + STORAGE_SUFFIX, "explicit");
			inherited = create(ITEM);
			inherited.tUpdateByName(TEXT + FALLBACK_SUFFIX, "inherited");
			notPreloaded = create(ITEM);
			notPreloaded.tUpdateByName(TEXT + FALLBACK_SUFFIX, "other");
			tx.commit();
			_revision = tx.getCommitRevision();
		}
		commitNextRevision();

		TLStructuredTypePart text = part(ITEM, TEXT);
		TLObject oldExplicit = inRevision(explicit);
		TLObject oldInherited = inRevision(inherited);
		TLObject oldNotPreloaded = inRevision(notPreloaded);
		// Load the types of the objects.
		for (TLObject object : List.of(oldExplicit, oldInherited, oldNotPreloaded)) {
			assertEquals(type(ITEM), object.tType());
		}

		int queriesPerObject = countQueries(() -> assertEquals("other", oldNotPreloaded.tValue(text)));
		assertTrue("Test is senseless, if the value is loaded with the object.", queriesPerObject > 0);

		try (PreloadContext context = new PreloadContext()) {
			assertEquals("The values of all objects are loaded at once.", queriesPerObject, countQueries(
				() -> MetaElementUtil.preloadAttribute(context, List.of(oldExplicit, oldInherited), text)));
			assertEquals("Reading a preloaded value causes no query.", 0, countQueries(() -> {
				assertEquals("explicit", oldExplicit.tValue(text));
				assertEquals("inherited", oldInherited.tValue(text));
			}));
		}
	}

	/**
	 * The fallback attribute is only preloaded, if the fallback value can apply.
	 */
	public void testFallbackNeverApplies() {
		assertTrue(canInherit(FLAG));
		assertEquals(List.of(FlexAttributeFetch.INSTANCE, MarkedStorage.PRELOAD), operations(preload(ITEM, FLAG)));

		assertFalse(canInherit(FILLED));
		assertEquals(List.of(FlexAttributeFetch.INSTANCE), operations(preload(ITEM, FILLED)));
	}

	/**
	 * Each object is preloaded with the storage that its type defines for an abstract attribute.
	 */
	public void testAbstractAttribute() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		checkMixedPreload(MIXED, (context, objects) -> MetaElementUtil.preloadAttribute(context, objects,
			part(BASE, MIXED)));
	}

	/**
	 * The attribute of one type is also used for objects of other types.
	 */
	public void testOverrideOfOtherType() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		checkMixedPreload(MIXED, (context, objects) -> MetaElementUtil.preloadAttribute(context, objects,
			part(OTHER_ITEM, MIXED)));
	}

	public void testAbstractAttributeByName() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		checkMixedPreload(MIXED, (context, objects) -> MetaElementUtil.preloadAttribute(context, objects, MIXED));
	}

	/**
	 * The preload of a table column.
	 */
	public void testAbstractAttributeInColumn() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		checkMixedPreload(MIXED, (context, objects) -> {
			Preloader preloader = new Preloader();
			CompatibilityService.getInstance().preloadContribution(part(BASE, MIXED)).contribute(preloader);
			preloader.prepare(context, objects);
		});
	}

	public void testAbstractAttributeReverse() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		checkMixedReversePreload(MIXED);
	}

	/**
	 * The inverse of an abstract reference is preloaded through all its overrides.
	 */
	public void testInverseOfAbstractReference() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		TLStructuredTypePart inverse = part(TARGET, MIXED_REFERERS);
		checkMixedReferers(
			(context, targets) -> MetaElementUtil.preloadAttribute(context, targets, inverse),
			target -> target.tValue(inverse));
	}

	/**
	 * Navigating the inverse of an abstract reference backwards leads to the values that the
	 * reference has in the type of each object.
	 */
	public void testInverseOfAbstractReferenceReverse() {
		createMixed(SINGLE + STORAGE_SUFFIX, SINGLE + FALLBACK_SUFFIX, MIXED);
		checkMixedPreload(MIXED, (context, objects) -> MetaElementUtil.reversePreloadAttribute(context, objects,
			part(TARGET, MIXED_REFERERS)));
	}

	/**
	 * The storage attribute of an inherited attribute with fallback is preloaded with the storage it
	 * has in the type of each object.
	 */
	public void testStorageAttributePerType() {
		createMixed(SPLIT + STORAGE_SUFFIX, SPLIT + FALLBACK_SUFFIX, SPLIT + STORAGE_SUFFIX);
		checkMixedPreload(SPLIT, (context, objects) -> MetaElementUtil.preloadAttribute(context, objects,
			part(BASE, SPLIT)));
	}

	public void testStorageAttributePerTypeReverse() {
		createMixed(SPLIT + STORAGE_SUFFIX, SPLIT + FALLBACK_SUFFIX, SPLIT + STORAGE_SUFFIX);
		checkMixedReversePreload(SPLIT);
	}

	/**
	 * The preload of a stored attribute is not run on objects whose type computes the value.
	 */
	public void testComputedOverride() {
		TLObject item;
		TLObject other;
		try (Transaction tx = beginTX()) {
			item = create(ITEM);
			other = create(OTHER_ITEM);
			tx.commit();
		}
		for (String type : List.of(BASE, OTHER_ITEM)) {
			MarkedStorage.PRELOADED.clear();
			try (PreloadContext context = new PreloadContext()) {
				MetaElementUtil.preloadAttribute(context, List.of(item, other), part(type, STORED));
			}
			assertEquals(List.of(item), MarkedStorage.PRELOADED);
		}
	}

	/**
	 * Without an override, the preload is the one of the storage.
	 */
	public void testNoOverride() {
		assertEquals(List.of(FlexAttributeFetch.INSTANCE),
			operations(AttributePreload.preload(part(BASE, TEXT + STORAGE_SUFFIX))));
		TLStructuredTypePart stored = part(BASE, SINGLE + STORAGE_SUFFIX);
		assertEquals(operations(AttributeOperations.getStorageImplementation(stored).getPreload()),
			operations(AttributePreload.preload(stored)));
	}

	/**
	 * Objects of different types that store an attribute in the same way are loaded at once.
	 */
	public void testSameStorageInAllTypes() {
		List<TLObject> sameType = new ArrayList<>();
		List<TLObject> differentTypes = new ArrayList<>();
		try (Transaction tx = beginTX()) {
			sameType.add(createWithColumn(COLUMN_ITEM));
			sameType.add(createWithColumn(COLUMN_ITEM));
			differentTypes.add(createWithColumn(COLUMN_ITEM));
			differentTypes.add(createWithColumn(OTHER_COLUMN_ITEM));
			tx.commit();
			_revision = tx.getCommitRevision();
		}
		commitNextRevision();

		int expected = countColumnPreload(sameType, part(COLUMN_ITEM, COLUMN));
		assertTrue("Test is senseless, if nothing is loaded.", expected > 0);
		assertEquals(expected, countColumnPreload(differentTypes, part(COLUMN_BASE, COLUMN)));
	}

	private TLObject createWithColumn(String type) {
		TLObject result = create(type);
		result.tUpdateByName(COLUMN, create(COLUMN_TARGET));
		return result;
	}

	private int countColumnPreload(List<TLObject> objects, TLStructuredTypePart column) {
		List<TLObject> oldObjects = objects.stream().map(this::inRevision).toList();
		// Load the types of the objects.
		oldObjects.forEach(TLObject::tType);
		try (PreloadContext context = new PreloadContext()) {
			int result = countQueries(() -> MetaElementUtil.preloadAttribute(context, oldObjects, column));
			assertEquals("Reading a preloaded value causes no query.", 0,
				countQueries(() -> oldObjects.forEach(object -> assertNotNull(object.tValue(column)))));
			return result;
		}
	}

	/**
	 * {@link #createReferences(String, String, boolean) Creates} instances of {@link #ITEM}, and an
	 * instance of {@link #OTHER_ITEM} with a value in the given attribute.
	 */
	private void createMixed(String storageAttribute, String fallbackAttribute, String otherAttribute) {
		try (Transaction tx = beginTX()) {
			_otherTarget = create(TARGET);
			_other = create(OTHER_ITEM);
			_other.tUpdateByName(otherAttribute, _otherTarget);
			tx.commit();
		}
		createReferences(storageAttribute, fallbackAttribute, false);
	}

	private void checkMixedPreload(String name, BiConsumer<PreloadContext, List<TLObject>> preload) {
		TLObject explicit = inRevision(_explicit);
		TLObject inherited = inRevision(_inherited);
		TLObject other = inRevision(_other);
		assertNotCached(_explicitTarget);
		assertNotCached(_inheritedTarget);
		assertNotCached(_otherTarget);
		TLStructuredTypePart reference = part(BASE, name);
		try (PreloadContext context = new PreloadContext()) {
			preload.accept(context, List.of(other, explicit, inherited));
			assertEquals(assertCached(_explicitTarget), explicit.tValue(reference));
			assertEquals(assertCached(_inheritedTarget), inherited.tValue(reference));
			assertEquals(assertCached(_otherTarget), other.tValue(reference));
		}
	}

	private void checkMixedReversePreload(String name) {
		TLReference reference = (TLReference) part(BASE, name);
		checkMixedReferers(
			(context, targets) -> MetaElementUtil.reversePreloadAttribute(context, targets, reference),
			target -> target.tReferers(reference));
	}

	private void checkMixedReferers(BiConsumer<PreloadContext, List<TLObject>> preload,
			Function<TLObject, Object> referers) {
		TLObject explicitTarget = inRevision(_explicitTarget);
		TLObject inheritedTarget = inRevision(_inheritedTarget);
		TLObject otherTarget = inRevision(_otherTarget);
		assertNotCached(_explicit);
		assertNotCached(_inherited);
		assertNotCached(_other);
		try (PreloadContext context = new PreloadContext()) {
			preload.accept(context, List.of(explicitTarget, inheritedTarget, otherTarget));
			assertEquals(Set.of(assertCached(_explicit)), referers.apply(explicitTarget));
			assertEquals(Set.of(assertCached(_inherited)), referers.apply(inheritedTarget));
			assertEquals(Set.of(assertCached(_other)), referers.apply(otherTarget));
		}
	}

	/**
	 * Creates an object with a value in the given storage attribute, and one with a value in the
	 * given fallback attribute only.
	 */
	private void createReferences(String storageAttribute, String fallbackAttribute, boolean multiple) {
		try (Transaction tx = beginTX()) {
			_explicitTarget = create(TARGET);
			_inheritedTarget = create(TARGET);
			_explicit = create(ITEM);
			_explicit.tUpdateByName(storageAttribute, value(_explicitTarget, multiple));
			_inherited = create(ITEM);
			_inherited.tUpdateByName(fallbackAttribute, value(_inheritedTarget, multiple));
			tx.commit();
			_revision = tx.getCommitRevision();
		}
		commitNextRevision();
	}

	private void checkPreload(String name, boolean multiple) {
		TLReference reference = reference(name);
		TLObject explicit = inRevision(_explicit);
		TLObject inherited = inRevision(_inherited);
		assertNotCached(_explicitTarget);
		assertNotCached(_inheritedTarget);
		try (PreloadContext context = new PreloadContext()) {
			MetaElementUtil.preloadAttribute(context, Set.of(explicit, inherited), reference);
			assertEquals(value(assertCached(_explicitTarget), multiple), explicit.tValue(reference));
			assertEquals(value(assertCached(_inheritedTarget), multiple), inherited.tValue(reference));
		}
	}

	private void checkReversePreload(String name) {
		TLReference reference = reference(name);
		TLObject explicitTarget = inRevision(_explicitTarget);
		TLObject inheritedTarget = inRevision(_inheritedTarget);
		assertNotCached(_explicit);
		assertNotCached(_inherited);
		try (PreloadContext context = new PreloadContext()) {
			MetaElementUtil.reversePreloadAttribute(context, Set.of(explicitTarget, inheritedTarget), reference);
			assertEquals(Set.of(assertCached(_explicit)), explicitTarget.tReferers(reference));
			assertEquals(Set.of(assertCached(_inherited)), inheritedTarget.tReferers(reference));
		}
	}

	private static Object value(TLObject target, boolean multiple) {
		return multiple ? Set.of(target) : target;
	}

	/**
	 * Commits a change, so that {@link #_revision} is not the current revision.
	 */
	private void commitNextRevision() {
		try (Transaction tx = beginTX()) {
			create(TARGET);
			tx.commit();
		}
	}

	private TLObject inRevision(TLObject object) {
		return _kb.resolveObjectKey(key(object)).getWrapper();
	}

	private void assertNotCached(TLObject object) {
		assertNull("Test is senseless, if the object is already loaded.", _kb.resolveCachedObjectKey(key(object)));
	}

	private TLObject assertCached(TLObject object) {
		KnowledgeItem cached = _kb.resolveCachedObjectKey(key(object));
		assertNotNull("The object is not preloaded.", cached);
		return cached.getWrapper();
	}

	private ObjectKey key(TLObject object) {
		return KBUtils.createHistoricObjectKey(object.tId(), _revision.getCommitNumber());
	}

	/**
	 * The number of database queries the given operation makes.
	 */
	private int countQueries(Runnable operation) {
		ConnectionPool pool = ((DBKnowledgeBase) _kb).getConnectionPool();
		LoggingDataSourceProxy dataSource = (LoggingDataSourceProxy) pool.getDataSource();
		AtomicInteger queries = new AtomicInteger();
		Thread testThread = Thread.currentThread();
		StatementAnalyzer counter = (sql, elapsed, rows, calls) -> {
			if (Thread.currentThread() == testThread) {
				queries.addAndGet(calls);
			}
		};

		StatementAnalyzer before = dataSource.getAnalyzer();
		dataSource.setAnalyzer(counter);
		// Only connections created while an analyzer is installed report their statements.
		pool.clear();
		try {
			operation.run();
		} finally {
			dataSource.setAnalyzer(before);
			pool.clear();
		}
		return queries.get();
	}

	private static PreloadContribution preload(String typeName, String attribute) {
		return AttributeOperations.getStorageImplementation(part(typeName, attribute)).getPreload();
	}

	private static List<PreloadOperation> operations(PreloadContribution contribution) {
		List<PreloadOperation> result = new ArrayList<>();
		contribution.contribute(result::add);
		return result;
	}

	private static boolean canInherit(String attribute) {
		return ((StorageWithFallback) part(ITEM, attribute).getStorageImplementation()).canInherit();
	}

	private static TLReference reference(String name) {
		return (TLReference) part(ITEM, name);
	}

	private static TLStructuredTypePart part(String typeName, String name) {
		return type(typeName).getPartOrFail(name);
	}

	private TLObject create(String typeName) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(typeName));
		_created.add(result);
		return result;
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	/**
	 * {@link PrimitiveStorage} whose preload can be told apart from that of other attributes.
	 */
	public static class MarkedStorage extends PrimitiveStorage<PrimitiveStorage.Config<?>> {

		/**
		 * The operation contributed by {@link #getPreload()}.
		 */
		static final PreloadOperation PRELOAD = new PreloadOperation() {
			@Override
			public void prepare(PreloadContext context, Collection<?> baseObjects) {
				PRELOADED.addAll(baseObjects);
			}
		};

		/**
		 * The objects on which {@link #PRELOAD} was run.
		 */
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
			return PRELOAD;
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
			return "computed";
		}
	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestFallbackStoragePreload.class));
	}

}
