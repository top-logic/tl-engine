/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta.kbbased.storage;

import static com.top_logic.knowledge.search.ExpressionFactory.*;
import static com.top_logic.knowledge.service.KBUtils.*;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.TestModuleUtil;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.col.NameValueBuffer;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.blob.BlobBinaryData;
import com.top_logic.basic.io.blob.BlobInfo;
import com.top_logic.basic.io.blob.BlobStore;
import com.top_logic.basic.io.blob.BlobStoreService;
import com.top_logic.basic.io.blob.FileSystemBlobStore;
import com.top_logic.dob.attr.BinaryAttributeKind;
import com.top_logic.element.meta.kbbased.storage.AssociationQueryBasedStorage;
import com.top_logic.element.meta.kbbased.storage.BinaryCollectionStorage;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.TLBinaryStorage;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.util.model.ModelService;

/**
 * Test of the {@link TLBinaryStorage} annotation on binary attributes stored in the table of
 * dynamic binary values.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestDynamicBinaryStorage extends BasicTestCase {

	private static final Class<TestDynamicBinaryStorage> THIS_CLASS = TestDynamicBinaryStorage.class;

	private static final String MODULE_NAME = THIS_CLASS.getSimpleName();

	private static final String TYPE_NAME = "Node";

	private static final String PLAIN_ATTRIBUTE = "plain";

	private static final String ANNOTATED_ATTRIBUTE = "annotated";

	private static final String STORE_ONLY_ATTRIBUTE = "storeOnly";

	private static final String INLINE_ATTRIBUTE = "inline";

	private static final String REF_ATTRIBUTE = "ref";

	private static final String REF_FILES_ATTRIBUTE = "refFiles";

	private static final String INLINE_FILES_ATTRIBUTE = "inlineFiles";

	private static final String PLAIN_FILES_ATTRIBUTE = "plainFiles";

	private static final String OTHER_STORE = "other";

	/** Larger than the default threshold of 64 KB. */
	private static final int LARGE = 70 * 1024;

	private File _root;

	private BlobStoreService _service;

	private BlobStoreService _formerService;

	private TLObject _node;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_root = createdCleanTestDir("dynamic-binary-storage");
		_service = newService();
		_formerService = TestModuleUtil.installNewInstance(BlobStoreService.Module.INSTANCE, _service);
		inTransaction(() -> _node = DynamicModelService.getInstance().createObject(getNodeType()));
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> _node.tDelete());
		TestModuleUtil.installNewInstance(BlobStoreService.Module.INSTANCE, _formerService);
		for (BlobStore store : _service.getStores().values()) {
			store.close();
		}
		FileUtilities.deleteR(_root);
		super.tearDown();
	}

	private BlobStoreService newService() {
		BlobStoreService.Config<?> config = TypedConfiguration.newConfigItem(BlobStoreService.Config.class);
		config.setDefaultStore(BlobStoreService.DEFAULT_STORE_NAME);
		for (String name : List.of(BlobStoreService.DEFAULT_STORE_NAME, OTHER_STORE)) {
			FileSystemBlobStore.Config<?> storeConfig =
				TypedConfiguration.newConfigItem(FileSystemBlobStore.Config.class);
			storeConfig.setName(name);
			storeConfig.setRoot(new File(_root, name).getPath());
			config.getStores().put(name, storeConfig);
		}
		return (BlobStoreService) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	public void testAnnotation() {
		TLBinaryStorage annotation =
			getNodeType().getPart(ANNOTATED_ATTRIBUTE).getAnnotation(TLBinaryStorage.class);
		assertEquals(OTHER_STORE, annotation.getStore());
		assertEquals(Long.valueOf(100), annotation.getThreshold());

		TLBinaryStorage storeOnly =
			getNodeType().getPart(STORE_ONLY_ATTRIBUTE).getAnnotation(TLBinaryStorage.class);
		assertEquals(OTHER_STORE, storeOnly.getStore());
		assertNull(storeOnly.getThreshold());
		assertNull(storeOnly.getKind());

		assertEquals(BinaryAttributeKind.INLINE,
			getNodeType().getPart(INLINE_ATTRIBUTE).getAnnotation(TLBinaryStorage.class).getKind());
		assertEquals(BinaryAttributeKind.REF,
			getNodeType().getPart(REF_ATTRIBUTE).getAnnotation(TLBinaryStorage.class).getKind());
	}

	/**
	 * With the inline kind, content larger than the annotated threshold and the default threshold
	 * is stored inline, no blob is written.
	 */
	public void testInlineKind() throws IOException {
		byte[] large = randomContent(LARGE);

		store(INLINE_ATTRIBUTE, large);

		assertFalse(storedValue(INLINE_ATTRIBUTE) instanceof BlobBinaryData);
		assertContent(large, load(INLINE_ATTRIBUTE));
		assertNoBlobs();
	}

	/**
	 * With the inline kind, content of unknown size is stored inline, no blob is written.
	 */
	public void testInlineKindUnknownSize() throws IOException {
		byte[] large = randomContent(LARGE);

		inTransaction(() -> _node.tUpdateByName(INLINE_ATTRIBUTE, unknownSize(large)));

		BinaryData stored = (BinaryData) storedValue(INLINE_ATTRIBUTE);
		assertFalse(stored instanceof BlobBinaryData);
		assertEquals(LARGE, stored.getSize());
		assertContent(large, load(INLINE_ATTRIBUTE));
		assertNoBlobs();
	}

	/**
	 * With the inline kind, the content of a blob assigned from another attribute is copied into
	 * the database.
	 */
	public void testInlineKindFromBlob() throws IOException {
		byte[] content = randomContent(500);
		store(REF_ATTRIBUTE, content);
		BinaryData blob = load(REF_ATTRIBUTE);

		inTransaction(() -> _node.tUpdateByName(INLINE_ATTRIBUTE, blob));

		assertFalse(storedValue(INLINE_ATTRIBUTE) instanceof BlobBinaryData);
		assertContent(content, load(INLINE_ATTRIBUTE));
	}

	/** With the reference kind, even small content is stored in the annotated store. */
	public void testRefKind() throws IOException {
		byte[] small = randomContent(10);

		store(REF_ATTRIBUTE, small);

		BlobBinaryData stored = (BlobBinaryData) storedValue(REF_ATTRIBUTE);
		assertEquals(OTHER_STORE, stored.getStoreName());
		try (InputStream in = _service.getStore(OTHER_STORE).get(stored.getKey())) {
			assertEquals(small, StreamUtilities.readStreamContents(in));
		}
		assertContent(small, load(REF_ATTRIBUTE));
	}

	/** Content above the annotated threshold is stored in the annotated store. */
	public void testAnnotatedStoreAndThreshold() throws IOException {
		byte[] content = randomContent(500);

		store(ANNOTATED_ATTRIBUTE, content);

		BlobBinaryData stored = (BlobBinaryData) storedValue(ANNOTATED_ATTRIBUTE);
		assertEquals(OTHER_STORE, stored.getStoreName());
		try (InputStream in = _service.getStore(OTHER_STORE).get(stored.getKey())) {
			assertEquals(content, StreamUtilities.readStreamContents(in));
		}
		assertContent(content, load(ANNOTATED_ATTRIBUTE));
	}

	/** Content below the annotated threshold is stored inline. */
	public void testBelowAnnotatedThreshold() throws IOException {
		byte[] content = randomContent(50);

		store(ANNOTATED_ATTRIBUTE, content);

		assertFalse(storedValue(ANNOTATED_ATTRIBUTE) instanceof BlobBinaryData);
		assertContent(content, load(ANNOTATED_ATTRIBUTE));
	}

	/** An annotation without threshold uses the default threshold. */
	public void testStoreOnly() throws IOException {
		byte[] small = randomContent(1000);
		store(STORE_ONLY_ATTRIBUTE, small);
		assertFalse(storedValue(STORE_ONLY_ATTRIBUTE) instanceof BlobBinaryData);

		byte[] large = randomContent(LARGE);
		store(STORE_ONLY_ATTRIBUTE, large);
		assertEquals(OTHER_STORE, ((BlobBinaryData) storedValue(STORE_ONLY_ATTRIBUTE)).getStoreName());
		assertContent(large, load(STORE_ONLY_ATTRIBUTE));
	}

	/** An attribute without annotation uses the default store and threshold. */
	public void testPlain() throws IOException {
		byte[] small = randomContent(500);
		store(PLAIN_ATTRIBUTE, small);
		assertFalse(storedValue(PLAIN_ATTRIBUTE) instanceof BlobBinaryData);

		byte[] large = randomContent(LARGE);
		store(PLAIN_ATTRIBUTE, large);
		BlobBinaryData stored = (BlobBinaryData) storedValue(PLAIN_ATTRIBUTE);
		assertNull(stored.getStoreName());
		assertContent(large, load(PLAIN_ATTRIBUTE));
	}

	/**
	 * A binary value given as initial value at object creation gets the annotated settings,
	 * independent of the order of the initial values.
	 */
	public void testInitialValue() throws IOException {
		byte[] content = randomContent(500);
		BinaryData data = BinaryDataFactory.createBinaryData(content, "text/plain", "initial.txt");

		NameValueBuffer values = new NameValueBuffer();
		values.setValue(ANNOTATED_ATTRIBUTE, data);
		values.setValue(PersistentObject.TYPE_REF, getNodeType().tHandle());

		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		TLObject[] created = new TLObject[1];
		inTransaction(() -> created[0] = kb.createObject(kb.getHistoryManager().getContextBranch(),
			TLAnnotations.getTable(getNodeType()), values));
		try {
			Object stored = created[0].tHandle().getAttributeValue(ANNOTATED_ATTRIBUTE);
			assertEquals(OTHER_STORE, ((BlobBinaryData) stored).getStoreName());
			assertContent(content, (BinaryData) created[0].tValueByName(ANNOTATED_ATTRIBUTE));
		} finally {
			inTransaction(() -> created[0].tDelete());
		}
	}

	/**
	 * A binary value set in the transaction creating the object gets the annotated settings.
	 */
	public void testSetInCreateTransaction() throws IOException {
		byte[] content = randomContent(500);

		TLObject[] created = new TLObject[1];
		inTransaction(() -> {
			created[0] = DynamicModelService.getInstance().createObject(getNodeType());
			created[0].tUpdateByName(ANNOTATED_ATTRIBUTE,
				BinaryDataFactory.createBinaryData(content, "text/plain", "created.txt"));
		});
		try {
			Object stored = created[0].tHandle().getAttributeValue(ANNOTATED_ATTRIBUTE);
			assertEquals(OTHER_STORE, ((BlobBinaryData) stored).getStoreName());
			assertContent(content, (BinaryData) created[0].tValueByName(ANNOTATED_ATTRIBUTE));
		} finally {
			inTransaction(() -> created[0].tDelete());
		}
	}

	/** The files of a multi-valued attribute are placed by the annotation of the attribute. */
	public void testMultipleRefKind() throws IOException {
		byte[] small = randomContent(10);
		byte[] large = randomContent(LARGE);

		storeFiles(REF_FILES_ATTRIBUTE, small, large);

		List<BinaryData> stored = storedFiles(REF_FILES_ATTRIBUTE);
		assertEquals(2, stored.size());
		for (BinaryData file : stored) {
			assertEquals(OTHER_STORE, ((BlobBinaryData) file).getStoreName());
		}
		try (InputStream in = _service.getStore(OTHER_STORE).get(((BlobBinaryData) stored.get(0)).getKey())) {
			assertEquals(small, StreamUtilities.readStreamContents(in));
		}

		List<?> loaded = (List<?>) _node.tValueByName(REF_FILES_ATTRIBUTE);
		assertContent(small, (BinaryData) loaded.get(0));
		assertContent(large, (BinaryData) loaded.get(1));
		assertEquals("file1.txt", ((BinaryData) loaded.get(1)).getName());
		assertEquals("text/plain", ((BinaryData) loaded.get(1)).getContentType());
	}

	/** With the inline kind, also large files of a multi-valued attribute stay in the database. */
	public void testMultipleInlineKind() throws IOException {
		byte[] large = randomContent(LARGE);

		storeFiles(INLINE_FILES_ATTRIBUTE, large);

		assertFalse(storedFiles(INLINE_FILES_ATTRIBUTE).get(0) instanceof BlobBinaryData);
		assertNoBlobs();
		assertContent(large, (BinaryData) ((List<?>) _node.tValueByName(INLINE_FILES_ATTRIBUTE)).get(0));
	}

	/** Without annotation, the files of a multi-valued attribute are placed by the defaults. */
	public void testMultiplePlain() throws IOException {
		byte[] small = randomContent(10);
		byte[] large = randomContent(LARGE);

		storeFiles(PLAIN_FILES_ATTRIBUTE, small, large);

		List<BinaryData> stored = storedFiles(PLAIN_FILES_ATTRIBUTE);
		assertFalse(stored.get(0) instanceof BlobBinaryData);
		assertNull(((BlobBinaryData) stored.get(1)).getStoreName());
		assertContent(large, (BinaryData) ((List<?>) _node.tValueByName(PLAIN_FILES_ATTRIBUTE)).get(1));
	}

	/** A file taken over from another object is stored anew by the settings of its new attribute. */
	public void testMultipleCopy() throws IOException {
		byte[] content = randomContent(10);
		storeFiles(REF_FILES_ATTRIBUTE, content);
		Object source = ((List<?>) _node.tValueByName(REF_FILES_ATTRIBUTE)).get(0);

		inTransaction(() -> _node.tUpdateByName(INLINE_FILES_ATTRIBUTE, List.of(source)));

		assertFalse(storedFiles(INLINE_FILES_ATTRIBUTE).get(0) instanceof BlobBinaryData);
		assertContent(content, (BinaryData) ((List<?>) _node.tValueByName(INLINE_FILES_ATTRIBUTE)).get(0));
	}

	private void storeFiles(String attributeName, byte[]... contents) {
		List<BinaryData> files = new ArrayList<>();
		for (byte[] content : contents) {
			files.add(BinaryDataFactory.createBinaryData(content, "text/plain", "file" + files.size() + ".txt"));
		}
		inTransaction(() -> _node.tUpdateByName(attributeName, files));
	}

	/**
	 * The values stored in the rows of the given multi-valued attribute of {@link #_node}, in the
	 * order of the value.
	 */
	private List<BinaryData> storedFiles(String attributeName) {
		Object attribute = getNodeType().getPart(attributeName).getDefinition().tHandle();
		List<KnowledgeItem> rows = new ArrayList<>();
		for (KnowledgeItem row : PersistencyLayer.getKnowledgeBase()
			.search(queryUnresolved(allOf(BinaryCollectionStorage.TABLE), KnowledgeItem.class))) {
			if (row.getAttributeValue(AssociationQueryBasedStorage.OBJECT_ATTRIBUTE_NAME) == _node.tHandle()
				&& row.getAttributeValue(AssociationQueryBasedStorage.META_ATTRIBUTE_ATTRIBUTE_NAME) == attribute) {
				rows.add(row);
			}
		}
		rows.sort(Comparator.comparingInt(
			row -> ((Integer) row.getAttributeValue(BinaryCollectionStorage.SORT_ORDER_ATTRIBUTE_NAME)).intValue()));
		List<BinaryData> result = new ArrayList<>();
		for (KnowledgeItem row : rows) {
			result.add((BinaryData) row.getAttributeValue(BinaryCollectionStorage.DATA_ATTRIBUTE_NAME));
		}
		return result;
	}

	private void store(String attributeName, byte[] content) {
		inTransaction(() -> _node.tUpdateByName(attributeName,
			BinaryDataFactory.createBinaryData(content, "text/plain", attributeName + ".txt")));
	}

	private void assertNoBlobs() throws IOException {
		for (BlobStore store : _service.getStores().values()) {
			try (Stream<BlobInfo> blobs = store.list()) {
				assertEquals("Blobs in store '" + store.getName() + "'.", 0, blobs.count());
			}
		}
	}

	private static BinaryData unknownSize(byte[] content) {
		return new AbstractBinaryData() {
			@Override
			public InputStream getStream() {
				return new ByteArrayInputStream(content);
			}

			@Override
			public long getSize() {
				return -1;
			}

			@Override
			public String getName() {
				return "unknown.bin";
			}

			@Override
			public String getContentType() {
				return BinaryData.CONTENT_TYPE_OCTET_STREAM;
			}
		};
	}

	private BinaryData load(String attributeName) {
		return (BinaryData) _node.tValueByName(attributeName);
	}

	private Object storedValue(String attributeName) {
		return _node.tHandle().getAttributeValue(attributeName);
	}

	private static void assertContent(byte[] expected, BinaryData actual) throws IOException {
		assertNotNull(actual);
		assertEquals(expected.length, actual.getSize());
		try (InputStream in = actual.getStream()) {
			assertEquals(expected, StreamUtilities.readStreamContents(in));
		}
	}

	private static byte[] randomContent(int size) {
		byte[] result = new byte[size];
		new Random(size).nextBytes(result);
		return result;
	}

	private TLClass getNodeType() {
		return (TLClass) getModule().getType(TYPE_NAME);
	}

	private TLModule getModule() {
		return ModelService.getInstance().getModel().getModule(MODULE_NAME);
	}

	public static Test suite() {
		Test kbSetup = KBSetup.getSingleKBTest(THIS_CLASS);
		Test customConfigSetup = createCustomConfigSetup(THIS_CLASS, kbSetup);
		return TLTestSetup.createTLTestSetup(customConfigSetup);
	}

	private static Test createCustomConfigSetup(Class<?> testClass, Test innerSetup) {
		String configFileName = testClass.getSimpleName() + FileUtilities.XML_FILE_ENDING;
		String createFilePath = CustomPropertiesDecorator.createFileName(testClass, configFileName);
		return TestUtils.doNotMerge(new CustomPropertiesSetup(innerSetup, createFilePath, true));
	}

}
