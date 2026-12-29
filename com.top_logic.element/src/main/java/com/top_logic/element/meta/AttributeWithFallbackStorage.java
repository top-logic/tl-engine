/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Container;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.Step;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.func.Function4;
import com.top_logic.basic.type.PrimitiveTypeUtil;
import com.top_logic.basic.util.Utils;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.layout.meta.TLStructuredTypePartEditModel;
import com.top_logic.element.layout.meta.TLStructuredTypePartModel;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.ReverseStorage;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.cache.TLModelCacheService;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link StorageImplementation} that creates an overlay of storage attribute with a fallback
 * attribute providing a value, if no explicit value has been set to the storage attribute.
 *
 * <p>
 * A reference with this storage is navigated backwards through its storage attribute and its
 * fallback attribute.
 * </p>
 */
@InApp
public class AttributeWithFallbackStorage extends AbstractStorageBase<AttributeWithFallbackStorage.Config<?>>
		implements StorageWithFallback, ReferenceStorage {

	/**
	 * Configuration options for {@link AttributeWithFallbackStorage}.
	 */
	@TagName("fallback-storage")
	public interface Config<I extends AttributeWithFallbackStorage> extends AbstractStorageBase.Config<I>, ConfigPart {

		/**
		 * @see #getStorageAnnotation()
		 */
		public static final String STORAGE_ANNOTATION = "storage-annotation";

		/**
		 * @see #getStorageAttribute()
		 */
		public static final String STORAGE_ATTRIBUTE = "storage-attribute";

		/**
		 * @see #getFallbackAttribute()
		 */
		public static final String FALLBACK_ATTRIBUTE = "fallback-attribute";

		/**
		 * The {@link TLStorage} annotation that uses this implementation.
		 */
		@Name(STORAGE_ANNOTATION)
		@Hidden
		@Container
		TLStorage getStorageAnnotation();

		/**
		 * The name of the attribute to store explicitly set values.
		 * 
		 * <p>
		 * The attribute must be defined in the same type as the attribute with fallback.
		 * </p>
		 * 
		 * <p>
		 * The attribute must be able to hold "no value", because the fallback applies only then. For
		 * an attribute of type <code>tl.core:Boolean</code>, which is never empty, choose a storage
		 * attribute of type <code>tl.core:Tristate</code>.
		 * </p>
		 */
		@Options(fun = StorageAttributes.class, mapping = LocalPartName.class, args = {
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.EDITING, type = TLStructuredTypePartModel.class) }),
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.EDIT_MODEL, type = TLStructuredTypePartModel.class),
				@Step(value = TLStructuredTypePartEditModel.CONTEXT_TYPE, type = TLStructuredTypePartEditModel.class) }),
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.RESOLVED_TYPE, type = TLStructuredTypePartModel.class) }),
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.MULTIPLE_PROPERTY, type = TLStructuredTypePartModel.class) }),
		})
		@Name(STORAGE_ATTRIBUTE)
		@Mandatory
		String getStorageAttribute();

		/**
		 * The attribute to take fallback values from, if no value was explicitly set.
		 * 
		 * <p>
		 * The attribute must be defined in the same type as the attribute with fallback.
		 * </p>
		 */
		@Options(fun = CompatibleAttributes.class, mapping = LocalPartName.class, args = {
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.EDITING, type = TLStructuredTypePartModel.class) }),
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.EDIT_MODEL, type = TLStructuredTypePartModel.class),
				@Step(value = TLStructuredTypePartEditModel.CONTEXT_TYPE, type = TLStructuredTypePartEditModel.class) }),
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.RESOLVED_TYPE, type = TLStructuredTypePartModel.class) }),
			@Ref(steps = {
				@Step(STORAGE_ANNOTATION),
				@Step(TLAttributeAnnotation.ANNOTATED),
				@Step(value = TLStructuredTypePartModel.MULTIPLE_PROPERTY, type = TLStructuredTypePartModel.class) }),
		})
		@Name(FALLBACK_ATTRIBUTE)
		@Mandatory
		String getFallbackAttribute();

		/**
		 * CSS class to set on values that have an explicit value assigned.
		 * 
		 * <p>
		 * There are a number of pre-defined CSS classes for highlighting:
		 * </p>
		 * 
		 * <ul>
		 * <li><code>tl-info</code></li>
		 * <li><code>tl-success</code></li>
		 * <li><code>tl-warning</code></li>
		 * <li><code>tl-danger</code></li>
		 * <li><code>tl-debug</code></li>
		 * <li><code>tl-accent-1</code></li>
		 * <li><code>tl-accent-2</code></li>
		 * <li><code>tl-accent-3</code></li>
		 * </ul>
		 * 
		 * <p>
		 * All these classes can be combined with the class <code>tl-lighter</code> to make the
		 * highlighting less prominent.
		 * </p>
		 */
		@Nullable
		@StringDefault("tl-info")
		String getCssExplicit();

		/**
		 * CSS class to set on locations where the fallback value is used.
		 * 
		 * <p>
		 * There are a number of pre-defined CSS classes for highlighting:
		 * </p>
		 * 
		 * <ul>
		 * <li><code>tl-info</code></li>
		 * <li><code>tl-success</code></li>
		 * <li><code>tl-warning</code></li>
		 * <li><code>tl-danger</code></li>
		 * <li><code>tl-debug</code></li>
		 * <li><code>tl-accent-1</code></li>
		 * <li><code>tl-accent-2</code></li>
		 * <li><code>tl-accent-3</code></li>
		 * </ul>
		 * 
		 * <p>
		 * All these classes can be combined with the class <code>tl-lighter</code> to make the
		 * highlighting less prominent.
		 * </p>
		 */
		@Nullable
		@StringDefault("tl-debug")
		String getCssFallback();

		/**
		 * {@link OptionMapping} of a {@link TLTypePart} to its name.
		 */
		class LocalPartName implements OptionMapping {
			@Override
			public Object toSelection(Object option) {
				if (option instanceof TLStructuredTypePart part) {
					return part.getName();
				}
				return null;
			}
		}

		/**
		 * Options for {@link Config#getFallbackAttribute()}: the attributes of the same type.
		 */
		class CompatibleAttributes extends
				Function4<List<? extends TLStructuredTypePart>, TLStructuredTypePart, TLStructuredType, TLType, Boolean> {

			@Override
			public List<? extends TLStructuredTypePart> apply(TLStructuredTypePart self, TLStructuredType contextType,
					TLType attributeType, Boolean multiple) {
				if (contextType == null || attributeType == null) {
					return Collections.emptyList();
				}

				return contextType.getAllParts().stream()
					.filter(p -> p != self)
					.filter(p -> p.getType() == attributeType)
					.filter(p -> p.isMultiple() == Utils.isTrue(multiple))
					.toList();
			}
		}

		/**
		 * Options for {@link Config#getStorageAttribute()}.
		 *
		 * <p>
		 * In addition to the attributes of the same type, an attribute that cannot be empty can store
		 * its explicit value in an attribute that holds the same values and "no value", see
		 * {@link #addsNoValue(TLType, TLType)}. Those attributes come first.
		 * </p>
		 */
		class StorageAttributes extends CompatibleAttributes {

			@Override
			public List<? extends TLStructuredTypePart> apply(TLStructuredTypePart self, TLStructuredType contextType,
					TLType attributeType, Boolean multiple) {
				List<? extends TLStructuredTypePart> sameType =
					super.apply(self, contextType, attributeType, multiple);
				if (contextType == null || attributeType == null || Utils.isTrue(multiple)) {
					return sameType;
				}

				List<TLStructuredTypePart> result = new ArrayList<>();
				contextType.getAllParts().stream()
					.filter(p -> p != self)
					.filter(p -> !p.isMultiple())
					.filter(p -> addsNoValue(p.getType(), attributeType))
					.forEach(result::add);
				result.addAll(sameType);
				return result;
			}

			/**
			 * Whether the given storage type holds the values of the given value type and "no value",
			 * which the value type cannot represent.
			 */
			private static boolean addsNoValue(TLType storageType, TLType valueType) {
				if (!(storageType instanceof TLPrimitive storage) || !(valueType instanceof TLPrimitive value)) {
					return false;
				}
				StorageMapping<?> storageMapping = storage.getStorageMapping();
				StorageMapping<?> valueMapping = value.getStorageMapping();
				if (storageMapping == null || valueMapping == null) {
					return false;
				}
				return storageMapping.canHoldNoValue() && !valueMapping.canHoldNoValue()
					&& PrimitiveTypeUtil.asNonPrimitive(storageMapping.getApplicationType()) == PrimitiveTypeUtil
						.asNonPrimitive(valueMapping.getApplicationType());
			}
		}
	}

	private TLStructuredTypePart _storageAttr;

	private TLStructuredTypePart _fallbackAttr;

	private final String _cssExplicit;

	private final String _cssFallback;

	/**
	 * Creates a {@link AttributeWithFallbackStorage} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public AttributeWithFallbackStorage(InstantiationContext context, Config<?> config) {
		super(context, config);

		_cssExplicit = config.getCssExplicit();
		_cssFallback = config.getCssFallback();
	}

	@Override
	public void init(TLStructuredTypePart attribute) {
		super.init(attribute);

		_storageAttr = attribute.getOwner().getPart(getConfig().getStorageAttribute()).getDefinition();
		_fallbackAttr = attribute.getOwner().getPart(getConfig().getFallbackAttribute()).getDefinition();

		assert _storageAttr != attribute.getDefinition() : "A fallback attribute '"
			+ TLModelUtil.qualifiedName(attribute) + "' cannot be defined with itself as storage.";
	}

	/**
	 * The storage attribute of the given attribute, if the attribute has an
	 * {@link AttributeWithFallbackStorage} whose fallback never applies to a stored object of the
	 * given type, because the storage attribute cannot be empty.
	 *
	 * <p>
	 * The check reads the storage configuration of the attribute and does not create its storage. It
	 * serves the model load of the engine. An application uses {@link #canInherit(TLStructuredType)}.
	 * </p>
	 *
	 * @param type
	 *        The type defining the storage attribute.
	 * @param attribute
	 *        An attribute of the given type.
	 * @return <code>null</code>, if the attribute has no fallback, or its fallback applies to objects
	 *         without explicit value.
	 */
	@FrameworkInternal
	public static TLStructuredTypePart getStorageNeverEmpty(TLStructuredType type, TLStructuredTypePart attribute) {
		if (!isStoredProperty(attribute) || !(PrimitiveStorage.storageConfig(attribute) instanceof Config<?> config)) {
			return null;
		}
		TLStructuredTypePart storageAttr = type.getPart(config.getStorageAttribute());
		if (storageAttr == null || !isStoredProperty(storageAttr)
			|| !(PrimitiveStorage.storageConfig(storageAttr) instanceof PrimitiveStorage.Config<?>)) {
			return null;
		}
		return storageAttr.getStorageImplementation().canHoldNoValue(storageAttr) ? null : storageAttr;
	}

	private static boolean isStoredProperty(TLStructuredTypePart part) {
		return part instanceof TLProperty && !part.isAbstract();
	}

	/**
	 * The attribute storing explicitly set values.
	 */
	@Override
	public TLStructuredTypePart getStorageAttr() {
		return _storageAttr;
	}

	/**
	 * The attribute that provides fallback values if no value has been explicitly set.
	 */
	public TLStructuredTypePart getFallbackAttr() {
		return _fallbackAttr;
	}

	@Override
	public boolean canInherit() {
		return typesWith(getAttribute()).stream().anyMatch(this::canInherit);
	}

	/**
	 * The attributes from which this storage takes the value of its attribute, as they are defined in
	 * the types of the objects having the attribute.
	 *
	 * <p>
	 * These are the {@link #getStorageAttr() storage attribute} and, for a type that
	 * {@link #canInherit(TLStructuredType) can inherit}, the {@link #getFallbackAttr() fallback
	 * attribute}. An abstract attribute is not contained, because it has no values.
	 * </p>
	 */
	public Set<TLStructuredTypePart> getSourceParts() {
		Set<TLStructuredTypePart> result = new LinkedHashSet<>();
		for (TLStructuredType type : typesWith(getAttribute())) {
			result.add(type.getPart(getConfig().getStorageAttribute()));
			if (canInherit(type)) {
				result.add(type.getPart(getConfig().getFallbackAttribute()));
			}
		}
		result.removeIf(TLStructuredTypePart::isAbstract);
		return result;
	}

	@Override
	public String getCssExplicit() {
		return _cssExplicit;
	}

	@Override
	public String getCssFallback() {
		return _cssFallback;
	}

	@Override
	public void checkUpdate(AttributeUpdate update) throws TopLogicException {
		AttributeOperations.getStorageImplementation(storageAttr(update.getType())).checkUpdate(update);
	}

	@Override
	public void initUpdate(TLObject object, TLStructuredTypePart attribute, AttributeUpdate update) {
		if (update.isDisabled()) {
			/* Use default value (either explicit or default value) as value because the user has no
			 * chance to update the value and must therefore see the correct value. */
			super.initUpdate(object, attribute, update);
		} else {
			update.setValue(object.tValue(storageAttr(object.tType())));
		}
	}

	@Override
	public void update(AttributeUpdate update) throws AttributeException {
		if (update.isChanged()) {
			TLObject object = update.getObject();
			AttributeOperations.setAttributeValue(object, storageAttr(object.tType()), update.getEditedValue());
		}
	}

	@Override
	public Object getAttributeValue(TLObject object, TLStructuredTypePart attribute) {
		return valueInForce(object, attribute, getExplicitValue(object, attribute));
	}

	/**
	 * The given explicit value, or the fallback value if the explicit value is empty.
	 *
	 * <p>
	 * If this attribute {@link #canInherit(TLStructuredType) cannot inherit} its value, an object that
	 * is not yet stored has the value that its storage attribute gets when the object is stored.
	 * </p>
	 */
	private Object valueInForce(TLObject object, TLStructuredTypePart attribute, Object explicitValue) {
		if (usesFallback(object, explicitValue)) {
			return getFallbackValue(object, attribute);
		}
		if (Utils.isEmpty(explicitValue)) {
			return TLModelUtil.getEmptyValue(storageAttr(object.tType()));
		}
		return explicitValue;
	}

	/**
	 * The objects whose value of the given reference contains the given object.
	 *
	 * <p>
	 * These are the objects whose explicit value contains the given object, and the objects whose
	 * {@link #usesFallback(TLObject, Object) fallback value applies} and contains the given object. An
	 * object with an explicit value is not found through the fallback value it hides. Only instances of the
	 * owner of the given reference are found, even if the storage attribute or the fallback
	 * attribute is defined on a more general type.
	 * </p>
	 */
	@Override
	public Set<? extends TLObject> getReferers(TLObject self, TLReference reference) {
		TLStructuredType owner = reference.getOwner();
		Set<TLObject> result = new HashSet<>();
		for (TLObject referer : self.tReferers((TLReference) _storageAttr)) {
			if (TLModelUtil.isCompatibleInstance(owner, referer)) {
				result.add(referer);
			}
		}
		if (canInherit()) {
			for (TLObject referer : self.tReferers((TLReference) _fallbackAttr)) {
				if (TLModelUtil.isCompatibleInstance(owner, referer)
					&& usesFallback(referer, getExplicitValue(referer, reference))) {
					result.add(referer);
				}
			}
		}
		return result;
	}

	/**
	 * Whether the storage attribute and, if the fallback value can apply, the fallback attribute
	 * are references that {@link TLReference#supportsReferers() support backwards navigation}.
	 */
	@Override
	public boolean supportsReferers(TLReference reference) {
		if (!(_storageAttr instanceof TLReference storageReference) || !storageReference.supportsReferers()) {
			return false;
		}
		if (!canInherit()) {
			return true;
		}
		return _fallbackAttr instanceof TLReference fallbackReference && fallbackReference.supportsReferers();
	}

	@Override
	public Object getFallbackValue(TLObject object, TLStructuredTypePart attribute) {
		return object.tValue(definedIn(object.tType(), _fallbackAttr));
	}

	@Override
	public Object getExplicitValue(TLObject object, TLStructuredTypePart attribute) {
		return object.tValue(storageAttr(object.tType()));
	}

	@Override
	public void setExplicitValue(TLObject object, TLStructuredTypePart attribute, Object value) {
		object.tUpdate(storageAttr(object.tType()), value);
	}

	@Override
	public Object getFormValue(TLFormObjectBase object, TLStructuredTypePart attribute) {
		return valueInForce(object, attribute, object.getFieldValue(attribute));
	}

	@Override
	public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newEntry)
			throws NoSuchAttributeException, IllegalArgumentException {
		AttributeOperations.addAttributeValue(object, storageAttr(object.tType()), newEntry);
	}

	@Override
	public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object oldEntry)
			throws NoSuchAttributeException {
		AttributeOperations.removeAttributeValue(object, storageAttr(object.tType()), oldEntry);
	}

	@Override
	protected void internalSetAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newValue)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		AttributeOperations.setAttributeValue(object, storageAttr(object.tType()), newValue);
	}

	/**
	 * Loads the values of the storage attribute and, if this attribute {@link #canInherit() can
	 * inherit} its value, the values of the fallback attribute.
	 */
	@Override
	public PreloadContribution getPreload() {
		return AttributePreload.preload(getAttribute());
	}

	/**
	 * Loads the objects referring to given values through the storage attribute and, if this
	 * attribute {@link #canInherit() can inherit} its value, through the fallback attribute.
	 */
	@Override
	public PreloadContribution getReversePreload() {
		return AttributePreload.reversePreload(getAttribute());
	}

	/**
	 * Registers the locators of all attributes that can supply the value of the given attribute.
	 *
	 * <p>
	 * A change of the fallback attribute is also reported for an object whose explicit value hides
	 * the fallback value.
	 * </p>
	 */
	@Override
	public void addChangeLocators(TLStructuredTypePart attribute,
			BiConsumer<? super MetaObject, ? super ChangeLocator> locators) {
		for (Source source : sourcesInAllTypes()) {
			source.storage().addChangeLocators(source.attribute(),
				(table, locator) -> locators.accept(table, source.locateOwners(locator)));
		}
	}

	/**
	 * Whether changes of all attributes that can supply the value of this attribute are detected.
	 */
	@Override
	public boolean canDetectValueChanges() {
		return sourcesInAllTypes().stream().allMatch(source -> source.storage().canDetectValueChanges());
	}

	/**
	 * The {@link Source}s of this attribute in all types that have it.
	 */
	private Set<Source> sourcesInAllTypes() {
		Set<Source> result = new LinkedHashSet<>();
		for (TLStructuredType type : typesWith(getAttribute())) {
			addSources(result, type);
		}
		// The values of an abstract attribute are those of its overrides.
		result.removeIf(source -> source.attribute().isAbstract());
		return result;
	}

	/**
	 * The concrete types whose objects have the given attribute and do not override it. The owner of
	 * the attribute, if there are none.
	 */
	private static Set<TLStructuredType> typesWith(TLStructuredTypePart attribute) {
		Set<TLStructuredType> result = new LinkedHashSet<>();
		TLStructuredType owner = attribute.getOwner();
		if (owner instanceof TLClass ownerClass) {
			for (Set<TLClass> types : AttributeOperations.typesByTableName(ownerClass).values()) {
				for (TLClass type : types) {
					if (attribute.equals(type.getPart(attribute.getName()))) {
						result.add(type);
					}
				}
			}
		}
		if (result.isEmpty()) {
			result.add(owner);
		}
		return result;
	}

	/**
	 * Adds the attributes that supply the value of this attribute for instances of the given type.
	 *
	 * @implNote The sources are determined on each use, because the storages of the other attributes
	 *           need not be available, when this storage is initialized.
	 */
	private void addSources(Set<Source> result, TLStructuredType type) {
		addSources(result, new HashSet<>(), type, new Source(getAttribute(), this, List.of()));
	}

	/**
	 * Adds the given source, resolving attributes with fallback to the attributes that store their
	 * values.
	 *
	 * @param path
	 *        The attributes being resolved. The attributes of a model can use each other as storage,
	 *        fallback and inverse reference in a cycle.
	 * @param type
	 *        The type in whose context the storage attribute and the fallback attribute are
	 *        resolved: it can override the attributes of its generalizations.
	 */
	private static void addSources(Set<Source> result, Set<SourceAccess> path, TLStructuredType type, Source source) {
		SourceAccess access = source.access();
		if (!path.add(access)) {
			return;
		}
		if (source.storage() instanceof AttributeWithFallbackStorage withFallback) {
			Config<?> config = withFallback.getConfig();
			addSources(result, path, type, source.suppliedBy(type.getPart(config.getStorageAttribute())));
			if (withFallback.canInherit(type)) {
				addSources(result, path, type, source.suppliedBy(type.getPart(config.getFallbackAttribute())));
			}
		} else if (source.storage() instanceof ReverseStorage<?> inverse && invertsFallback(inverse)) {
			for (TLStructuredTypePart forward : inverse.getForwardParts()) {
				for (TLStructuredType forwardType : typesWith(forward)) {
					addSources(result, path, forwardType, source.inverseOf(forward));
				}
			}
		} else {
			result.add(source);
		}
		path.remove(access);
	}

	private static boolean invertsFallback(ReverseStorage<?> inverse) {
		return inverse.getForwardParts().stream()
			.anyMatch(
				part -> AttributeOperations.getStorageImplementation(part) instanceof AttributeWithFallbackStorage);
	}

	/**
	 * An attribute that supplies values of an attribute with fallback.
	 *
	 * @param inverted
	 *        The references that are navigated backwards from the attribute with fallback to the
	 *        supplying attribute, in this order. Empty, if the supplying attribute has the same
	 *        owner as the attribute with fallback.
	 */
	private record Source(TLStructuredTypePart attribute, StorageImplementation storage,
			List<TLStructuredTypePart> inverted) {

		/**
		 * The given attribute of the same object, that supplies the value of this one.
		 */
		Source suppliedBy(TLStructuredTypePart supplier) {
			return new Source(supplier, AttributeOperations.getStorageImplementation(supplier), inverted);
		}

		/**
		 * The given reference, whose inverse is this one.
		 */
		Source inverseOf(TLStructuredTypePart forward) {
			List<TLStructuredTypePart> newInverted = new ArrayList<>(inverted);
			newInverted.add(forward);
			return new Source(forward, AttributeOperations.getStorageImplementation(forward), newInverted);
		}

		/**
		 * Whether the values are the objects referring to an object through the attribute.
		 */
		boolean isInverse() {
			return inverted.size() % 2 != 0;
		}

		SourceAccess access() {
			return new SourceAccess(attribute, isInverse());
		}

		/**
		 * Locator for the objects whose attribute with fallback may have changed, from the locator
		 * for the objects whose supplying attribute may have changed.
		 */
		ChangeLocator locateOwners(ChangeLocator locator) {
			ChangeLocator result = locator;
			for (int n = inverted.size() - 1; n >= 0; n--) {
				result = ReverseStorage.reverseLocator(inverted.get(n), result);
			}
			return result;
		}
	}

	/**
	 * The navigation of an attribute in one direction.
	 */
	private record SourceAccess(TLStructuredTypePart attribute, boolean inverse) {
		// Pure value.
	}

	/**
	 * The {@link #getStorageAttr() storage attribute} as the given type defines it.
	 */
	private TLStructuredTypePart storageAttr(TLStructuredType type) {
		return definedIn(type, _storageAttr);
	}

	/**
	 * The given attribute as the given type defines it, the attribute itself if the type does not have
	 * it.
	 */
	private static TLStructuredTypePart definedIn(TLStructuredType type, TLStructuredTypePart attribute) {
		if (type == null) {
			return attribute;
		}
		TLStructuredTypePart result = TLModelCacheService.getOperations().getPartAccess(type, attribute).getPart();
		return result == null ? attribute : result;
	}

}
