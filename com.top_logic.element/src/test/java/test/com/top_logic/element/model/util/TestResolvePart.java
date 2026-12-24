/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.model.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import junit.framework.Test;

import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.kbbased.ConfiguredAttributeImpl;
import com.top_logic.element.model.DefaultModelFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.knowledge.wrap.exceptions.WrapperRuntimeException;
import com.top_logic.model.StorageDetail;
import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.cache.PartAccess;
import com.top_logic.model.cache.TLModelCacheEntry;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.cache.TLModelOperations;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test for {@link TLModelOperations#resolvePart(TLStructuredType, TLStructuredTypePart)} and its
 * caching in {@link TLModelCacheEntry}.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestResolvePart extends TLModelTest {

	private static final String MODULE = "testResolvePart";

	private static final Pattern RESOLVED_PARTS_COUNT = Pattern.compile("resolvedParts = (\\d+)");

	private Revision _preSetUpRevision;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_preSetUpRevision = HistoryUtils.getSessionRevision();
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			extendModel(ClassRelativeBinaryContent.withSuffix(TestResolvePart.class, "model.xml"));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		KBUtils.revert(kb(), _preSetUpRevision);
		super.tearDown();
	}

	public void testCacheActive() {
		assertTrue("The test requires the model cache.", cache() instanceof TLModelCacheEntry);
	}

	public void testOverrideInActualType() {
		assertSame(attr(sub(), "a"), cache().resolvePart(sub(), attr(base(), "a")));
		assertNotSame(attr(base(), "a"), attr(sub(), "a"));
	}

	public void testInheritedPart() {
		assertSame(attr(base(), "b"), cache().resolvePart(sub(), attr(base(), "b")));
	}

	public void testOverrideAccessingSuperType() {
		assertSame(attr(base(), "a"), cache().resolvePart(base(), attr(sub(), "a")));
	}

	public void testOwnPart() {
		assertSame(attr(sub(), "a"), cache().resolvePart(sub(), attr(sub(), "a")));
	}

	public void testUnrelatedType() {
		assertNull(cache().resolvePart(other(), attr(base(), "a")));
	}

	public void testCached() {
		TLStructuredTypePart first = cache().resolvePart(sub(), attr(base(), "a"));
		int count = resolvedPartsCount();
		assertSame(first, cache().resolvePart(sub(), attr(base(), "a")));
		assertEquals(count, resolvedPartsCount());
	}

	public void testUnrelatedTypeCached() {
		int before = resolvedPartsCount();
		assertNull(cache().resolvePart(other(), attr(base(), "a")));
		int afterFirst = resolvedPartsCount();
		assertEquals("The result for an unrelated type is not cached.", before + 1, afterFirst);
		assertNull(cache().resolvePart(other(), attr(base(), "a")));
		assertEquals("The result for an unrelated type is computed again.", afterFirst, resolvedPartsCount());
	}

	/**
	 * Tests that a thread accessing the shared cache does not wait for the lock of the cache.
	 */
	public void testReadWithoutLock() throws InterruptedException {
		TLStructuredTypePart part = attr(base(), "a");
		TLModelOperations cache = cache();
		cache.getAttribute(base(), "a");

		synchronized (cache) {
			inParallel(() -> {
				assertSame(part, cache().getAttribute(base(), "a"));
				assertSame(part, cache().resolvePart(base(), part));
				assertTrue(cache().getAllAttributes(base()).contains(part));
				assertTrue(cache().getSuperClasses(sub()).contains(base()));
			}).check(10_000);
		}
	}

	public void testInvalidationOnModelChange() {
		TLStructuredTypePart baseB = attr(base(), "b");
		assertSame(baseB, cache().resolvePart(sub(), baseB));

		TLStructuredTypePart subB;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			subB = TLModelUtil.addProperty(sub(), "b", baseB.getType());
			tx.commit();
		}
		assertSame(sub(), subB.getOwner());
		assertSame(baseB, subB.getDefinition());
		assertSame(subB, cache().resolvePart(sub(), baseB));
	}

	public void testReadThroughOverride() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject obj = getFactory().createObject(sub());
			obj.tUpdate(attr(sub(), "a"), "value");
			assertEquals("value", obj.tValue(attr(base(), "a")));
			assertEquals("value", obj.tValue(attr(sub(), "a")));
			tx.rollback();
		}
	}

	public void testAccessOfOverride() {
		PartAccess access = cache().getPartAccess(sub(), attr(base(), "a"));
		assertTrue(access.isValid());
		assertSame(attr(sub(), "a"), access.getPart());
		assertSame(attr(sub(), "a").getStorageImplementation(), access.getStorage());
		assertSame("The access is not cached.", access, cache().getPartAccess(sub(), attr(base(), "a")));
	}

	/**
	 * Tests that an uncommitted override is only used in its transaction.
	 */
	public void testUncommittedOverride() throws InterruptedException {
		TLStructuredTypePart baseB = attr(base(), "b");
		PartAccess committed = cache().getPartAccess(sub(), baseB);
		assertSame(baseB, committed.getPart());

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject obj = getFactory().createObject(sub());
			obj.tUpdate(baseB, "value");
			assertSame(baseB, cache().getPartAccess(sub(), baseB).getPart());

			TLStructuredTypePart subB = TLModelUtil.addProperty(sub(), "b", baseB.getType());
			assertSame(subB, cache().getPartAccess(sub(), baseB).getPart());
			assertEquals("value", obj.tValue(baseB));
			assertEquals("value", obj.tValueByName("b"));

			inParallel(() -> assertSame(committed, cache().getPartAccess(sub(), baseB))).check(10_000);
			tx.rollback();
		}
		assertSame(committed, cache().getPartAccess(sub(), baseB));
	}

	/**
	 * Tests that accessing a deleted part fails, although its access was cached before.
	 */
	public void testDeletedPart() {
		TLObject obj;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			obj = getFactory().createObject(sub());
			obj.tUpdate(attr(base(), "b"), "value");
			tx.commit();
		}
		TLStructuredTypePart baseB = attr(base(), "b");
		assertEquals("value", obj.tValue(baseB));

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			baseB.tDelete();
			assertDeleted(obj, baseB);
			tx.rollback();
		}
		assertEquals("value", obj.tValue(baseB));

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			baseB.tDelete();
			tx.commit();
		}
		assertDeleted(obj, baseB);
	}

	private void assertDeleted(TLObject obj, TLStructuredTypePart part) {
		try {
			obj.tValue(part);
		} catch (WrapperRuntimeException ex) {
			assertContains("deleted", ex.getMessage());
			return;
		}
		fail("Access to a deleted part must fail.");
	}

	/**
	 * Tests that a value of a former version of an object is read with a part of the current model.
	 */
	public void testHistoricObject() {
		TLStructuredTypePart baseA = attr(base(), "a");
		TLObject obj;
		Revision before;
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			obj = getFactory().createObject(sub());
			obj.tUpdate(baseA, "before");
			tx.commit();
			before = tx.getCommitRevision();
		}
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			obj.tUpdate(baseA, "after");
			tx.commit();
		}
		TLObject historic = WrapperHistoryUtils.getWrapper(before, obj);
		assertEquals("before", historic.tValue(baseA));
		assertEquals("before", historic.tValueByName("a"));
		assertEquals("after", obj.tValue(baseA));
	}

	/**
	 * Tests that a discarded storage is not used any longer in the transaction that discards it.
	 */
	public void testDiscardedStorage() throws InterruptedException {
		TLStructuredTypePart baseA = attr(base(), "a");
		StorageDetail committed = cache().getPartAccess(base(), baseA).getStorage();

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			// Create the transaction-local cache.
			getFactory().createObject(base());
			assertSame(committed, cache().getPartAccess(base(), baseA).getStorage());

			((ConfiguredAttributeImpl) baseA).discardStorageImplementation();
			StorageDetail recomputed = cache().getPartAccess(base(), baseA).getStorage();
			assertNotSame(committed, recomputed);
			assertSame(baseA.getStorageImplementation(), recomputed);

			inParallel(() -> assertSame(committed, cache().getPartAccess(base(), baseA).getStorage())).check(10_000);
			tx.rollback();
		}
		assertSame(committed, cache().getPartAccess(base(), baseA).getStorage());
	}

	/**
	 * Tests that a composition is found that is created in the same transaction after the containers
	 * have been looked up.
	 */
	public void testCompositionCreatedAfterLookup() {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			// Containers are only resolved in the application model.
			TLModule module = TLModelUtil.addModule(ModelService.getApplicationModel(), MODULE + "Composition");
			TLClass containerType = TLModelUtil.addClass(module, "Container");
			TLClass contentType = TLModelUtil.addClass(module, "Content");
			TLObject container = getFactory().createObject(containerType);
			TLObject content = getFactory().createObject(contentType);
			assertNull(content.tContainer());

			TLAssociation association = TLModelUtil.addAssociation(module, "Contents");
			TLModelUtil.addEnd(association, "container", containerType);
			TLAssociationEnd end = TLModelUtil.addEnd(association, "contents", contentType);
			end.setComposite(true);
			TLReference contents = TLModelUtil.addReference(containerType, "contents", end);
			container.tUpdate(contents, content);

			assertSame(container, content.tContainer());
			tx.rollback();
		}
	}

	/**
	 * Tests that threads always see the model of their revision, while overrides are created and
	 * deleted.
	 */
	public void testReadDuringModelChanges() throws InterruptedException {
		TLStructuredTypePart baseB = attr(base(), "b");
		AtomicBoolean stop = new AtomicBoolean();
		AtomicInteger reads = new AtomicInteger();
		List<TestFuture> readers = new ArrayList<>();
		for (int n = 0; n < 4; n++) {
			readers.add(inParallel(() -> {
				while (!stop.get()) {
					ThreadContext.inSystemContext(TestResolvePart.class, () -> {
						HistoryUtils.updateSessionRevision();
						for (int r = 0; r < 10; r++) {
							TLStructuredTypePart expected = TLModelOperations.INSTANCE.getAttribute(sub(), "b");
							PartAccess access = cache().getPartAccess(sub(), baseB);
							assertSame(expected, access.getPart());
							// Threads may create equivalent storages for the same part.
							assertSame(expected.getStorageImplementation().getClass(), access.getStorage().getClass());
							reads.incrementAndGet();
						}
					});
				}
			}));
		}
		try {
			for (int n = 0; n < 25; n++) {
				try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
					TLStructuredTypePart subB = attr(sub(), "b");
					if (subB == baseB) {
						TLModelUtil.addProperty(sub(), "b", baseB.getType());
					} else {
						subB.tDelete();
					}
					tx.commit();
				}
			}
		} finally {
			stop.set(true);
		}
		for (TestFuture reader : readers) {
			reader.check(10_000);
		}
		assertTrue("Nothing was read.", reads.get() > 0);
	}

	private int resolvedPartsCount() {
		Matcher matcher = RESOLVED_PARTS_COUNT.matcher(cache().toString());
		assertTrue("No resolved parts count in: " + cache(), matcher.find());
		return Integer.parseInt(matcher.group(1));
	}

	private TLStructuredTypePart attr(TLClass type, String name) {
		TLStructuredTypePart result = type.getPart(name);
		assertNotNull(result);
		return result;
	}

	private TLClass base() {
		return type(MODULE, "Base");
	}

	private TLClass sub() {
		return type(MODULE, "Sub");
	}

	private TLClass other() {
		return type(MODULE, "Other");
	}

	private TLModelOperations cache() {
		return TLModelCacheService.getOperations();
	}

	private KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	@Override
	protected TLModel setUpModel() {
		return TLModelTestUtil.createTLModelInTransaction(kb());
	}

	@Override
	protected TLFactory setUpFactory() {
		return new DefaultModelFactory();
	}

	@Override
	protected void tearDownModel() {
		// Model changes are reverted in tearDown().
	}

	public static Test suite() {
		Test modelTest = ServiceTestSetup.createSetup(TestResolvePart.class, ModelService.Module.INSTANCE);
		Test kbTest = KBSetup.getSingleKBTest(modelTest);
		return TestUtils.doNotMerge(kbTest);
	}

}
