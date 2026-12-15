/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.io.binary.DirectDownload;
import com.top_logic.dob.attr.storage.AttributeValueEquality;
import com.top_logic.dob.attr.storage.AttributeValueSet;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.AssociationStorageDescriptor;
import com.top_logic.element.meta.AttributeException;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.DefaultAssociationStorageDescriptor;
import com.top_logic.element.meta.SeparateTableStorage;
import com.top_logic.element.meta.kbbased.AttributeUtil;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.db2.AssociationSetQuery;
import com.top_logic.knowledge.service.db2.StaticItem;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.export.PreloadBuilder;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.v5.AssociationCachePreload;

/**
 * {@link AssociationQueryBasedStorage} for multi-valued binary attributes.
 * 
 * <p>
 * Each file of the value is stored in a row of a separate table (see {@link Config#getTable()}),
 * together with its position within the value. Deleting the owner deletes its rows.
 * </p>
 *
 * <p>
 * Whether the content of a file is kept in the database or in a blob store is decided like for a
 * single-valued binary attribute without a column of its own: by the annotation
 * {@link com.top_logic.model.annotate.TLBinaryStorage} of the attribute, else by the settings for
 * dynamic binary attributes.
 * </p>
 * 
 * <p>
 * The value of an ordered attribute is a {@link List}, the value of an unordered attribute a
 * {@link Set} in the order of the stored rows. Each element is a {@link BinaryData}
 * that is backed by its row. When such a value, or a file with the same name, content type and
 * content, is set again to the same object and attribute, its row is kept (only its position is
 * updated), all other values get a new row, and rows of values no longer contained are deleted. An
 * unordered attribute stores the same file only once, but files with equal content and another name
 * or content type are different elements.
 * </p>
 * 
 * @implNote A row references the owner in column {@link #OBJECT_ATTRIBUTE_NAME} and the attribute
 *           definition in column {@link #META_ATTRIBUTE_ATTRIBUTE_NAME}. The position of the file
 *           within the value is stored in {@link #SORT_ORDER_ATTRIBUTE_NAME}, the file with its
 *           name, content type and size in {@link #DATA_ATTRIBUTE_NAME}.
 *           Whether two files are the same is decided by {@link AttributeValueEquality}.
 *           The default tables are {@link #TABLE} and, for owners stored in an unversioned table,
 *           {@link #UNVERSIONED_TABLE}. The table is described by {@link #getStorageDescriptors()}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@InApp(classifiers = TLStorage.PRIMITIVE_CLASSIFIER)
@Label("Files in separate table")
public class BinaryCollectionStorage<C extends BinaryCollectionStorage.Config<?>> extends AssociationQueryBasedStorage<C>
		implements SeparateTableStorage {

	/**
	 * Table for values of attributes whose owners are stored in a versioned table.
	 */
	public static final String TABLE = "BinaryAttributeValue";

	/**
	 * Table for values of attributes whose owners are stored in an unversioned table.
	 */
	public static final String UNVERSIONED_TABLE = "BinaryAttributeValueUnversioned";

	/** Column storing the position of a file within the attribute value. */
	public static final String SORT_ORDER_ATTRIBUTE_NAME = "sortOrder";

	/** Attribute storing the file: its content, name, content type and size. */
	public static final String DATA_ATTRIBUTE_NAME = "data";

	private static final Collection<? extends Class<?>> COMPATIBLE_TYPES = List.of(BinaryDataSource.class);

	private static final Comparator<KnowledgeItem> SORT_ORDER =
		Comparator.comparingInt(BinaryCollectionStorage::getSortOrder);

	/**
	 * Configuration options for {@link BinaryCollectionStorage}.
	 */
	@TagName("binary-collection-storage")
	public interface Config<I extends BinaryCollectionStorage<?>> extends AssociationQueryBasedStorage.Config<I> {

		/**
		 * @see #getTable()
		 */
		String TABLE_PROPERTY = "table";

		/**
		 * Name of the table storing one row per file.
		 */
		@Name(TABLE_PROPERTY)
		@StringDefault(BinaryCollectionStorage.TABLE)
		String getTable();

		/** @see #getTable() */
		void setTable(String value);

	}

	private AssociationSetQuery<StaticItem> _query;

	private PreloadContribution _preload;

	private DefaultAssociationStorageDescriptor _storageDescriptor;

	/**
	 * Creates a {@link BinaryCollectionStorage} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public BinaryCollectionStorage(InstantiationContext context, C config) {
		super(context, config);
		_storageDescriptor = new DefaultAssociationStorageDescriptor(config.getTable(), OBJECT_ATTRIBUTE_NAME,
			META_ATTRIBUTE_ATTRIBUTE_NAME, DATA_ATTRIBUTE_NAME);
	}

	/**
	 * Creates the configuration of a {@link BinaryCollectionStorage}.
	 *
	 * @param unversioned
	 *        Whether the owners of the attribute are stored in an unversioned table.
	 */
	public static Config<?> defaultConfig(boolean unversioned) {
		Config<?> result = TypedConfiguration.newConfigItem(Config.class);
		if (unversioned) {
			result.setTable(UNVERSIONED_TABLE);
		}
		return result;
	}

	@Override
	public void init(TLStructuredTypePart attribute) {
		super.init(attribute);
		_query = createQuery(getTable(), attribute.getDefinition(), StaticItem.class);
		_preload = new AssociationCachePreload(_query);
		_storageDescriptor.checkKeyAttributes(attribute);
	}

	private String getTable() {
		return getConfig().getTable();
	}

	@Override
	public List<? extends AssociationStorageDescriptor> getStorageDescriptors() {
		return Collections.singletonList(_storageDescriptor);
	}

	@Override
	public void contribute(PreloadBuilder preloadBuilder) {
		_preload.contribute(preloadBuilder);
	}

	@Override
	public Collection<BinaryData> getAttributeValue(TLObject owner, TLStructuredTypePart attribute) {
		Collection<BinaryData> result = attribute.isOrdered() ? new ArrayList<>() : new AttributeValueSet<>();
		for (KnowledgeItem row : rows(owner)) {
			result.add(new StoredBinaryData(row));
		}
		return result;
	}

	@Override
	protected void checkSetValue(TLObject object, TLStructuredTypePart attribute, Object value) {
		if (object != null) {
			AttributeUtil.checkHasAttribute(object, attribute);
		}
		for (Object element : toCollection(value)) {
			checkElement(attribute, element);
		}
	}

	private void checkElement(TLStructuredTypePart attribute, Object element) {
		if (element == null) {
			throw new IllegalArgumentException("Attribute '" + attribute + "' cannot store an empty file.");
		}
		super.checkSetValue(null, attribute, element);
	}

	@Override
	protected void internalSetAttributeValue(TLObject owner, TLStructuredTypePart attribute, Object value)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		Set<KnowledgeItem> unused = new LinkedHashSet<>(rows(owner));
		Collection<?> files = toCollection(value);
		if (!attribute.isOrdered()) {
			files = withoutDuplicates(files, unused);
		}

		// Files read from this attribute keep their own row, before other files are matched with the
		// remaining rows.
		Map<Object, KnowledgeItem> rowByFile = new IdentityHashMap<>();
		for (Object file : files) {
			if (file instanceof StoredBinaryData stored && unused.remove(stored.getRow())) {
				rowByFile.put(file, stored.getRow());
			}
		}

		boolean changed = false;
		int sortOrder = 0;
		for (Object file : files) {
			KnowledgeItem row = rowByFile.remove(file);
			if (row == null) {
				row = findRow(unused, file);
				unused.remove(row);
			}
			if (row == null) {
				createRow(owner, attribute, sortOrder, BinaryData.cast(file));
				changed = true;
			} else if (getSortOrder(row) != sortOrder) {
				row.setAttributeValue(SORT_ORDER_ATTRIBUTE_NAME, Integer.valueOf(sortOrder));
				changed = true;
			}
			sortOrder++;
		}

		if (!unused.isEmpty()) {
			getKnowledgeBase().deleteAll(unused);
			changed = true;
		}
		if (changed) {
			AttributeOperations.touch(owner, attribute);
		}
	}

	/**
	 * The given files, each of them only once. Of several same files, the one that is backed by one
	 * of the given rows is kept.
	 */
	private static Collection<?> withoutDuplicates(Collection<?> files, Set<KnowledgeItem> rows) {
		Set<Object> stored = new AttributeValueSet<>();
		for (Object file : files) {
			if (isBackedBy(file, rows)) {
				stored.add(file);
			}
		}
		Set<Object> result = new AttributeValueSet<>();
		for (Object file : files) {
			if (isBackedBy(file, rows) || !stored.contains(file)) {
				result.add(file);
			}
		}
		return result;
	}

	private static boolean isBackedBy(Object file, Collection<KnowledgeItem> rows) {
		return file instanceof StoredBinaryData stored && rows.contains(stored.getRow());
	}

	/**
	 * The first of the given rows storing the given file, <code>null</code> if there is none.
	 */
	private static KnowledgeItem findRow(Collection<KnowledgeItem> rows, Object file) {
		for (KnowledgeItem row : rows) {
			if (AttributeValueEquality.INSTANCE.equals(new StoredBinaryData(row), file)) {
				return row;
			}
		}
		return null;
	}

	@Override
	public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object value)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		checkIncrementalChange(object, attribute, value);

		List<KnowledgeItem> rows = rows(object);
		if (isBackedBy(value, rows) || (!attribute.isOrdered() && findRow(rows, value) != null)) {
			// Already part of the value.
			return;
		}
		int sortOrder = rows.isEmpty() ? 0 : getSortOrder(rows.get(rows.size() - 1)) + 1;
		createRow(object, attribute, sortOrder, BinaryData.cast(value));
		AttributeOperations.touch(object, attribute);
	}

	@Override
	public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object value)
			throws NoSuchAttributeException, AttributeException {
		checkIncrementalChange(object, attribute, value);

		List<KnowledgeItem> rows = rows(object);
		KnowledgeItem match = null;
		if (value instanceof StoredBinaryData stored && rows.contains(stored.getRow())) {
			match = stored.getRow();
		} else {
			match = findRow(rows, value);
		}
		if (match != null) {
			match.delete();
			AttributeOperations.touch(object, attribute);
		}
	}

	private void checkIncrementalChange(TLObject object, TLStructuredTypePart attribute, Object value) {
		AttributeUtil.checkHasAttribute(object, attribute);
		if (!attribute.isMultiple()) {
			throw new IllegalArgumentException("Attribute '" + attribute + "' is not multiple.");
		}
		checkElement(attribute, value);
	}

	private void createRow(TLObject owner, TLStructuredTypePart attribute, int sortOrder, BinaryData data) {
		KnowledgeItem row = createItem(getTable());
		row.setAttributeValue(OBJECT_ATTRIBUTE_NAME, owner.tHandle());
		row.setAttributeValue(META_ATTRIBUTE_ATTRIBUTE_NAME, attribute.getDefinition().tHandle());
		row.setAttributeValue(SORT_ORDER_ATTRIBUTE_NAME, Integer.valueOf(sortOrder));
		row.setAttributeValue(DATA_ATTRIBUTE_NAME, toStoredValue(owner, attribute, data));
	}

	/**
	 * Places the content of the given file in the database or in a blob store, as the settings of
	 * the given attribute demand.
	 *
	 * <p>
	 * The decision is taken by the {@link KnowledgeObject#getFlexDataManager() flex data manager} of the owner, which also places the
	 * values of single-valued binary attributes without a column of their own.
	 * </p>
	 */
	private static BinaryData toStoredValue(TLObject owner, TLStructuredTypePart attribute, BinaryData data) {
		KnowledgeItem item = owner.tHandle();
		if (!(item instanceof KnowledgeObject object)) {
			return data;
		}
		try {
			return object.getFlexDataManager().toStoredValue(item, attribute.getName(), data);
		} catch (IOException ex) {
			throw new UncheckedIOException(
				"Storing file '" + data.getName() + "' for attribute '" + attribute + "' failed.", ex);
		}
	}

	/**
	 * The rows storing the value of the given owner, sorted by {@link #SORT_ORDER_ATTRIBUTE_NAME}.
	 */
	private List<KnowledgeItem> rows(TLObject owner) {
		List<KnowledgeItem> result = new ArrayList<>(resolveQuery(owner, _query));
		result.sort(SORT_ORDER);
		return result;
	}

	private static int getSortOrder(KnowledgeItem row) {
		return ((Integer) row.getAttributeValue(SORT_ORDER_ATTRIBUTE_NAME)).intValue();
	}

	private static Collection<?> toCollection(Object value) {
		if (value == null) {
			return Collections.emptyList();
		}
		if (value instanceof Collection<?> collection) {
			return collection;
		}
		return Collections.singletonList(value);
	}

	@Override
	protected Collection<? extends Class<?>> getApplicationValueTypes() {
		return COMPATIBLE_TYPES;
	}

	/**
	 * {@link BinaryData} read from a row of the table of a {@link BinaryCollectionStorage}.
	 */
	private static final class StoredBinaryData extends AbstractBinaryData implements DirectDownload {

		private final KnowledgeItem _row;

		private final BinaryData _data;

		StoredBinaryData(KnowledgeItem row) {
			_row = row;
			_data = (BinaryData) row.getAttributeValue(DATA_ATTRIBUTE_NAME);
		}

		/**
		 * The row this value was read from.
		 */
		KnowledgeItem getRow() {
			return _row;
		}

		@Override
		public String getName() {
			return _data.getName();
		}

		@Override
		public String getContentType() {
			return _data.getContentType();
		}

		@Override
		public long getSize() {
			return _data.getSize();
		}

		@Override
		public InputStream getStream() throws IOException {
			return _data.getStream();
		}

		@Override
		public URI getDirectDownloadUrl(boolean attachment) {
			return DirectDownload.getDirectDownloadUrl(_data, attachment);
		}

	}

}
