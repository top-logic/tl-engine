/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.meta;

import java.util.Collection;
import java.util.Locale;

import com.top_logic.base.config.i18n.Internationalized;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationChange;
import com.top_logic.basic.config.ConfigurationListener;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Container;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.DerivedRef;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.InstanceFormat;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.annotation.Step;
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
import com.top_logic.html.i18n.DefaultHtmlResKey;
import com.top_logic.layout.form.declarative.DeclarativeFormBuilder;
import com.top_logic.layout.form.values.edit.ConfigLabelProvider;
import com.top_logic.layout.form.values.edit.annotation.DynamicMode;
import com.top_logic.layout.form.values.edit.annotation.Inline;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.mode.ActiveIf;
import com.top_logic.layout.form.values.edit.mode.HideImmutableIf;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLProperty;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.config.FullQualifiedName;
import com.top_logic.model.config.PartNameConstraints;
import com.top_logic.model.config.TypeRef;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Editor for {@link TLStructuredTypePart}s.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TLStructuredTypePartFormBuilder extends
		DeclarativeFormBuilder<TLModelPart, TLStructuredTypePartFormBuilder.EditModel> {

	/**
	 * Model of the {@link TLStructuredTypePart} editor.
	 */
	public interface EditModel extends TypeRef, FullQualifiedName {
		
		/**
		 * @see #getPartModel()
		 */
		String PART_MODEL = "part-model";

		/**
		 * @see #isCreating()
		 */
		String CREATING = "creating";

		/**
		 * @see #getContextType()
		 */
		String CONTEXT_TYPE = "context-type";

		/**
		 * Whether a new attribute is created (not a previously existing one is edited).
		 */
		@Name(CREATING)
		@Hidden
		boolean isCreating();

		/**
		 * @see #isCreating()
		 */
		void setCreating(boolean value);

		/**
		 * The type in which the attribute is defined.
		 */
		@InstanceFormat
		@Hidden
		@Name(CONTEXT_TYPE)
		TLStructuredType getContextType();

		/**
		 * @see #getContextType()
		 */
		void setContextType(TLStructuredType tlStructuredType);

		/**
		 * Configuration of the {@link TLStructuredTypePart} to edit.
		 */
		@Name(PART_MODEL)
		@DynamicMode(fun = GroupActiveIf.class, args = @Ref(CREATING))
		@Inline
		PartModel getPartModel();

		/**
		 * @see #getPartModel()
		 */
		void setPartModel(PartModel partModel);

		@Override
		@Hidden
		@DerivedRef(steps = { @Step(PART_MODEL), @Step(value = TYPE_SPEC, type = PartModel.class) })
		String getTypeSpec();

		@Override
		@Hidden
		@DerivedRef(steps = { @Step(PART_MODEL), @Step(value = FULL_QUALIFIED_NAME, type = PartModel.class) })
		String getFullQualifiedName();

	}

	/**
	 * Base edit properties of all {@link TLStructuredTypePart} configuration.
	 */
	@Abstract
	public interface PartModel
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
		EditModel getEditModel();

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
		@DynamicMode(fun = HideImmutableIf.class, args = @Ref({ EDIT_MODEL, EditModel.CREATING }))
		boolean isOverride();

		@Override
		@DynamicMode(fun = HideImmutableIf.class, args = @Ref({ EDIT_MODEL, EditModel.CREATING }))
		String getFullQualifiedName();

		/**
		 * Not {@link #isOverride()}
		 */
		@Name(NEW_ATTRIBUTE)
		@Derived(fun = Not.class, args = @Ref(OVERRIDE))
		@Hidden
		boolean isNewAttribute();

		@Override
		@DynamicMode(fun = ActiveIf.class, args = @Ref({ EDIT_MODEL, EditModel.CREATING }))
		@RegexpConstraint(value = PartNameConstraints.RECOMMENDED_TYPE_PART_NAME_PATTERN, errorKey = PartNameConstraints.RecommendedTypePartNameKey.class, asWarning = true)
		@Constraint(value = TypePartNotExistsConstraint.class, args = { @Ref({ EDIT_MODEL, EditModel.CONTEXT_TYPE }),
			@Ref(OVERRIDE), @Ref({ EDIT_MODEL, EditModel.CREATING }) })
		@Constraint(value = SystemColumnNameConstraint.class, args = { @Ref(CREATING_NEW_ATTRIBUTE),
			@Ref({ EDIT_MODEL, EditModel.CONTEXT_TYPE }), @Ref(TYPE_SPEC), @Ref(MULTIPLE_PROPERTY),
			@Ref(ANNOTATIONS) })
		public String getName();

		/**
		 * Whether a new attribute is created that does not override an attribute of a
		 * generalization.
		 */
		@Name(CREATING_NEW_ATTRIBUTE)
		@Derived(fun = And.class, args = { @Ref({ EDIT_MODEL, EditModel.CREATING }), @Ref(NEW_ATTRIBUTE) })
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
		@DynamicMode(fun = ActiveIf.class, args = { @Ref({ EDIT_MODEL, EditModel.CREATING }) })
		String getTypeSpec();

		/**
		 * The resolved version of {@link #getTypeSpec()}
		 */
		@Override
		@Name(RESOLVED_TYPE)
		@InstanceFormat
		@Hidden
		@Derived(fun = ResolveType.class, args = { @Ref({ EDIT_MODEL, EditModel.CONTEXT_TYPE }), @Ref(TYPE_SPEC) })
		@CalledByReflection
		TLType getResolvedType();

		@Override
		@DynamicMode(fun = ActiveIf.class, args = { @Ref({ EDIT_MODEL, EditModel.CREATING }), @Ref(NEW_ATTRIBUTE) })
		boolean isAbstract();

		@Override
		@DynamicMode(fun = ActiveIf.class, args = { @Ref({ EDIT_MODEL, EditModel.CREATING }), @Ref(NEW_ATTRIBUTE) })
		boolean isMultiple();

		@DynamicMode(fun = ActiveAndEnabledIf.class, args = { @Ref({ EDIT_MODEL, EditModel.CREATING }),
			@Ref(MULTIPLE_AND_NEW) })
		@Override
		boolean isOrdered();

		@DynamicMode(fun = ActiveAndEnabledIf.class, args = { @Ref({ EDIT_MODEL, EditModel.CREATING }),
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

	/**
	 * Creates a {@link TLStructuredTypePartFormBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public TLStructuredTypePartFormBuilder(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected Class<? extends TLModelPart> getModelType() {
		if (getConfig().isCreate()) {
			return TLStructuredType.class;
		}
		return TLTypePart.class;
	}

	@Override
	protected Class<? extends EditModel> getFormType(Object contextModel) {
		return EditModel.class;
	}

	@Override
	protected void initFormModel(EditModel formModel, Object contextModel) {
		formModel.setCreating(getConfig().isCreate());
		if (contextModel != null) {
			if (getConfig().isCreate()) {
				formModel.setContextType((TLStructuredType) contextModel);
			} else {
				formModel.setContextType(((TLStructuredTypePart) contextModel).getOwner());
			}
		}
	}

	@Override
	protected void fillFormModel(EditModel formModel, TLModelPart businessModel) {
		switch (businessModel.getModelKind()) {
			case REFERENCE:
				TLReference reference = (TLReference) businessModel;
				TLReferenceFormBuilder.initWithReference(formModel, reference);

				break;
			case PROPERTY:
				TLPropertyFormBuilder.initWithProperty(formModel, (TLProperty) businessModel);
				break;
			case CLASS:
			case ASSOCIATION:
				break;
			default:
				// Ignore.
		}
	}

	/**
	 * Initialisation of the {@link PartModel} with the help of the given
	 * {@link TLStructuredTypePart}.
	 */
	protected static void initWithPart(EditModel formModel, PartModel partModel, TLStructuredTypePart part) {
		formModel.setPartModel(partModel);

		partModel.setEditing(part);
		partModel.setOverride(part.isOverride());
		partModel.setName(part.getName());
		partModel.setFullQualifiedName(TLModelUtil.qualifiedName(part));
		partModel.setTypeSpec(TLModelUtil.qualifiedName(part.getType()));

		ResKey key = TLModelI18N.getI18NKey(part);
		partModel.setLabel(key);
		partModel.setDescription(new DefaultHtmlResKey(key.tooltip()));

		for (TLAnnotation annotation : part.getAnnotations()) {
			TLAttributeAnnotation attributeAnnotation = (TLAttributeAnnotation) annotation;
			TLAttributeAnnotation annotationCopy = TypedConfiguration.copy(attributeAnnotation);
			partModel.getAnnotations().add(annotationCopy);
		}
		partModel.setBag(part.isBag());
		partModel.setMandatory(part.isMandatory());
		partModel.setAbstract(part.isAbstract());
		partModel.setMultiple(part.isMultiple());
		partModel.setOrdered(part.isOrdered());

		PropertyDescriptor nameProperty = formModel.descriptor().getProperty(PartModel.NAME);
		ConfigurationListener listener = new ConfigurationListener() {
			@Override
			public void onChange(ConfigurationChange change) {
				PartModel model = (PartModel) change.getModel();

				ResKey label = model.getLabel();
				if (label == null) {
					model.setLabel(
						ResKey.literal(ResKey.langString(Locale.ENGLISH, change.getNewValue().toString())));
				}
			}
		};
		partModel.addConfigurationListener(nameProperty, listener);

	}

}
