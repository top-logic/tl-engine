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

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.LoggingDataSourceProxy.StatementAnalyzer;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.meta.StorageImplementation;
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
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test of the preload of attributes with {@link AttributeWithFallbackStorage}.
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
				// Only its presence is checked.
			}
		};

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

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestFallbackStoragePreload.class));
	}

}
