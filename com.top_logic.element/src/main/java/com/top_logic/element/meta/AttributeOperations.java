/*
 * SPDX-FileCopyrightText: 2014 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import com.top_logic.basic.Logger;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.col.ConcatenatedClosableIterator;
import com.top_logic.basic.col.EmptyClosableIterator;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.col.FilterUtil;
import com.top_logic.basic.col.LazyListUnmodifyable;
import com.top_logic.basic.col.filter.FilterFactory;
import com.top_logic.basic.col.map.MultiMaps;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.shared.collection.map.MappedIterator;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.element.boundsec.attribute.AttributeClassifierManager;
import com.top_logic.element.boundsec.manager.ElementAccessHelper;
import com.top_logic.element.config.annotation.ConfigType;
import com.top_logic.element.config.annotation.FolderType;
import com.top_logic.element.config.annotation.TLConstraint;
import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.element.config.annotation.TLValidityCheck;
import com.top_logic.element.meta.form.EditContext;
import com.top_logic.element.meta.kbbased.AttributeUtil;
import com.top_logic.element.meta.kbbased.ConfiguredAttributeImpl;
import com.top_logic.element.meta.kbbased.KBBasedMetaAttribute;
import com.top_logic.element.meta.kbbased.PersistentObjectImpl;
import com.top_logic.element.meta.kbbased.TLOptionsFactory;
import com.top_logic.element.meta.kbbased.filtergen.AttributedValueFilter;
import com.top_logic.element.meta.kbbased.filtergen.Generator;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.BranchParam;
import com.top_logic.knowledge.search.CompiledQuery;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.search.InstancesQueryBuilder;
import com.top_logic.knowledge.search.MonomorphicQueryBuilder;
import com.top_logic.knowledge.search.RangeParam;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.AssociationQueryUtil;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.MOKnowledgeItem;
import com.top_logic.knowledge.service.db2.SimpleQuery;
import com.top_logic.knowledge.service.xml.annotation.InstancesQueryAnnotation;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.WebFolderFactory;
import com.top_logic.knowledge.wrap.exceptions.WrapperRuntimeException;
import com.top_logic.knowledge.wrap.list.FastList;
import com.top_logic.layout.form.model.utility.DefaultListOptionModel;
import com.top_logic.layout.form.model.utility.DiscoverableOptions;
import com.top_logic.layout.form.model.utility.LazyListOptionModel;
import com.top_logic.layout.form.model.utility.ListOptionModel;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLPrimitive.Kind;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLScope;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.AttributeValueListener;
import com.top_logic.model.annotate.LabelPosition;
import com.top_logic.model.annotate.LabelPositionAnnotation;
import com.top_logic.model.annotate.RenderWholeLineAnnotation;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLChangeHandler;
import com.top_logic.model.annotate.TLChangeHandlers;
import com.top_logic.model.annotate.TLRange;
import com.top_logic.model.annotate.TLSearchRange;
import com.top_logic.model.annotate.TLSize;
import com.top_logic.model.annotate.TLValueListeners;
import com.top_logic.model.annotate.ui.BooleanDisplay;
import com.top_logic.model.annotate.ui.BooleanPresentation;
import com.top_logic.model.annotate.ui.ClassificationDisplay.ClassificationPresentation;
import com.top_logic.model.annotate.ui.MultiLine;
import com.top_logic.model.annotate.ui.OptionsDisplay;
import com.top_logic.model.annotate.ui.OptionsPresentation;
import com.top_logic.model.annotate.ui.ReferenceDisplay;
import com.top_logic.model.annotate.ui.ReferencePresentation;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.cache.PartAccess;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.export.EmptyPreloadContribution;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundRole;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.check.InstanceCheck;

/**
 * Utilities for executing {@link StorageImplementation} operations.
 * 
 * @see AttributeUtil
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class AttributeOperations {

	/** @see #firstInstance(TLClass, String, boolean, UnaryOperator, Class) */
	private static final int PAGE_GROWTH = 4;

	/** {@link ConfigType} of single-line texts. */
	private static final String CONFIG_TYPE_NAME = "NAME";

	/** {@link ConfigType} of links. */
	private static final String CONFIG_TYPE_URL = "URL";

	/** {@link ConfigType} of references to objects. */
	private static final String CONFIG_TYPE_REFERENCE = "REFERENCE";

	/** {@link ConfigType} of folders. */
	private static final String CONFIG_TYPE_WEBFOLDER = "WEBFOLDER";

	/** @see #getOptions(TLStructuredTypePart) */
	private static final String OPTIONS_ATTRIBUTE = "options";

	/** See definition of {@link KBBasedMetaAttribute#OBJECT_NAME} in ElementMeta.xml */
	private static final String CONSTRAINT_ATTRIBUTE = "constraint";

	private static final StorageImplementation NO_STORAGE = new StorageImplementation() {

		@Override
		public boolean supportsLiveCollections() {
			return false;
		}

		@Override
		public boolean isReadOnly() {
			return true;
		}

		@Override
		public void update(AttributeUpdate update) throws AttributeException {
			undefined(update);
		}

		private AttributeException undefined(AttributeUpdate update) {
			throw new AttributeException(
				"Access to undefined attribute '" + update.getAttribute() + "' in type '" + update.getType() + "'.");
		}

		@Override
		public void setAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValues)
				throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
			undefined(object, attribute);
		}

		@Override
		public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue)
				throws NoSuchAttributeException, AttributeException {
			undefined(object, attribute);
		}

		private AttributeException undefined(TLObject object, TLStructuredTypePart attribute) {
			throw new AttributeException(
				"Access to undefined attribute '" + attribute + "' in type '" + object.tType() + "'.");
		}

		@Override
		public void init(TLStructuredTypePart attribute) {
			// Ignore.
		}

		@Override
		public Collection<?> getLiveCollection(TLObject object, TLStructuredTypePart attribute) {
			throw undefined(object, attribute);
		}

		@Override
		public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) throws AttributeException {
			return null;
		}

		@Override
		public void checkUpdate(AttributeUpdate update) throws TopLogicException {
			throw undefined(update);
		}

		@Override
		public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue)
				throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
			throw undefined(object, attribute);
		}

		@Override
		public Object getFormValue(TLFormObjectBase object, TLStructuredTypePart attribute) {
			throw undefined(object, attribute);
		}

		@Override
		public PreloadContribution getPreload() {
			return EmptyPreloadContribution.INSTANCE;
		}

		@Override
		public PreloadContribution getReversePreload() {
			return EmptyPreloadContribution.INSTANCE;
		}

		@Override
		public Unimplementable unimplementable() {
			return null;
		}

		@Override
		public void addConstraints(TLStructuredTypePart attribute, java.util.List<InstanceCheck> checks) {
			// No checks.
		}
	};

	/**
	 * Reads the value of the given attribute of the given object.
	 *
	 * <p>
	 * In a {@link TracingScope}, the read is traced and resolved through the scope's overlays.
	 * </p>
	 *
	 * @see StorageImplementation#getAttributeValue(TLObject, TLStructuredTypePart)
	 */
	public static Object getAttributeValue(TLObject object, TLStructuredTypePart attribute)
			throws AttributeException {
		TracingScope scope = TracingScope.current();
		if (scope != null) {
			Object overlayValue = scope.read(object, attribute);
			if (overlayValue != TracingScope.PLAIN) {
				return overlayValue;
			}
		}
		if (object == null) {
			// Happens during create.
			checkAlive(object, attribute);
			return getStorageImplementation(attribute).getAttributeValue(object, attribute);
		}
		checkAlive(object);
		TLStructuredType type = object.tType();
		if (type == null) {
			checkAlive(attribute);
			return NO_STORAGE.getAttributeValue(object, attribute);
		}
		return getStorageValue(object, type, attribute);
	}

	/**
	 * Reads the value of the given attribute of an object whose type is already known.
	 * 
	 * @param object
	 *        The object to read from.
	 * @param type
	 *        The current {@link TLObject#tType() type} of the given object.
	 * @param attribute
	 *        See {@link #getAttributeValue(TLObject, TLStructuredTypePart)}.
	 * 
	 * @see #getAttributeValue(TLObject, TLStructuredTypePart)
	 */
	public static Object getAttributeValue(TLObject object, TLStructuredType type, TLStructuredTypePart attribute)
			throws AttributeException {
		TracingScope scope = TracingScope.current();
		if (scope != null) {
			Object overlayValue = scope.read(object, attribute);
			if (overlayValue != TracingScope.PLAIN) {
				return overlayValue;
			}
		}
		checkAlive(object);
		return getStorageValue(object, type, attribute);
	}

	private static Object getStorageValue(TLObject object, TLStructuredType type, TLStructuredTypePart attribute) {
		PartAccess access = TLModelCacheService.getOperations().getPartAccess(type, attribute);
		if (!access.isValid()) {
			throw errorDeleted(attribute);
		}
		return getStorageImplementation(object, access).getAttributeValue(object, attribute);
	}

	/**
	 * @see StorageImplementation#checkUpdate(AttributeUpdate)
	 */
	public static void checkUpdate(AttributeUpdate update) throws TopLogicException {
		TLObject object = update.getObject();
		TLStructuredTypePart attribute = update.getAttribute();
		checkAlive(object, attribute);
		getStorageImplementation(object, attribute).checkUpdate(update);
	}

	/**
	 * @see StorageImplementation#setAttributeValue(TLObject, TLStructuredTypePart, Object)
	 */
	public static void setAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValues)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		checkAlive(object, attribute);
		AttributeOperations.getStorageImplementation(object, attribute).setAttributeValue(object, attribute, aValues);
		notifyValueChange(object, attribute, true);
	}

	/**
	 * Informs the knowledge base of a change to an attribute value of a persistent object.
	 *
	 * @see KnowledgeBase#notifyValueChange(KnowledgeItem, String, boolean)
	 */
	private static void notifyValueChange(TLObject object, TLStructuredTypePart attribute, boolean replaced) {
		if (!object.tTransient()) {
			object.tKnowledgeBase().notifyValueChange(object.tHandle(), attribute.getName(), replaced);
		}
	}

	/**
	 * @see StorageImplementation#addAttributeValue(TLObject, TLStructuredTypePart, Object)
	 */
	public static void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue) {
		checkAlive(object, attribute);
		getStorageImplementation(object, attribute).addAttributeValue(object, attribute, aValue);
		notifyValueChange(object, attribute, false);
	}

	/**
	 * Whether the values of the given attribute of the given object contain the given value.
	 *
	 * <p>
	 * In a {@link TracingScope}, the value is read (and the read is traced) through the scope's
	 * overlays. Otherwise, the storage of the attribute answers the lookup.
	 * </p>
	 *
	 * @see StorageImplementation#containsAttributeValue(TLObject, TLStructuredTypePart, Object)
	 */
	public static boolean containsAttributeValue(TLObject object, TLStructuredTypePart attribute, Object aValue) {
		if (TracingScope.current() != null) {
			return TLModelUtil.containsValue(getAttributeValue(object, attribute), aValue);
		}
		checkAlive(object, attribute);
		return getStorageImplementation(object, attribute).containsAttributeValue(object, attribute, aValue);
	}

	/**
	 * The (potentially) overridden version of the given attribute in the context of the given
	 * object.
	 * 
	 * @param obj
	 *        The object context. If it is <code>null</code>, the given attribute is considered not
	 *        to be overridden.
	 * @param attribute
	 *        An attribute of the given object or of a super class thereof.
	 * @return The (potentially) overridden version of the given attribute in the type of the given
	 *         object. If the given attribute does not belong to the type of the given object,
	 *         <code>null</code> is returned.
	 */
	public static TLStructuredTypePart getAttributeOverride(TLObject obj, TLStructuredTypePart attribute) {
		if (obj == null) {
			return attribute;
		}
		TLStructuredType actualType = obj.tType();
		if (actualType == null) {
			return null;
		}
		return TLModelCacheService.getOperations().resolvePart(actualType, attribute);
	}

	/**
	 * @see StorageImplementation#removeAttributeValue(TLObject, TLStructuredTypePart, Object)
	 */
	public static void removeAttributeValue(TLObject anAttributed, TLStructuredTypePart metaAttribute, Object aValue)
			throws NoSuchAttributeException, AttributeException {
		checkAlive(anAttributed, metaAttribute);
		AttributeOperations.getStorageImplementation(anAttributed, metaAttribute).removeAttributeValue(anAttributed,
			metaAttribute, aValue);
		notifyValueChange(anAttributed, metaAttribute, false);
	}

	/**
	 * Checks whether the given object and attribute are valid.
	 * 
	 * @throws WrapperRuntimeException
	 *         If something is invalid.
	 * 
	 * @see TLObject#tValid()
	 */
	public static void checkAlive(TLObject self, TLStructuredTypePart attribute) {
		// Note: During create, the target object may be null.
		if (self != null) {
			checkAlive(self);
		}
		checkAlive(attribute);
	}

	private static void checkAlive(TLObject self) {
		if (!self.tValid()) {
			throw new WrapperRuntimeException("Target object is deleted: " + self);
		}
	}

	private static void checkAlive(TLStructuredTypePart attribute) {
		if (!attribute.tValid()) {
			throw errorDeleted(attribute);
		}
	}

	private static WrapperRuntimeException errorDeleted(TLStructuredTypePart attribute) {
		return new WrapperRuntimeException("Attribute is deleted: " + attribute);
	}

	/**
	 * Find the set of all {@link TLObject objects} that reference the given object through the
	 * given reference.
	 * 
	 * @param self
	 *        The object that searched for in all attribute values of this attribute.
	 * @param reference
	 *        The reference that is navigated backwards.
	 * @return The set of {@link TLObject} objects that refer to the given object by having it set
	 *         as value in this attribute.
	 * 
	 * @deprecated Use {@link TLObject#tReferers(TLReference)}.
	 */
	@Deprecated
	public static Set<? extends TLObject> getReferers(TLObject self, TLStructuredTypePart reference) {
		return self.tReferers((TLReference) reference);
	}

	/**
	 * Adjusts the given options to the concrete attribute.
	 *
	 * <p>
	 * The result contains only options the current user may discover, see
	 * {@link DiscoverableOptions#discoverable(List)}.
	 * </p>
	 */
	public static List<?> adjustOptions(EditContext editContext, List<?> allOptions) {

		Filter<Object> filter = createOptionsFilter(editContext);
		return DiscoverableOptions.discoverable(FilterUtil.filterList(filter, allOptions));
	}

	private static Filter<Object> createOptionsFilter(EditContext context) {
		AttributedValueFilter filter = context.getFilter();
		
		if (filter == null) {
			return FilterFactory.trueFilter();
		}

		return new Filter<>() {

			@Override
			public boolean accept(Object object) {
				return filter.accept(object, context);
			}

		};
	}

	/**
	 * Potential values that can be set in the given context.
	 *
	 * <p>
	 * The options contain only objects the current user may discover, see
	 * {@link DiscoverableOptions#discoverable(OptionModel)}. This holds for the instances of a class
	 * as well as for the options of a configured {@link Generator}.
	 * </p>
	 * 
	 * @param editContext
	 *        The current update context.
	 * 
	 * @return All available options.
	 */
	public static OptionModel<?> allOptions(EditContext editContext) {
		return DiscoverableOptions.discoverable(allOptionsUnfiltered(editContext));
	}

	private static OptionModel<?> allOptionsUnfiltered(EditContext editContext) {
		Filter<Object> optionsFilter = createOptionsFilter(editContext);
		Generator generator = editContext.getOptions();
		if (generator == null) {
			TLType type = editContext.getValueType();
			if (type instanceof TLEnumeration) {
				return createFilteredOptionModel(optionsFilter, ((TLEnumeration) type).getClassifiers());
			} else if (type instanceof TLClass) {
				return createLazyListOptionModel(optionsFilter, () -> allInstances((TLClass) type, TLObject.class));
			} else {
				return new DefaultListOptionModel<>(Collections.emptyList());
			}

		} else {
			OptionModel<?> optionModel = generator.generate(editContext);
			if (optionModel instanceof ListOptionModel) {
				if (FilterFactory.isTrue(optionsFilter)) {
					return optionModel;
				} else {
					return createLazyListOptionModel(optionsFilter, () -> (List<?>) optionModel.getBaseModel());
				}
			} else {
				return optionModel;
			}
		}
	}

	private static ListOptionModel<?> createLazyListOptionModel(Filter<Object> optionsFilter,
			Supplier<List<?>> options) {
		return new LazyListOptionModel<>(() -> FilterUtil.filterList(optionsFilter, options.get()));
	}

	private static ListOptionModel<?> createFilteredOptionModel(Filter<Object> optionsFilter, List<?> allOptions) {
		List<?> options;
		if (FilterFactory.isTrue(optionsFilter)) {
			options = allOptions;
		} else if (FilterFactory.isFalse(optionsFilter)) {
			options = Collections.emptyList();
		} else {
			options = new LazyListUnmodifyable<>() {

				@Override
				protected List<?> initInstance() {
					return FilterUtil.filterList(optionsFilter, allOptions);
				}

			};
		}

		return new DefaultListOptionModel<>(options);
	}

	/**
	 * Iterator through all direct instances of the given type.
	 * 
	 * <p>
	 * Changes in the current transaction are not considered.
	 * </p>
	 * 
	 * <p>
	 * <b>Note:</b> The resulting iterator must be closed after iteration to prevent resource leaks!
	 * </p>
	 * 
	 * @param type
	 *        The type to find direct instances of.
	 * @return {@link CloseableIterator} of instances.
	 * 
	 * @see #allDirectInstances(TLClass, boolean, Class)
	 */
	public static <T extends TLObject> CloseableIterator<T> allDirectInstances(TLClass type, Class<T> expectedType) {
		return allDirectInstances(type, false, expectedType);

	}

	/**
	 * Iterator through all direct instances of the given type.
	 * 
	 * <p>
	 * <b>Note:</b> The resulting iterator must be closed after iteration to prevent resource leaks!
	 * </p>
	 * 
	 * @param type
	 *        The type to find direct instances of.
	 * @param inTransaction
	 *        Whether changes in the transaction must be considered.
	 * 
	 * @return {@link CloseableIterator} of instances.
	 */
	public static <T extends TLObject> CloseableIterator<T> allDirectInstances(TLClass type, boolean inTransaction,
			Class<T> expectedType) {
		if (type == null || type.isAbstract() || type.tTransient()) {
			// A transient type has no stored instances, see typesByTableName(TLClass).
			return EmptyClosableIterator.getInstance();
		}

		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		MORepository tableRepository = kb.getMORepository();
		String tableName = TLAnnotations.getTable(type);
		try {
			MOClass tableType = (MOClass) tableRepository.getType(tableName);
			if (tableType.isAbstract()) {
				// Invalid model configuration.
				return EmptyClosableIterator.getInstance();
			}
			return instancesInTable(kb, expectedType, tableType, Collections.singleton(type), inTransaction);
		} catch (UnknownTypeException ex) {
			Logger.error("Undefined table '" + tableName + "' for type '" + type + "'.", ex);
			return EmptyClosableIterator.getInstance();
		}
	}

	static <T extends TLObject> List<T> allInstances(TLClass type, final Class<T> expectedType) {
		ArrayList<T> buffer = new ArrayList<>();

		try (ConcatenatedClosableIterator<T> instances = allInstancesIterator(type, expectedType)){
			while (instances.hasNext()) {
				buffer.add(instances.next());
			}
		}

		return buffer;
	}

	/**
	 * All instances of of a certain type.
	 * 
	 * <p>
	 * Note: The resulting iterator must be closed after usage.
	 * </p>
	 * 
	 * @param type
	 *        The type to retrieve instances for.
	 * @param expectedType
	 *        The expected Java collection type.
	 * @return {@link CloseableIterator} of all instances of the given type and all its subclasses.
	 */
	public static <T extends TLObject> ConcatenatedClosableIterator<T> allInstancesIterator(TLClass type,
			final Class<T> expectedType) {
		Map<String, Set<TLClass>> typesByTable = typesByTableName(type);

		return new ConcatenatedClosableIterator<>(
			new MappedIterator<Entry<String, Set<TLClass>>, CloseableIterator<T>>(typesByTable.entrySet().iterator()) {

				KnowledgeBase _kb = PersistencyLayer.getKnowledgeBase();

				MORepository _tableRepository = _kb.getMORepository();

				@Override
				protected CloseableIterator<T> map(Entry<String, Set<TLClass>> tableEntry) {
					String tableName = tableEntry.getKey();
					Set<TLClass> types = tableEntry.getValue();

					try {
						MOClass tableType = (MOClass) _tableRepository.getType(tableName);

						return instancesInTable(_kb, expectedType, tableType, types, false);
					} catch (UnknownTypeException ex) {
						Logger.error("Undefined table '" + tableName + "' for type '" + type + "'.", ex);
						return EmptyClosableIterator.getInstance();
					}
				}
			});
	}

	/**
	 * The instances of the given type and its subtypes whose primitive attribute of the given name
	 * has the given value, found by a query of the {@link KnowledgeBase} instead of reading all
	 * instances.
	 *
	 * <p>
	 * The value is compared in the storage of the attribute: the column of the table of a type
	 * that has one, otherwise the flex attribute of that name. Like
	 * {@link MetaElementUtil#getAllInstancesOf(TLClass, Class)}, only committed objects are found.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects to find.
	 * @param attributeName
	 *        The name of a primitive attribute of the type, stored in a column or as flex
	 *        attribute of the objects.
	 * @param value
	 *        The value of the attribute, not {@code null}.
	 * @param expectedType
	 *        The Java type of the results.
	 * @return The objects whose attribute has the given value.
	 */
	public static <T extends TLObject> List<T> instancesWithValue(TLClass type, String attributeName, Object value,
			Class<T> expectedType) {
		if (value == null) {
			throw new IllegalArgumentException("No value given for '" + attributeName + "' of '" + type + "'.");
		}
		return search(type, attributeName, expectedType,
			stored -> stored.compare(ExpressionFactory::eqBinary, value),
			value::equals);
	}

	/**
	 * The instances of the given type and its subtypes whose date attribute of the given name has a
	 * value in the given time range, found by a query of the {@link KnowledgeBase} instead of
	 * reading all instances.
	 *
	 * <p>
	 * The values are compared in the storage of the attribute, and only committed objects are found,
	 * as in {@link #instancesWithValue(TLClass, String, Object, Class)}.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects to find.
	 * @param attributeName
	 *        The name of a date attribute of the type, stored in a column or as flex attribute of the
	 *        objects.
	 * @param from
	 *        The start of the range (inclusive), {@code null} for a range without start.
	 * @param to
	 *        The end of the range (exclusive), {@code null} for a range without end.
	 * @param expectedType
	 *        The Java type of the results.
	 * @return The objects whose attribute has a value in the range. Without both limits, all
	 *         instances, also those without a value.
	 */
	public static <T extends TLObject> List<T> instancesInRange(TLClass type, String attributeName, Date from, Date to,
			Class<T> expectedType) {
		if (from == null && to == null) {
			return allInstances(type, expectedType);
		}
		return search(type, attributeName, expectedType,
			stored -> {
				if (to == null) {
					return stored.compare(ExpressionFactory::ge, from);
				}
				Expression beforeEnd = stored.compare(ExpressionFactory::lt, to);
				return from == null ? beforeEnd : and(stored.compare(ExpressionFactory::ge, from), beforeEnd);
			},
			candidate -> candidate instanceof Date date && (from == null || !date.before(from))
				&& (to == null || date.before(to)));
	}

	/**
	 * The instance of the given type and its subtypes with the oldest or newest value of a date
	 * attribute, among those a filter accepts.
	 *
	 * <p>
	 * The {@link KnowledgeBase} orders the instances, and they are loaded in growing pages until the
	 * filter accepts one: With a filter that accepts the first instance, no other one is loaded. The
	 * values are compared in the storage of the attribute, and only committed objects are found, as in
	 * {@link #instancesWithValue(TLClass, String, Object, Class)}.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects to find.
	 * @param attributeName
	 *        The name of a date attribute of the type, stored in a column or as flex attribute of the
	 *        objects. Instances without a value are not considered.
	 * @param newest
	 *        Whether to find the newest value instead of the oldest one.
	 * @param filter
	 *        Reduces a page of instances to the accepted ones, in the same order.
	 * @param expectedType
	 *        The Java type of the result.
	 * @return The first accepted instance, {@code null} if there is none.
	 */
	public static <T extends TLObject> T firstInstance(TLClass type, String attributeName, boolean newest,
			UnaryOperator<List<T>> filter, Class<T> expectedType) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		T result = null;
		Date resultValue = null;
		for (StoredAttribute stored : storedAttributes(type, attributeName)) {
			Expression value = stored.value(MOPrimitive.LONG);
			RevisionQuery<T> query = queryResolved(BranchParam.single, RangeParam.head, NO_QUERY_PARAMETERS,
				filter(stored.instances(), not(isNull(value))), order(value, newest), expectedType);
			// Each query starts at the first instance: The order of instances with the same value may
			// differ from query to query, so that a page starting later could miss one of them.
			Set<T> rejected = new HashSet<>();
			int limit = 1;
			while (true) {
				List<T> instances = kb.search(query, revisionArgs().setStopRow(limit));
				List<T> page = instances.stream().filter(instance -> !rejected.contains(instance)).toList();
				List<T> accepted = filter.apply(page);
				if (!accepted.isEmpty()) {
					T candidate = accepted.get(0);
					Date candidateValue = (Date) candidate.tValueByName(attributeName);
					if (result == null
						|| (newest ? candidateValue.after(resultValue) : candidateValue.before(resultValue))) {
						result = candidate;
						resultValue = candidateValue;
					}
					break;
				}
				if (instances.size() < limit) {
					break;
				}
				rejected.addAll(page);
				limit *= PAGE_GROWTH;
			}
		}
		return result;
	}

	/**
	 * A primitive attribute in the table of some of its instances.
	 *
	 * @param table
	 *        The table of the instances.
	 * @param types
	 *        The concrete types of the instances in the table.
	 * @param part
	 *        The attribute of these types.
	 */
	private record StoredAttribute(MOClass table, Set<TLClass> types, TLStructuredTypePart part) {

		/** The instances in the table. */
		SetExpression instances() {
			return tableQuery(table, types);
		}

		/** See {@link AttributeOperations#storedValue(MOClass, TLStructuredTypePart, MOPrimitive)}. */
		Expression value(MOPrimitive flexType) {
			return storedValue(table, part, flexType);
		}

		/**
		 * See
		 * {@link AttributeOperations#compareStored(MOClass, TLStructuredTypePart, BinaryOperator, Object)}.
		 */
		Expression compare(BinaryOperator<Expression> operation, Object value) {
			return compareStored(table, part, operation, value);
		}
	}

	/**
	 * The stored value of a primitive attribute in a query over a table, e.g. to test it with
	 * {@link ExpressionFactory#isNull(Expression)}: the column of the table if it has one for the
	 * attribute, otherwise the flex attribute.
	 *
	 * @param table
	 *        The table of the objects, see {@link #typesByTableName(TLClass)}.
	 * @param attribute
	 *        A primitive attribute stored in a column or as flex attribute of the objects.
	 * @param flexType
	 *        The type of the value in the storage of a flex attribute, which stores a date as
	 *        number.
	 *
	 * @see #tableQuery(MOClass, Set)
	 */
	public static Expression storedValue(MOClass table, TLStructuredTypePart attribute, MOPrimitive flexType) {
		MOAttribute column = storageColumn(table, attribute);
		return column == null ? flex(flexType, storageAttribute(table, attribute)) : attribute(column);
	}

	/**
	 * Compares the {@link #storedValue(MOClass, TLStructuredTypePart, MOPrimitive) stored value} of a
	 * primitive attribute with a given value, in the representation the storage uses.
	 *
	 * @param table
	 *        The table of the objects, see {@link #typesByTableName(TLClass)}.
	 * @param attribute
	 *        A primitive attribute stored in a column or as flex attribute of the objects.
	 * @param operation
	 *        The operation, with the stored value as its first operand, e.g.
	 *        {@link ExpressionFactory#lt(Expression, Expression)}.
	 * @param value
	 *        The value to compare with, as the application sees it; not {@code null}.
	 */
	public static Expression compareStored(MOClass table, TLStructuredTypePart attribute,
			BinaryOperator<Expression> operation, Object value) {
		Object storageValue = ((TLPrimitive) attribute.getType()).getStorageMapping().getStorageObject(value);
		if (storageColumn(table, attribute) == null && storageValue instanceof Date date) {
			storageValue = Long.valueOf(date.getTime());
		}
		return operation.apply(
			storedValue(table, attribute, MOPrimitive.getPrimitive(storageValue.getClass())), literal(storageValue));
	}

	/** The column of the attribute, {@code null} for a flex attribute. */
	private static MOAttribute storageColumn(MOClass table, TLStructuredTypePart attribute) {
		return table.getAttributeOrNull(storageAttribute(table, attribute));
	}

	private static String storageAttribute(MOClass table, TLStructuredTypePart attribute) {
		checkStored(attribute);
		return ((ColumnStorage) attribute.getStorageImplementation()).getStorageAttribute(table);
	}

	private static void checkStored(TLStructuredTypePart attribute) {
		if (!(attribute.getType() instanceof TLPrimitive)
			|| !(attribute.getStorageImplementation() instanceof ColumnStorage)) {
			throw new IllegalArgumentException(
				"Not a primitive attribute stored with its object: '" + attribute + "'.");
		}
	}

	/**
	 * The given primitive attribute in each table with instances of the given type.
	 */
	private static List<StoredAttribute> storedAttributes(TLClass type, String attributeName) {
		MORepository repository = PersistencyLayer.getKnowledgeBase().getMORepository();
		List<StoredAttribute> result = new ArrayList<>();
		for (Entry<String, Set<TLClass>> tableEntry : typesByTableName(type).entrySet()) {
			MOClass table;
			try {
				table = (MOClass) repository.getType(tableEntry.getKey());
			} catch (UnknownTypeException ex) {
				Logger.error("Undefined table '" + tableEntry.getKey() + "' for type '" + type + "'.", ex);
				continue;
			}
			TLStructuredTypePart attribute = tableEntry.getValue().iterator().next().getPartOrFail(attributeName);
			checkStored(attribute);
			result.add(new StoredAttribute(table, tableEntry.getValue(), attribute));
		}
		return result;
	}

	/**
	 * The committed instances of the given type whose stored primitive attribute matches a condition.
	 *
	 * @param condition
	 *        Builds the condition of the query on the stored value of the attribute.
	 * @param test
	 *        The same condition on the value of the attribute, applied to the objects the query finds.
	 */
	private static <T extends TLObject> List<T> search(TLClass type, String attributeName, Class<T> expectedType,
			Function<StoredAttribute, Expression> condition, Predicate<Object> test) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		List<T> result = new ArrayList<>();
		for (StoredAttribute attribute : storedAttributes(type, attributeName)) {
			SetExpression query = filter(attribute.instances(), condition.apply(attribute));
			List<T> candidates = kb.search(queryResolved(query, expectedType));
			try (PreloadContext context = new PreloadContext()) {
				// A flex attribute is not loaded with the row of its object.
				MetaElementUtil.preloadAttribute(context, candidates, attribute.part());
				for (T candidate : candidates) {
					if (test.test(candidate.tValueByName(attributeName))) {
						result.add(candidate);
					}
				}
			}
		}
		return result;
	}

	/**
	 * All concrete subtypes of the given {@link TLClass} type partitioned by the table name the
	 * concrete type is stored in.
	 * 
	 * @param type
	 *        The (potentially) abstract type to analyze.
	 * @return Mapping of {@link MOClass#getName() table names} to concrete subtypes of the given
	 *         type stored in that table. Empty for a {@link TLObject#tTransient() transient} type,
	 *         e.g. one of a transient module, whose instances are stored in no table.
	 * 
	 * @see #tableQuery(MOClass, Set)
	 */
	public static Map<String, Set<TLClass>> typesByTableName(TLClass type) {
		if (type.tTransient()) {
			// A transient type has no identifier to query its instances with, and no stored
			// instances. Its specializations are transient as well.
			return Collections.emptyMap();
		}
		Collection<TLClass> concreteTypes = getConcreteSpecializations(type);
		HashMap<String, Set<TLClass>> typesByTable = new HashMap<>();
		for (TLClass concreteClass : concreteTypes) {
			String tableName = TLAnnotations.getTable(concreteClass);
			MultiMaps.add(typesByTable, tableName, concreteClass);
		}
		return typesByTable;
	}

	static <T extends TLObject> CloseableIterator<T> instancesInTable(KnowledgeBase kb, Class<T> expectedType,
			MOClass tableType, Set<TLClass> types, boolean inTransaction) {
		if (inTransaction) {
			Expression instancesFilter = instancesFilter(tableType, types);
			SimpleQuery<T> simpleQuery = SimpleQuery.queryResolved(expectedType, tableType, instancesFilter);
			CompiledQuery<T> compileSimpleQuery = kb.compileSimpleQuery(simpleQuery);
			return compileSimpleQuery.searchStream();
		} else {
			SetExpression query = tableQuery(tableType, types);
			return kb.<T> searchStream(queryResolved(query, expectedType));
		}
	}

	/**
	 * {@link KnowledgeBase} query expression delivering all instances of the concrete
	 * {@link TLClass}es from the given table.
	 * 
	 * @param tableType
	 *        The {@link MOClass#getName() table} to look in.
	 * @param types
	 *        The concrete types of objects to resolve (excluding subtypes). See
	 *        {@link #typesByTableName(TLClass)}.
	 * @return {@link KnowledgeBase} query expression retrieving all instances of the given types
	 *         from the given table.
	 */
	public static SetExpression tableQuery(MOClass tableType, Set<TLClass> types) {
		return filter(allOf(tableType), instancesFilter(tableType, types));
	}

	/**
	 * {@link KnowledgeBase} filtering a table to match all instances of the concrete
	 * {@link TLClass}es from the given table.
	 * 
	 * @param tableType
	 *        The {@link MOClass#getName() table} in which each {@link TLClass} store its instances.
	 * @param types
	 *        The concrete types of objects to resolve (excluding subtypes). See
	 *        {@link #typesByTableName(TLClass)}.
	 */
	private static Expression instancesFilter(MOClass tableType, Set<TLClass> types) {
		if (tableType instanceof MOKnowledgeItem) {
			InstancesQueryBuilder builder = ((MOKnowledgeItem) tableType).getInstancesQueryBuilder();
			if (builder == null ) {
				InstancesQueryAnnotation annotation = tableType.getAnnotation(InstancesQueryAnnotation.class);
				if (annotation != null) {
					throw new IllegalStateException(
						"No " + InstancesQueryBuilder.class + " but annotation " + annotation + "  found for table " + tableType + ".");
				} else {
					throw new IllegalStateException(
						"No " + InstancesQueryBuilder.class + " and no " + InstancesQueryAnnotation.class + " annotation for table " + tableType + ".");
				}
			}
			return builder.createInstancesFilter(tableType, types);
		} else {
			return MonomorphicQueryBuilder.INSTANCE.createInstancesFilter(tableType, types);
		}
	}

	private static Collection<TLClass> getConcreteSpecializations(TLClass type) {
		ArrayList<TLClass> buffer = new ArrayList<>();
		fillConcreteSpecializations(buffer, new HashSet<>(), type);
		return buffer;
	}

	private static void fillConcreteSpecializations(List<TLClass> buffer, Set<TLClass> seen, TLClass type) {
		if (seen.contains(type)) {
			return;
		}
		seen.add(type);

		if (!type.isAbstract()) {
			buffer.add(type);
		}

		for (TLClass specialization : type.getSpecializations()) {
			fillConcreteSpecializations(buffer, seen, specialization);
		}
	}

	/**
	 * Fetches the classification list for a {@link #isClassificationAttribute(TLStructuredTypePart)
	 * classification attribute}.
	 */
	public static FastList getClassificationList(TLStructuredTypePart attribute) {
		return (FastList) attribute.getType();
	}

	/**
	 * The {@link BooleanPresentation} annotated at the given model part.
	 *
	 * @return The annotated presentation, or {@link BooleanPresentation#CHECKBOX}, if there is no
	 *         {@link BooleanDisplay} annotation.
	 */
	public static BooleanPresentation getBooleanDisplay(TLModelPart modelPart) {
		return booleanDisplayValue(TLAnnotations.getAnnotation(modelPart, BooleanDisplay.class));
	}

	/**
	 * The {@link BooleanPresentation} annotated in the given edit context.
	 *
	 * @return The annotated presentation, or {@link BooleanPresentation#CHECKBOX}, if there is no
	 *         {@link BooleanDisplay} annotation.
	 */
	public static BooleanPresentation getBooleanDisplay(EditContext editContext) {
		return booleanDisplayValue(editContext.getAnnotation(BooleanDisplay.class));
	}

	/**
	 * The {@link BooleanPresentation} of the given annotation, or a default value, if the given
	 * annotation is <code>null</code>.
	 */
	private static BooleanPresentation booleanDisplayValue(BooleanDisplay displayAnnotation) {
		if (displayAnnotation != null) {
			return displayAnnotation.getPresentation();
		} else {
			return BooleanPresentation.CHECKBOX;
		}
	}

	/**
	 * The maximum of the {@link TLRange} annotation of the given model part.
	 *
	 * @return The maximum, or {@code null}, if none is given.
	 */
	public static Double getMaximum(TLModelPart modelPart) {
		return getMaximum(TLAnnotations.getAnnotation(modelPart, TLRange.class));
	}

	/**
	 * The configured maximum of the given range configuration.
	 *
	 * @param annotation
	 *        A configuration, or <code>null</code>.
	 */
	public static Double getMaximum(TLRange annotation) {
		if (annotation == null) {
			return null;
		}
		return annotation.getMaximum();
	}

	/**
	 * The minimum of the {@link TLRange} annotation of the given model part.
	 *
	 * @return The minimum, or {@code null}, if none is given.
	 */
	public static Double getMinimum(TLModelPart modelPart) {
		return getMinimum(TLAnnotations.getAnnotation(modelPart, TLRange.class));
	}

	/**
	 * The configured minimum of the given range configuration.
	 *
	 * @param annotation
	 *        A configuration, or <code>null</code>.
	 */
	public static Double getMinimum(TLRange annotation) {
		if (annotation == null) {
			return null;
		}
		return annotation.getMinimum();
	}

	/**
	 * The upper bound of the {@link TLSize} annotation of the given model part.
	 *
	 * @see #getUpperBound(TLSize)
	 */
	public static int getUpperBound(TLModelPart modelPart) {
		TLSize annotation = TLAnnotations.getAnnotation(modelPart, TLSize.class);
		return getUpperBound(annotation);
	}

	/**
	 * The upper bound of the given size annotation, or some default value, if none is given.
	 *
	 * @return {@link Integer#MAX_VALUE}, if the annotation declares
	 *         {@link TLSize#NO_UPPER_BOUND no upper bound}.
	 */
	public static int getUpperBound(TLSize annotation) {
		if (annotation == null) {
			return 255;
		}
		return toIntBound(annotation.getUpperBound());
	}

	/**
	 * The lower bound of the {@link TLSize} annotation of the given model part.
	 *
	 * @see #getLowerBound(TLSize)
	 */
	public static int getLowerBound(TLModelPart modelPart) {
		return getLowerBound(TLAnnotations.getAnnotation(modelPart, TLSize.class));
	}

	/**
	 * The lower bound of the given {@link TLSize} annotation, or <code>0</code>, if none is given.
	 */
	public static int getLowerBound(TLSize annotation) {
		if (annotation == null) {
			return 0;
		}
		return toIntBound(annotation.getLowerBound());
	}

	/**
	 * Converts a bound declared as {@code long} in a {@link TLSize} annotation to an {@code int}.
	 *
	 * @implNote Saturates at {@link Integer#MAX_VALUE} instead of truncating. Without this,
	 *           {@link TLSize#NO_UPPER_BOUND} ({@link Long#MAX_VALUE}) would become {@code -1},
	 *           making an unbounded size constraint reject every non-empty text.
	 */
	private static int toIntBound(long bound) {
		return (int) Math.min(bound, Integer.MAX_VALUE);
	}

	/**
	 * Returns the maximum length of the given {@link #isTextAttribute(TLStructuredTypePart) text
	 * attribute}.
	 * 
	 * @return The maxmimum length or <code>null</code> when none configured.
	 */
	public static Integer getLength(TLModelPart modelPart) {
		TLSize annotation = TLAnnotations.getAnnotation(modelPart, TLSize.class);
		if (annotation == null) {
			return null;
		}
		long upperBound = annotation.getUpperBound();
		if (upperBound >= TLSize.NO_UPPER_BOUND) {
			return null;
		}
		return toIntBound(upperBound);
	}

	/**
	 * Whether the given attribut should be rendered mult-line.
	 */
	public static boolean isMultiline(TLModelPart modelPart) {
		return isMultiline(TLAnnotations.getAnnotation(modelPart, MultiLine.class));
	}

	/**
	 * Whether the input element at the given edit location should be rendered mult-line.
	 */
	public static boolean isMultiline(EditContext editContext) {
		return isMultiline(TLAnnotations.getAnnotation(editContext, MultiLine.class));
	}

	/**
	 * {@link MultiLine#getValue()}, or a default, if none is given.
	 */
	public static boolean isMultiline(MultiLine annotation) {
		if (annotation == null) {
			return false;
		}
		return annotation.getValue();
	}

	/**
	 * The {@link ReferencePresentation} value of the annotation {@link ReferenceDisplay} for the
	 * given {@link EditContext}.
	 */
	public static ReferencePresentation getPresentation(EditContext context) {
		ReferenceDisplay annotation = context.getAnnotation(ReferenceDisplay.class);
		if (annotation == null) {
			return ReferencePresentation.POP_UP;
		}
		return annotation.getValue();
	}

	/**
	 * The {@link OptionsPresentation} value of the annotation {@link OptionsDisplay} for the given
	 * model part.
	 * 
	 * @param modelPart
	 *        The model part to get {@link OptionsPresentation}.
	 * @return May be <code>null</code>, when no {@link OptionsDisplay} is set.
	 */
	public static OptionsPresentation getOptionsPresentation(TLStructuredTypePart modelPart) {
		return getOptionsPresentation(TLAnnotations.getAnnotation(modelPart, OptionsDisplay.class),
			modelPart.getType());
	}

	/**
	 * The {@link OptionsPresentation} value of the given annotation, or the default given by the
	 * type.
	 */
	public static OptionsPresentation getOptionsPresentation(OptionsDisplay annotation, TLType targetType) {
		if (annotation != null) {
			return annotation.getValue();
		}
		OptionsDisplay targetTypeAnnotation = TLAnnotations.getAnnotation(targetType, OptionsDisplay.class);
		if (targetTypeAnnotation != null) {
			return targetTypeAnnotation.getValue();
		}
		return null;
	}

	/**
	 * Determines all {@link AttributeValueListener} relevant for the given
	 * {@link TLStructuredTypePart}. This includes also the {@link AttributeValueListener} annotated to
	 * the overridden parts.
	 * 
	 * @see TLValueListeners
	 */
	public static List<? extends AttributeValueListener> getValueListeners(TLStructuredTypePart attribute) {
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		List<PolymorphicConfiguration<? extends AttributeValueListener>> configs =
			AttributeOperations.getValueListenerConfigs(attribute);
		return TypedConfiguration.getInstanceList(context, configs);
	}

	/**
	 * Determines all {@link AttributeValueListener} configurations relevant for the given
	 * {@link TLStructuredTypePart}. This includes also the {@link AttributeValueListener} annotated to
	 * the overridden parts.
	 * 
	 * @see #getValueListeners(TLStructuredTypePart)
	 */
	public static List<PolymorphicConfiguration<? extends AttributeValueListener>> getValueListenerConfigs(
			TLStructuredTypePart attribute) {
		return getInheritedAnnotationEntries(attribute, TLValueListeners.class, TLValueListeners::getListeners,
			TLValueListeners::isIgnoreInherited);
	}

	/**
	 * Determines all {@link TLChangeHandler}s relevant for the given {@link TLStructuredTypePart}.
	 * This includes also the {@link TLChangeHandler}s annotated to the overridden parts.
	 * 
	 * @see TLChangeHandlers
	 */
	public static List<? extends TLChangeHandler> getChangeHandlers(TLStructuredTypePart attribute) {
		InstantiationContext context = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY;
		List<PolymorphicConfiguration<? extends TLChangeHandler>> configs =
			getInheritedAnnotationEntries(attribute, TLChangeHandlers.class, TLChangeHandlers::getHandlers,
				TLChangeHandlers::isIgnoreInherited);
		return TypedConfiguration.getInstanceList(context, configs);
	}

	/**
	 * Collects the entries of a list-valued annotation of the given attribute and of all attributes
	 * it overrides.
	 * 
	 * <p>
	 * The entries of an overridden attribute come before the entries of the overriding attribute.
	 * An attribute overridden on several paths contributes its entries once.
	 * </p>
	 * 
	 * @param attribute
	 *        The attribute to collect the entries for.
	 * @param annotationType
	 *        The type of the annotation holding the entries.
	 * @param entries
	 *        Access to the entries of an annotation.
	 * @param ignoreInherited
	 *        Whether an annotation hides the entries of the attributes overridden by the annotated
	 *        attribute.
	 * @return The entries of the given attribute and its overridden attributes. Must not be
	 *         modified.
	 */
	public static <A extends TLAnnotation, E> List<E> getInheritedAnnotationEntries(TLStructuredTypePart attribute,
			Class<A> annotationType, Function<? super A, List<E>> entries, Predicate<? super A> ignoreInherited) {
		Set<TLClassPart> overriddenParts;
		if (attribute instanceof TLClassPart classPart) {
			overriddenParts = TLModelUtil.getOverriddenParts(classPart);
		} else {
			overriddenParts = Collections.emptySet();
		}
		if (overriddenParts.isEmpty()) {
			return localAnnotationEntries(attribute, annotationType, entries);
		}
		return addInheritedAnnotationEntries(Collections.emptyList(), new HashSet<>(), overriddenParts,
			(TLClassPart) attribute, annotationType, entries, ignoreInherited);
	}

	private static <A extends TLAnnotation, E> List<E> addInheritedAnnotationEntries(List<E> allEntries,
			Set<TLClassPart> processedParts, Set<TLClassPart> overriddenParts, TLClassPart attribute,
			Class<A> annotationType, Function<? super A, List<E>> entries, Predicate<? super A> ignoreInherited) {
		boolean isNew = processedParts.add(attribute);
		if (!isNew) {
			// Attribute already processed
			return allEntries;
		}

		A annotation = attribute.getAnnotation(annotationType);
		if (annotation == null || !ignoreInherited.test(annotation)) {
			/* Sort all inherited entries before the local entries. */
			for (TLClassPart overridden : overriddenParts) {
				allEntries = addInheritedAnnotationEntries(allEntries, processedParts,
					TLModelUtil.getOverriddenParts(overridden), overridden, annotationType, entries, ignoreInherited);
			}
		}
		if (annotation == null) {
			// No locally annotated entries
			return allEntries;
		}
		if (allEntries.isEmpty()) {
			allEntries = new ArrayList<>();
		}
		allEntries.addAll(entries.apply(annotation));
		return allEntries;
	}

	private static <A extends TLAnnotation, E> List<E> localAnnotationEntries(TLStructuredTypePart attribute,
			Class<A> annotationType, Function<? super A, List<E>> entries) {
		A annotation = attribute.getAnnotation(annotationType);
		if (annotation == null) {
			return Collections.emptyList();
		}
		return entries.apply(annotation);
	}

	/**
	 * The folder type annotated at the given model part.
	 *
	 * @return The value of the {@link FolderType} annotation, or
	 *         {@link WebFolderFactory#STANDARD_FOLDER}, if there is none.
	 */
	public static String getFolderType(TLModelPart modelPart) {
		FolderType annotation = TLAnnotations.getAnnotation(modelPart, FolderType.class);
		if (annotation == null) {
			return WebFolderFactory.STANDARD_FOLDER;
		}
		return annotation.getValue();
	}

	/**
	 * Service method to get all parts of the given type which are
	 * {@link #isWebFolderAttribute(TLStructuredTypePart) web folder attributes}.
	 */
	public static List<TLStructuredTypePart> getWebFolderAttributes(TLStructuredType type) {
		List<TLStructuredTypePart> folderParts = new ArrayList<>(2);
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (isWebFolderAttribute(part)) {
				folderParts.add(part);
			}
		}
		return folderParts;
	}

	/**
	 * Whether the given attribute has the {@link WebFolder} type.
	 */
	public static boolean isWebFolderAttribute(TLStructuredTypePart attribute) {
		return WebFolder.WEB_FOLDER_TYPE.equals(TLModelUtil.qualifiedName(attribute.getType()));
	}

	/**
	 * Whether the type of the given attribute is the table type of the given table.
	 *
	 * @param expectedMetaObjectName
	 *        The name of the database table.
	 * @param attribute
	 *        The attribute to check, may be {@code null}.
	 */
	public static boolean isTableAttribute(String expectedMetaObjectName, TLStructuredTypePart attribute) {
		String tableName = ApplicationObjectUtil.tableTypeName(expectedMetaObjectName);
		return storesInTable(attribute, tableName);
	}

	/**
	 * Whether the given type is the table type with the given table name.
	 */
	public static boolean isTableType(String expectedMetaObjectName, TLType type) {
		String tableName = ApplicationObjectUtil.tableTypeName(expectedMetaObjectName);
		return storesInTable(type, tableName);
	}

	/**
	 * Whether the type of the given attribute is the interface type of the given table.
	 *
	 * @param expectedMetaObjectName
	 *        The name of the database table.
	 * @param attribute
	 *        The attribute to check, may be {@code null}.
	 */
	public static boolean isInterfaceTableAttribute(String expectedMetaObjectName, TLStructuredTypePart attribute) {
		String tableName = ApplicationObjectUtil.iTableTypeName(expectedMetaObjectName);
		return storesInTable(attribute, tableName);
	}

	private static boolean storesInTable(TLStructuredTypePart attribute, String tableName) {
		if (attribute == null) {
			return false;
		}
		TLType type = attribute.getType();
		return storesInTable(type, tableName);
	}

	/**
	 * Whether the given type stores its instances in the table type with the given name.
	 */
	private static boolean storesInTable(TLType type, String tableName) {
		if (!(type instanceof TLClass)) {
			return false;
		}
		return type.getName().equals(tableName);
	}

	/**
	 * Whether a search for the given attribute can be done by a range (from - to).
	 *
	 * @return Whether the given single-valued attribute is annotated with an enabled
	 *         {@link TLSearchRange}.
	 */
	public static boolean allowsSearchRange(TLStructuredTypePart attribute) {
		if (attribute.isMultiple()) {
			return false;
		}
		TLSearchRange attributeAnnotation = attribute.getAnnotation(TLSearchRange.class);
		if (attributeAnnotation != null) {
			return attributeAnnotation.getValue();
		}
		return false;
	}

	/**
	 * All classification attributes of the type of the given object that are displayed as
	 * {@link ClassificationPresentation#CHECKLIST check list}.
	 *
	 * @param element
	 *        The object whose type is inspected.
	 * @param includeSuperMetaElements
	 *        Whether to search in super types as well.
	 * @param includeSubMetaElements
	 *        Whether to search in sub types as well.
	 */
	public static Set<TLStructuredTypePart> getCheckListAttributes(final TLObject element,
			boolean includeSuperMetaElements, boolean includeSubMetaElements) {
		TLClass metaElement = (TLClass) element.tType();
		Set<TLStructuredTypePart> classificationAttributes = new HashSet<>(
			MetaElementUtil.getMetaAttributes(metaElement, LegacyTypeCodes.TYPE_CLASSIFICATION, includeSuperMetaElements, includeSubMetaElements));
		for (Iterator<TLStructuredTypePart> it = classificationAttributes.iterator(); it.hasNext();) {
			if (TLAnnotations.getClassificationPresentation(it.next()) != ClassificationPresentation.CHECKLIST) {
				it.remove();
			}
		}
		return classificationAttributes;
	}

	/**
	 * @deprecated Use {@link TLStructuredTypePart#getType()}.
	 */
	@Deprecated
	public static int getMetaAttributeType(TLStructuredTypePart metaAttribute) {
		return AttributeSettings.getInstance().getImplementationId(AttributeSettings.getConfigType(metaAttribute));
	}

	/**
	 * @deprecated Use {@link EditContext#getValueType()}.
	 */
	@Deprecated
	public static int getMetaAttributeType(EditContext editContext) {
		return AttributeSettings.getInstance().getImplementationId(AttributeSettings.getConfigType(editContext));
	}

	/**
	 * Whether the given attribute is a composition reference.
	 */
	public static boolean isComposition(TLTypePart attribute) {
		return attribute.getModelKind() == ModelKind.REFERENCE && ((TLReference) attribute).getEnd().isComposite();
	}

	/**
	 * Whether the given edit location edits a composition reference.
	 */
	public static boolean isComposition(EditContext editContext) {
		return editContext.isComposition();
	}

	/**
	 * Checks whether the given {@link TLStructuredTypePart} has a data type with the given
	 * qualified name.
	 * 
	 * @param expectedDataTypeName
	 *        Qualified name of a datatype.
	 * @param attribute
	 *        The attribute to check.
	 * 
	 * @see TypeSpec
	 * @see TypeSpec#DATE_TYPE
	 */
	public static boolean isDataTypeAttribute(String expectedDataTypeName, TLStructuredTypePart attribute) {
		if (attribute == null) {
			return false;
		}
		TLType type = attribute.getType();
	
		if (!isDataType(type)) {
			return false;
		}
	
		TLScope scope = type.getScope();
		if (!(scope instanceof TLModule)) {
			return false;
		}

		String dataTypeName = ((TLModule) scope).getName() + ":" + type.getName();
		return expectedDataTypeName.equals(dataTypeName);
	}

	/**
	 * Whether the given {@link TLType} is as data type.
	 */
	public static boolean isDataType(TLType type) {
		return type instanceof TLPrimitive;
	}

	/**
	 * Whether the given attribute has an enumeration type.
	 *
	 * @param attribute
	 *        The attribute to check, may be {@code null}.
	 */
	public static boolean isClassificationAttribute(TLStructuredTypePart attribute) {
		if (attribute == null) {
			return false;
		}
		return attribute.getType() instanceof TLEnumeration;
	}

	/**
	 * Whether the given attribute has the {@link Document} type.
	 */
	public static boolean isDocumentAttribute(TLStructuredTypePart attribute) {
		return Document.DOCUMENT_TYPE.equals(TLModelUtil.qualifiedName(attribute.getType()));
	}

	/**
	 * Whether the given attribute contains long or double values.
	 */
	public static boolean isNumberAttribute(TLStructuredTypePart attribute) {
		return isDataTypeAttribute(TypeSpec.LONG_TYPE, attribute)
				|| isDataTypeAttribute(TypeSpec.DOUBLE_TYPE, attribute);
	}

	/**
	 * Whether the attribute contains boolean values.
	 */
	public static boolean isBooleanAttribute(TLStructuredTypePart attribute) {
		return isDataTypeAttribute(TypeSpec.BOOLEAN_TYPE, attribute);
	}

	/**
	 * Whether the attribute contains tristate values.
	 */
	public static boolean isTristateAttribute(TLStructuredTypePart attribute) {
		return isDataTypeAttribute(TypeSpec.TRISTATE_TYPE, attribute);
	}

	/**
	 * Whether the attribute contains binary values.
	 */
	public static boolean isBinaryAttribute(TLStructuredTypePart attribute) {
		return isDataTypeAttribute(TypeSpec.BINARY_TYPE, attribute);
	}

	/**
	 * Whether the attribute contains text.
	 */
	public static boolean isTextAttribute(TLStructuredTypePart attribute) {
		return isDataTypeAttribute(TypeSpec.STRING_TYPE, attribute);
	}

	/**
	 * Whether the attribute contains date.
	 */
	public static boolean isDateAttribute(TLStructuredTypePart attribute) {
		if (attribute == null) {
			return false;
		}
		TLType type = attribute.getType();

		if (!(type instanceof TLPrimitive)) {
			return false;
		}

		return ((TLPrimitive) type).getKind() == Kind.DATE;
	}

	/**
	 * The {@link TLValidityCheck#getValue()} of the given attribute, or <code>null</code>
	 * if no such annotation exists.
	 */
	public static String getValidityCheckSpec(TLStructuredTypePart attribute) {
		TLValidityCheck validityAnnotation = attribute.getAnnotation(TLValidityCheck.class);
		if (validityAnnotation == null) {
			return null;
		}
		return validityAnnotation.getValue();
	}

	/**
	 * The configured option provider.
	 * 
	 * <p>
	 * The options of an attribute are defined by the first of:
	 * </p>
	 * <ol>
	 * <li>The {@link TLOptions} annotation of the attribute itself.</li>
	 * <li>The options of an attribute that the attribute overrides without specializing its value
	 * type. An override that specializes the value type does not use the options of the overridden
	 * attribute, since these are not necessarily valid values of the specialized type.</li>
	 * <li>The {@link TLOptions} annotation configured for the attribute in the attribute
	 * settings.</li>
	 * <li>The {@link TLOptions} annotation of the attribute's value type. Only an annotation defined
	 * at the value type itself applies, not one of a generalization of the value type.</li>
	 * </ol>
	 * 
	 * @return The option provider, or <code>null</code> if no options are defined for the given
	 *         attribute.
	 * 
	 * @see TLOptions
	 * @see #allOptions(EditContext)
	 */
	public static Generator getOptions(TLStructuredTypePart attribute) {
		Generator local = (Generator) attribute.tGetData(OPTIONS_ATTRIBUTE);
		if (local != null) {
			return local;
		}
		Generator overridden = getOptionsOfOverriddenWithSameType(attribute);
		if (overridden != null) {
			return overridden;
		}
		TLOptions defaultOptions = attribute.getAnnotation(TLOptions.class);
		if (defaultOptions == null) {
			return null;
		}
		return TLOptionsFactory.getGenerator(defaultOptions);
	}

	/**
	 * The options of the first attribute that the given attribute overrides without specializing
	 * its value type.
	 */
	private static Generator getOptionsOfOverriddenWithSameType(TLStructuredTypePart attribute) {
		if (!attribute.isOverride() || attribute.getOwner().getModelKind() != ModelKind.CLASS) {
			return null;
		}
		for (TLClassPart overridden : TLModelUtil.getOverriddenParts((TLClassPart) attribute)) {
			if (!overridden.getType().equals(attribute.getType())) {
				continue;
			}
			Generator result = getOptions(overridden);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	/**
	 * The configured constraint.
	 * 
	 * @see TLConstraint
	 */
	public static AttributedValueFilter getConstraint(TLStructuredTypePart attribute) {
		return (AttributedValueFilter) attribute.tGetData(CONSTRAINT_ATTRIBUTE);
	}

	/**
	 * Whether {@link #getClassifiers(TLStructuredTypePart)} exist.
	 */
	public static boolean isClassified(TLStructuredTypePart attribute) {
		return KBBasedMetaAttribute.USE_ATTRIBUTE_CLASSIFIERS && !AttributeOperations.getClassifiers(attribute).isEmpty();
	}

	/**
	 * Get a set of objects classifying the meta attribute.
	 * 
	 * @return never null;
	 */
	public static Set<TLClassifier> getClassifiers(TLStructuredTypePart attribute) {
		if (!KBBasedMetaAttribute.USE_ATTRIBUTE_CLASSIFIERS) {
			return Collections.emptySet();
		} else {
			return AssociationQueryUtil.resolveWrappers((KnowledgeObject) attribute.tHandle(), TLClassifier.class,
				KBBasedMetaAttribute.CLASSIFIER_QUERY);
		}
	}

	/**
	 * Sets the new {@link #getClassifiers(TLStructuredTypePart)}.
	 */
	public static void setClassifiers(TLStructuredTypePart attribute, Collection<? extends TLClassifier> classifiers) {
		KnowledgeObject handle = (KnowledgeObject) attribute.tHandle();
		KBUtils.deleteAllKI(handle.getOutgoingAssociations(AttributeClassifierManager.KA_CLASSIFIED_BY));
		if (classifiers != null) {
			for (TLClassifier classifier : classifiers) {
				AbstractWrapper.associateWith(attribute, classifier, AttributeClassifierManager.KA_CLASSIFIED_BY);
			}
		}
	}

	/**
	 * @deprecated Use {@link TLStructuredTypePart#getOwner()}
	 */
	@Deprecated
	public static TLClass getMetaElement(TLStructuredTypePart attribute) throws AttributeException {
		return (TLClass) attribute.getOwner();
	}

	/**
	 * Return the handler for validity checks and managing.
	 * 
	 * @return The requested {@link ValidityCheck}, never <code>null</code>.
	 * 
	 * @see TLValidityCheck
	 */
	public static ValidityCheck getValidityCheck(TLStructuredTypePart attribute) {
		return (ValidityCheck) attribute.tGetData(ConfiguredAttributeImpl.VALIDITY_CHECK_ATTRIBUTE);
	}

	/**
	 * Get the ids of all access rights on of the given to one of the given roles
	 * 
	 * @param roles
	 *        the roles to consider, may be null
	 * @return the set of access right ids, never null
	 */
	public static Set<BoundCommandGroup> getAccess(TLStructuredTypePart attribute,
			Collection<? extends BoundRole> roles) {
		if (roles == null || roles.isEmpty()) {
			return Collections.emptySet();
		}
		
		Map<BoundedRole, Set<BoundCommandGroup>> rightsByRole = ElementAccessHelper.getAccessRights(attribute);

		Set<BoundCommandGroup> result = new HashSet<>();
		for (BoundRole theRole : roles) {
			Collection<BoundCommandGroup> rights = rightsByRole.get(theRole);
			if (rights != null) {
				result.addAll(rights);
		    }
		}
		return result;
	}

	/**
	 * The {@link StorageImplementation} of the given attribute in the context of the given object.
	 * 
	 * <p>
	 * In contrast to {@link #getStorageImplementation(TLObject, TLStructuredTypePart)}, this method considers
	 * potential overrides of the given attribute in the concrete type of the given object.
	 * </p>
	 *
	 * @param object
	 *        The context that is accessed.
	 * @param attribute
	 *        The attribute to retrieve the storage implementation for.
	 * @return The {@link StorageImplementation} for the given attribute in the given concrete
	 *         context considering potential attribute overrides.
	 */
	public static StorageImplementation getStorageImplementation(TLObject object, TLStructuredTypePart attribute) {
		if (object == null) {
			return getStorageImplementation(attribute);
		}
		TLStructuredType type = object.tType();
		if (type == null) {
			return NO_STORAGE;
		}
		return getStorageImplementation(object, TLModelCacheService.getOperations().getPartAccess(type, attribute));
	}

	private static StorageImplementation getStorageImplementation(TLObject object, PartAccess access) {
		if (access.getPart() == null) {
			return NO_STORAGE;
		}
		if (object.tTransient()) {
			return TransientStorage.INSTANCE;
		}
		return (StorageImplementation) access.getStorage();
	}

	/**
	 * Encapsulation of operational semantics of this attribute.
	 * 
	 * @see #getStorageImplementation(TLObject, TLStructuredTypePart)
	 */
	public static StorageImplementation getStorageImplementation(TLStructuredTypePart attribute) {
		return (StorageImplementation) attribute.getStorageImplementation();
	}

	/**
	 * Whether the value of this attribute may not be set neither by the user in the UI nor by the
	 * application with explicit calls to {@link TLObject#tUpdate(TLStructuredTypePart, Object)}.
	 * 
	 * <p>
	 * A meta attribute might be read-only e.g. because:
	 * </p>
	 * 
	 * <ul>
	 * <li>There is no storage location for its value, because the value is computed on demand.</li>
	 * 
	 * <li>The value is fetched from another system, where no write-back is possible</li>.
	 * </ul>
	 */
	public static boolean isReadOnly(TLStructuredTypePart metaAttribute) {
		return metaAttribute.isDerived();
	}

	/**
	 * Check if the attribute works with single values or collections of values (true).
	 * 
	 * @return true if the attribute works with collections of values
	 */
	public static boolean isCollectionValued(TLStructuredTypePart attribute) {
		return attribute.isMultiple();
	}

	/**
	 * Add a value to a collection-valued attribute.
	 * 
	 * <p>
	 * If the attribute is ordered and the value is added to the end of the current collection.
	 * </p>
	 * 
	 * @param aKey
	 *        the attribute name
	 * @param aValue
	 *        the value to add
	 */
	public static void addValue(TLObject attributed, String aKey, Object aValue) {
		PersistentObjectImpl.addValue(attributed, aKey, aValue);
	}

	/**
	 * Remove a value from a collection-valued attribute
	 * 
	 * @param aKey
	 *        the attribute name
	 * @param aValue
	 *        the value
	 */
	public static void removeValue(TLObject attributed, String aKey, Object aValue) {
		PersistentObjectImpl.removeValue(attributed, aKey, aValue);
	}

	/**
	 * Sets the last change date of the given attribute to current date. This only takes effect on
	 * attributes that have an active validity check.
	 *
	 * @param part
	 *        the attribute to "touch"
	 */
	public static void touch(TLObject attributed, TLStructuredTypePart part) {
		PersistentObjectImpl.touch(attributed, part);
	}

	/**
	 * Sets the last change date of the given attribute to the given date.
	 * 
	 * @param part
	 *        the attribute to "touch"
	 * @param aDate
	 *        the date to set the last changed date attribute
	 */
	public static void touch(TLObject attributed, TLStructuredTypePart part, Date aDate) {
		attributed.tSetData(PersistentObjectImpl.getTouchProperty(part), aDate);
	}

	/**
	 * Get the time stamp of the last touch to the given attribute. If there is no validity time
	 * specified for the attribute, this method will return 0 (zero).
	 *
	 * @param part
	 *        the attribute
	 * @return the time the attribute was last touched (timestamp in milliseconds), 0 (zero) if no
	 *         validity time is specified for the attribute.
	 */
	public static Date getLastChangeDate(TLObject attributed, TLStructuredTypePart part) {
		return attributed.tGetDataDate(PersistentObjectImpl.getTouchProperty(part));
	}

	/**
	 * Whether the field for the given attribute is rendered over the whole line.
	 * 
	 * <p>
	 * The annotations of the edit location decide, see {@link #annotatedWholeLine(EditContext)}.
	 * Without such annotation, the kind of the value decides: multi-line texts, compositions and
	 * folders need the whole line.
	 * </p>
	 * 
	 * @param attribute
	 *        The displayed attribute.
	 * @param context
	 *        The location, the attribute is displayed at.
	 */
	public static boolean renderWholeLine(TLStructuredTypePart attribute, EditContext context) {
		Boolean annotated = annotatedWholeLine(context);
		if (annotated != null) {
			return annotated.booleanValue();
		}

		ConfigType configType = attribute.getAnnotation(ConfigType.class);
		if (configType == null) {
			configType = attribute.getType().getAnnotation(ConfigType.class);
			if (configType == null) {
				return false;
			}
		}
		switch (configType.getValue()) {
			case LegacyTypeCodes.IMPLEMENTATION_COMPOSITION:
			case CONFIG_TYPE_WEBFOLDER:
				return true;
			case CONFIG_TYPE_REFERENCE:
				return context.isComposition();
			case LegacyTypeCodes.IMPLEMENTATION_STRING:
			case CONFIG_TYPE_NAME:
			case CONFIG_TYPE_URL:
				return isMultiline(context.getAnnotation(MultiLine.class));
			default:
				return false;
		}
	}

	/**
	 * Whether the annotations of the given edit location request to render its field over the whole
	 * line.
	 * 
	 * @return The annotated decision, <code>null</code> if the annotations say nothing.
	 * 
	 * @see RenderWholeLineAnnotation
	 * @see ReferencePresentation#TABLE
	 */
	public static Boolean annotatedWholeLine(EditContext context) {
		RenderWholeLineAnnotation wholeLineAnnotation = context.getAnnotation(RenderWholeLineAnnotation.class);
		if (wholeLineAnnotation != null) {
			return wholeLineAnnotation.getValue();
		}
		ReferenceDisplay referenceDisplayAnnotation = context.getAnnotation(ReferenceDisplay.class);
		if (referenceDisplayAnnotation != null
			&& ReferencePresentation.TABLE == referenceDisplayAnnotation.getValue()) {
			return Boolean.TRUE;
		}
		return null;
	}

	/**
	 * Determines the position of the label of the given attribute.
	 * 
	 * @param attribute
	 *        The attribute to get label position for.
	 * @param context
	 *        Context in which the attribute is edited.
	 * 
	 * @return The {@link LabelPosition position} where the label is rendered, or <code>null</code>
	 *         if not specified.
	 */
	public static LabelPosition labelPosition(TLStructuredTypePart attribute, EditContext context) {
		return LabelPosition.nonNull(labelPositionOrNull(attribute, context));
	}

	/**
	 * The annotated {@link LabelPosition} for the given attribute in the given context or
	 * <code>null</code>.
	 */
	public static LabelPosition labelPositionOrNull(TLStructuredTypePart attribute, EditContext context) {
		if (context != null) {
			return labelPositionOrNull(attribute, context.getAnnotation(LabelPositionAnnotation.class));
		} else {
			return labelPositionOrNull(attribute);
		}
	}

	/**
	 * Determines the position of the label of the given attribute.
	 * 
	 * @param attribute
	 *        The attribute to get label position for.
	 * 
	 * @return The {@link LabelPosition position} where the label is rendered.
	 */
	public static LabelPosition labelPosition(TLStructuredTypePart attribute) {
		return LabelPosition.nonNull(labelPositionOrNull(attribute));
	}

	/**
	 * The {@link LabelPosition} annotated to the given attribute or <code>null</code>.
	 */
	public static LabelPosition labelPositionOrNull(TLStructuredTypePart attribute) {
		return labelPositionOrNull(attribute, attribute.getAnnotation(LabelPositionAnnotation.class));
	}

	private static LabelPosition labelPositionOrNull(TLStructuredTypePart attribute,
			LabelPositionAnnotation annotation) {
		if (annotation != null) {
			return annotation.getValue();
		}

		if (isBooleanAttribute(attribute) || isTristateAttribute(attribute)) {
			BooleanPresentation booleanDisplay = getBooleanDisplay(attribute);
			// A check box and a switch are small enough to stand before the text naming them,
			// while a choice between labelled options is a field like any other.
			if (booleanDisplay == BooleanPresentation.CHECKBOX || booleanDisplay == BooleanPresentation.SWITCH) {
				return LabelPosition.AFTER_VALUE;
			}
		}
		if (isComposition(attribute)) {
			return LabelPosition.HIDE_LABEL;
		}

		return null;
	}
}
