/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import java.util.Collection;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Container;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.constraint.algorithm.GenericPropertyConstraint;
import com.top_logic.basic.config.constraint.algorithm.GenericValueDependency3;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.ValueConstraint;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.annotation.RegexpConstraint;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.func.And;
import com.top_logic.basic.func.Function2;
import com.top_logic.basic.func.Not;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.config.PartConfig;
import com.top_logic.element.config.TypedPartAspect;
import com.top_logic.element.config.annotation.TLStorage;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.layout.form.values.edit.ConfigLabelProvider;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.mode.ActiveIf;
import com.top_logic.layout.form.values.edit.mode.HideImmutableIf;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.config.FullQualifiedName;
import com.top_logic.model.config.PartNameConstraints;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Base edit properties of all {@link TLStructuredTypePart} configuration.
 */
@Abstract
public interface TLStructuredTypePartModel
		extends ConfigPart, PartConfig, TypedPartAspect, Internationalized, FullQualifiedName, ValueTypeModel {

	/**
	 * @see #getEditModel()
	 */
	String EDIT_MODEL = "editModel";

	/**
	 * @see #getEditing()
	 */
	String EDITING = "editing";

	/**
	 * @see #isNewAttribute()
	 */
	String NEW_ATTRIBUTE = "newAttribute";

	/**
	 * @see #getMultipleAndNew()
	 */
	String MULTIPLE_AND_NEW = "multipleAndNew";

	/**
	 * @see #isCreatingNewAttribute()
	 */
	String CREATING_NEW_ATTRIBUTE = "creatingNewAttribute";

	@Override
	@Hidden(false)
	@OptionLabels(ConfigLabelProvider.class)
	Class<?> getConfigurationInterface();

	/**
	 * Access to the top-level editor.
	 */
	@Container
	@Hidden
	@Name(EDIT_MODEL)
	TLStructuredTypePartEditModel getEditModel();

	/**
	 * When an existing part is edited, the reference to the existing part, <code>null</code>
	 * otherwise.
	 */
	@Name(EDITING)
	@Hidden
	@InstanceFormat
	TLStructuredTypePart getEditing();

	/**
	 * @see #getEditing()
	 */
	void setEditing(TLStructuredTypePart part);

	@Override
	@DynamicMode(fun = HideImmutableIf.class, args = @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }))
	boolean isOverride();

	@Override
	@DynamicMode(fun = HideImmutableIf.class, args = @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }))
	String getFullQualifiedName();

	/**
	 * Not {@link #isOverride()}
	 */
	@Name(NEW_ATTRIBUTE)
	@Derived(fun = Not.class, args = @Ref(OVERRIDE))
	@Hidden
	boolean isNewAttribute();

	@Override
	@DynamicMode(fun = ActiveIf.class, args = @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }))
	@RegexpConstraint(value = PartNameConstraints.RECOMMENDED_TYPE_PART_NAME_PATTERN, errorKey = PartNameConstraints.RecommendedTypePartNameKey.class, asWarning = true)
	@Constraint(value = TypePartNotExistsConstraint.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CONTEXT_TYPE }),
		@Ref(OVERRIDE), @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }) })
	@Constraint(value = SystemColumnNameConstraint.class, args = { @Ref(CREATING_NEW_ATTRIBUTE),
		@Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CONTEXT_TYPE }), @Ref(TYPE_SPEC), @Ref(MULTIPLE_PROPERTY),
		@Ref(ANNOTATIONS) })
	public String getName();

	/**
	 * Whether a new attribute is created that does not override an attribute of a
	 * generalization.
	 */
	@Name(CREATING_NEW_ATTRIBUTE)
	@Derived(fun = And.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }), @Ref(NEW_ATTRIBUTE) })
	@Hidden
	boolean isCreatingNewAttribute();

	/**
	 * Whether it is allowed to change the collection properties.
	 */
	@Name(MULTIPLE_AND_NEW)
	@Derived(fun = And.class, args = { @Ref(MULTIPLE_PROPERTY), @Ref(NEW_ATTRIBUTE) })
	@Hidden
	boolean getMultipleAndNew();

	@Override
	@DynamicMode(fun = ActiveIf.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }) })
	String getTypeSpec();

	/**
	 * The resolved version of {@link #getTypeSpec()}
	 */
	@Override
	@Name(RESOLVED_TYPE)
	@InstanceFormat
	@Hidden
	@Derived(fun = ResolveType.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CONTEXT_TYPE }), @Ref(TYPE_SPEC) })
	@CalledByReflection
	TLType getResolvedType();

	@Override
	@DynamicMode(fun = ActiveIf.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }), @Ref(NEW_ATTRIBUTE) })
	boolean isAbstract();

	@Override
	@DynamicMode(fun = ActiveIf.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }), @Ref(NEW_ATTRIBUTE) })
	boolean isMultiple();

	@DynamicMode(fun = ActiveAndEnabledIf.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }),
		@Ref(MULTIPLE_AND_NEW) })
	@Override
	boolean isOrdered();

	@DynamicMode(fun = ActiveAndEnabledIf.class, args = { @Ref({ EDIT_MODEL, TLStructuredTypePartEditModel.CREATING }),
		@Ref(MULTIPLE_AND_NEW) })
	@Override
	boolean isBag();

	/**
	 * Function resolving a textual type description in the context of some {@link TLModelPart}.
	 */
	class ResolveType extends Function2<TLType, TLModelPart, String> {
		@Override
		public TLType apply(TLModelPart contextType, String arg) {
			if (contextType == null || arg == null || arg.isBlank()) {
				return null;
			}
			try {
				return TLModelUtil.findType(contextType.getModel(), arg);
			} catch (TopLogicException ex) {
				return null;
			}
		}
	}

	/**
	 * {@link ValueConstraint} that checks that no {@link TLStructuredTypePart} with the
	 * configured name exists in the given {@link TLStructuredType}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	class TypePartNotExistsConstraint extends GenericValueDependency3<String, TLStructuredType, Boolean, Boolean> {

		/**
		 * Creates a {@link TypePartNotExistsConstraint}.
		 */
		public TypePartNotExistsConstraint() {
			super(String.class, TLStructuredType.class, Boolean.class, Boolean.class);
		}

		@Override
		protected void checkValue(PropertyModel<String> propertyModel, PropertyModel<TLStructuredType> typeModel,
				PropertyModel<Boolean> overrideModel, PropertyModel<Boolean> createModel) {
			Boolean isOverride = overrideModel.getValue();
			if (isOverride == null || isOverride.booleanValue()) {
				return;
			}
			Boolean isCreate = createModel.getValue();
			if (isCreate == null || !isCreate.booleanValue()) {
				return;
			}
			String newPartName = propertyModel.getValue();
			if (StringServices.isEmpty(newPartName)) {
				return;
			}
			TLStructuredType type = typeModel.getValue();
			if (type == null) {
				return;
			}
			TLStructuredTypePart existingPart = type.getPart(newPartName);
			if (existingPart != null) {
				TLStructuredType owner = existingPart.getOwner();
				ResKey error;
				if (owner == type) {
					error = I18NConstants.ERROR_PART_WITH_NAME_EXISTS__NAME_TYPE.fill(newPartName, owner);
				} else {
					error = I18NConstants.ERROR_PART_WITH_NAME_EXISTS__NAME_GENERALIZATION.fill(newPartName, owner);
				}
				propertyModel.setProblemDescription(error);
			}

		}

	}

	/**
	 * Constraint that refuses the name of a system column for a new property.
	 *
	 * <p>
	 * A {@link TLStorage} annotation in the form counts: with an explicit storage attribute, the
	 * property uses this column on purpose. The form checks the name again when the value type
	 * or the multiplicity changes, or when an annotation is added or removed, but not when a
	 * value inside an annotation changes. The constraint reads the name of the value type and
	 * resolves it itself: the form checks the name again only when a field of an argument
	 * changes, and the resolved type has no field.
	 * </p>
	 *
	 * @see PrimitiveStorage#systemColumnError(TLStructuredType, String, TLType, boolean,
	 *      TLStorage)
	 */
	class SystemColumnNameConstraint extends GenericPropertyConstraint {

		@Override
		public void check(PropertyModel<?>... models) {
			PropertyModel<?> nameModel = models[0];
			if (!Boolean.TRUE.equals(models[1].getValue())) {
				return;
			}
			if (!(models[2].getValue() instanceof TLStructuredType owner)) {
				return;
			}
			TLType valueType = new ResolveType().apply(owner, (String) models[3].getValue());
			// Only a property stores its value in the column of its name.
			if (!(valueType instanceof TLPrimitive)) {
				return;
			}
			String newPartName = (String) nameModel.getValue();
			if (StringServices.isEmpty(newPartName)) {
				return;
			}
			boolean multiple = Boolean.TRUE.equals(models[4].getValue());
			ResKey error = PrimitiveStorage.systemColumnError(owner, newPartName, valueType, multiple,
				storageAnnotation((Collection<?>) models[5].getValue()));
			if (error != null) {
				nameModel.setProblemDescription(error);
			}
		}

		private static TLStorage storageAnnotation(Collection<?> annotations) {
			if (annotations == null) {
				return null;
			}
			for (Object annotation : annotations) {
				if (annotation instanceof TLStorage storage) {
					return storage;
				}
			}
			return null;
		}

		@Override
		public boolean isChecked(int index) {
			return index == 0;
		}

		@Override
		public Class<?>[] signature() {
			return new Class<?>[] { String.class, Boolean.class, TLStructuredType.class, String.class,
				Boolean.class, Collection.class };
		}

	}

}
