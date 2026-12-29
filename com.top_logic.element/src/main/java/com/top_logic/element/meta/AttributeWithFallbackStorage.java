/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
import com.top_logic.dob.ex.NoSuchAttributeException;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.layout.meta.TLStructuredTypePartEditModel;
import com.top_logic.element.layout.meta.TLStructuredTypePartModel;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.element.meta.kbbased.storage.ReverseStorage;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.form.values.edit.annotation.Options;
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
import com.top_logic.model.export.ConcatenatedPreloadContribution;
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
	 * {@link AttributeWithFallbackStorage} whose fallback never applies to a stored object, because
	 * the storage attribute cannot be empty.
	 *
	 * <p>
	 * The check reads the storage configuration of the attribute and does not create its storage. It
	 * serves the model load of the engine. An application uses {@link #canInherit()}.
	 * </p>
	 *
	 * @return <code>null</code>, if the attribute has no fallback, or its fallback applies to objects
	 *         without explicit value.
	 */
	@FrameworkInternal
	public static TLStructuredTypePart getStorageNeverEmpty(TLStructuredTypePart attribute) {
		if (!isStoredProperty(attribute) || !(PrimitiveStorage.storageConfig(attribute) instanceof Config<?> config)) {
			return null;
		}
		TLStructuredTypePart storageAttr = attribute.getOwner().getPart(config.getStorageAttribute());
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
	public String getCssExplicit() {
		return _cssExplicit;
	}

	@Override
	public String getCssFallback() {
		return _cssFallback;
	}

	@Override
	public void checkUpdate(AttributeUpdate update) throws TopLogicException {
		storage().checkUpdate(update);
	}

	@Override
	public void initUpdate(TLObject object, TLStructuredTypePart attribute, AttributeUpdate update) {
		if (update.isDisabled()) {
			/* Use default value (either explicit or default value) as value because the user has no
			 * chance to update the value and must therefore see the correct value. */
			super.initUpdate(object, attribute, update);
		} else {
			update.setValue(object.tValue(_storageAttr));
		}
	}

	@Override
	public void update(AttributeUpdate update) throws AttributeException {
		if (update.isChanged()) {
			storage().setAttributeValue(update.getObject(), _storageAttr, update.getEditedValue());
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
	 * If this attribute {@link #canInherit() cannot inherit} its value, an object that is not yet
	 * stored has the value that its storage attribute gets when the object is stored.
	 * </p>
	 */
	private Object valueInForce(TLObject object, TLStructuredTypePart attribute, Object explicitValue) {
		if (usesFallback(explicitValue)) {
			return getFallbackValue(object, attribute);
		}
		if (Utils.isEmpty(explicitValue)) {
			return TLModelUtil.getEmptyValue(_storageAttr);
		}
		return explicitValue;
	}

	/**
	 * The objects whose value of the given reference contains the given object.
	 *
	 * <p>
	 * These are the objects whose explicit value contains the given object, and the objects whose
	 * {@link #usesFallback(Object) fallback value applies} and contains the given object. An object
	 * with an explicit value is not found through the fallback value it hides. Only instances of the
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
					&& usesFallback(getExplicitValue(referer, reference))) {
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
		return object.tValue(_fallbackAttr);
	}

	@Override
	public Object getExplicitValue(TLObject object, TLStructuredTypePart attribute) {
		return object.tValue(_storageAttr);
	}

	@Override
	public void setExplicitValue(TLObject object, TLStructuredTypePart attribute, Object value) {
		object.tUpdate(_storageAttr, value);
	}

	@Override
	public Object getFormValue(TLFormObjectBase object, TLStructuredTypePart attribute) {
		return valueInForce(object, attribute, object.getFieldValue(attribute));
	}

	@Override
	public void addAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newEntry)
			throws NoSuchAttributeException, IllegalArgumentException {
		storage().addAttributeValue(object, _storageAttr, newEntry);
	}

	@Override
	public void removeAttributeValue(TLObject object, TLStructuredTypePart attribute, Object oldEntry)
			throws NoSuchAttributeException {
		storage().removeAttributeValue(object, _storageAttr, oldEntry);
	}

	@Override
	protected void internalSetAttributeValue(TLObject object, TLStructuredTypePart attribute, Object newValue)
			throws NoSuchAttributeException, IllegalArgumentException, AttributeException {
		storage().setAttributeValue(object, _storageAttr, newValue);
	}

	/**
	 * Loads the values of the storage attribute and, if this attribute {@link #canInherit() can
	 * inherit} its value, the values of the fallback attribute.
	 */
	@Override
	public PreloadContribution getPreload() {
		return createPreload(false);
	}

	/**
	 * Loads the objects referring to given values through the storage attribute and, if this
	 * attribute {@link #canInherit() can inherit} its value, through the fallback attribute.
	 */
	@Override
	public PreloadContribution getReversePreload() {
		return createPreload(true);
	}

	/**
	 * @implNote The contribution is determined on each call, because the storages of the other
	 *           attributes need not be available, when this storage is initialized.
	 */
	private PreloadContribution createPreload(boolean reverse) {
		List<PreloadContribution> result = new ArrayList<>();
		TLStructuredTypePart attribute = getAttribute();
		addPreload(result, new HashSet<>(), attribute.getOwner(), attribute, this, reverse);
		return ConcatenatedPreloadContribution.toPreloadContribution(result);
	}

	/**
	 * Adds the preload of the given attribute, resolving attributes with fallback to the attributes
	 * that store their values.
	 *
	 * @param visited
	 *        The preloads already added. The attributes of a model can use each other as storage,
	 *        fallback and inverse reference in a cycle.
	 * @param type
	 *        The type in whose context the storage attribute and the fallback attribute are
	 *        resolved: it can override the attributes of its generalizations.
	 * @param reverse
	 *        Whether to add the {@link StorageImplementation#getReversePreload() reverse preload}.
	 */
	private static void addPreload(List<PreloadContribution> result, Set<PreloadStep> visited,
			TLStructuredType type, TLStructuredTypePart attribute, StorageImplementation storage, boolean reverse) {
		if (!visited.add(new PreloadStep(attribute, reverse))) {
			return;
		}
		if (storage instanceof AttributeWithFallbackStorage withFallback) {
			addPreload(result, visited, type, withFallback.getConfig().getStorageAttribute(), reverse);
			if (withFallback.canInherit()) {
				addPreload(result, visited, type, withFallback.getConfig().getFallbackAttribute(), reverse);
			}
			return;
		}
		if (storage instanceof ReverseStorage<?> inverse) {
			TLReference forward = inverse.getForwardReference();
			StorageImplementation forwardStorage = AttributeOperations.getStorageImplementation(forward);
			if (forwardStorage instanceof AttributeWithFallbackStorage) {
				addPreload(result, visited, forward.getOwner(), forward, forwardStorage, !reverse);
				return;
			}
		}
		result.add(reverse ? storage.getReversePreload() : storage.getPreload());
	}

	private static void addPreload(List<PreloadContribution> result, Set<PreloadStep> visited,
			TLStructuredType type, String attributeName, boolean reverse) {
		TLStructuredTypePart attribute = type.getPart(attributeName);
		addPreload(result, visited, type, attribute, AttributeOperations.getStorageImplementation(attribute), reverse);
	}

	/**
	 * The preload of an attribute in one direction.
	 */
	private record PreloadStep(TLStructuredTypePart attribute, boolean reverse) {
		// Pure value.
	}

	private StorageImplementation storage() {
		return AttributeOperations.getStorageImplementation(_storageAttr);
	}

}
